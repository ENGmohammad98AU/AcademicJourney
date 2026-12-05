package com.academicjourney.app.data
import com.academicjourney.app.domain.*
import org.json.JSONObject
import java.io.*
import java.util.zip.*
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
object GradeSpreadsheet {
 val headers=listOf("code","name")+GradeSnapshot.fields.keys.filter{it!="notes"}
 fun number(s:String):Double?=s.trim().map{c->when{c in '٠'..'٩'->'0'+(c-'٠');c in '۰'..'۹'->'0'+(c-'۰');c=='٫'||c==','->'.';else->c}}.joinToString("").toDoubleOrNull()
 private fun xml(bytes:ByteArray):org.w3c.dom.Document{val raw=String(bytes,Charsets.UTF_8);require(!raw.contains("<!DOCTYPE",true)&&!raw.contains("<!ENTITY",true)){"XML غير آمن."};return DocumentBuilderFactory.newInstance().apply{isNamespaceAware=false;isExpandEntityReferences=false}.newDocumentBuilder().parse(ByteArrayInputStream(bytes))}
 private fun Element.children(tag:String)=getElementsByTagName(tag).let{v->(0 until v.length).map{v.item(it) as Element}}
 fun read(input:InputStream):List<Map<String,String>>{
  val entries=linkedMapOf<String,ByteArray>();var total=0
  ZipInputStream(ByteArrayInputStream(input.readBytesLimited(16000000))).use{z->while(true){val e=z.nextEntry?:break;require(entries.size<128&&!e.name.startsWith('/')&&!e.name.split('/').contains("..")&&!entries.containsKey(e.name)){"بنية ملف Excel غير صالحة."};if(!e.isDirectory){val data=z.readBytesLimited(32000000-total);total+=data.size;entries[e.name]=data}}}
  entries.filterKeys{it.endsWith(".rels")}.values.forEach{require(xml(it).documentElement.children("Relationship").none{e->e.getAttribute("TargetMode").equals("External",true)}){"الروابط الخارجية غير مدعومة."}}
  val book=xml(entries["xl/workbook.xml"]?:error("اختر ملف XLSX."));val first=book.documentElement.children("sheet").firstOrNull()?:error("الملف بلا أوراق.");val rel=xml(entries["xl/_rels/workbook.xml.rels"]?:error("الملف ناقص."));val target=rel.documentElement.children("Relationship").single{it.getAttribute("Id")==first.getAttribute("r:id")}.getAttribute("Target");require(!target.contains("..")&&!target.contains(":"));val path=if(target.startsWith('/'))target.removePrefix("/")else"xl/$target"
  val shared=entries["xl/sharedStrings.xml"]?.let{xml(it).documentElement.children("si").also{v->require(v.size<=30000)}.map{e->e.children("t").joinToString(""){it.textContent}}}?:emptyList()
  val sheet=xml(entries[path]?:error("ورقة الدرجات غير موجودة."));require(sheet.getElementsByTagName("f").length==0){"استبدل صيغ Excel بقيم رقمية ثابتة."};val rows=sheet.documentElement.children("row");require(rows.size<=2001)
  val values=rows.map{row->val result=mutableMapOf<Int,String>();row.children("c").forEach{c->val letters=c.getAttribute("r").takeWhile{it in 'A'..'Z'};require(letters.isNotEmpty());val col=letters.fold(0){a,ch->a*26+(ch-'A')+1}-1;require(col in 0..31&&!result.containsKey(col));val value=when(c.getAttribute("t")){"s"->shared.getOrNull(c.children("v").firstOrNull()?.textContent?.toIntOrNull()?:-1)?:error("نص غير صالح.");"inlineStr"->c.children("t").joinToString(""){it.textContent};else->c.children("v").firstOrNull()?.textContent.orEmpty()};require(value.length<=2000);result[col]=value};result}
  val aliases=GradeSnapshot.fields.filterKeys{it!="notes"}.entries.associate{it.value to it.key}+mapOf("رمز المقرر" to "code","الرمز" to "code","اسم المقرر" to "name")
  val names=(values.firstOrNull()?:error("الملف فارغ.")).mapValues{(_,v)->aliases[v.trim()]?:v.trim()}
  require(names.values.distinct().size==names.size&&names.values.all{it in headers}){"عناوين الأعمدة لا تطابق القالب. نزّل القالب من التطبيق."};require("code" in names.values||"name" in names.values)
  return values.drop(1).filter{it.values.any{v->v.isNotBlank()}}.map{r->names.entries.associate{(col,n)->n to r[col].orEmpty()}}
 }
 fun preview(rows:List<Map<String,String>>,courses:List<CourseEntity>,p:ProgramEntity):GradeBatchStore.Preview{
  val before=mutableListOf<CourseEntity>();val after=mutableListOf<CourseEntity>();val seen=mutableSetOf<Long>()
  rows.forEachIndexed{index,row->val code=row["code"].orEmpty().trim();val name=row["name"].orEmpty().trim();val c=courses.filter{it.programId==p.id}.singleOrNull{if(code.isNotEmpty())it.code.equals(code,true)else name.isNotEmpty()&&it.name==name}?:error("الصف ${index+2}: لا يوجد مقرر مطابق بصورة وحيدة.")
   require(seen.add(c.id)){"المقرر ${c.name} مكرر."};require(!c.passedWithoutGrade){"${c.name}: ناجح دون علامة."};val project=ProjectGradePolicy.usesSingleProjectGrade(c,p)
   val allowed=when{project||p.gradingScheme==GradeCalculator.SINGLE_FINAL_GRADE->setOf("directGrade");p.gradingScheme==GradeCalculator.SVU_WEIGHTED->setOf("assignmentGrade","examGrade");p.gradingScheme==GradeCalculator.ANDALUS_SPLIT_PRACTICAL_THEORY->setOf("studentWorkGrade","practicalExamGrade","theoryGrade");else->setOf("practicalGrade","theoryGrade")}
   val json=JSONObject(GradeSnapshot.encode(c));row.filterKeys{it !in setOf("code","name")}.forEach{(k,raw)->if(raw.isNotBlank()){require(k in allowed){"${c.name}: الحقل $k لا يطابق نظام العلامات."};val v:Double?=if(raw.trim()=="-")null else(number(raw)?:error("${c.name}: أدخل رقمًا أو - للمسح.")).also{require(it.isFinite()&&it in 0.0..100.0){"درجة غير صالحة: ${c.name}"}};if(project){json.put("assignmentGrade",JSONObject.NULL);json.put("examGrade",v?:JSONObject.NULL)}else json.put(k,v?:JSONObject.NULL)}}
   val updated=GradeSnapshot.apply(c,json.toString());JourneyBackup.validateCourse(updated,p);if(!GradeSnapshot.same(GradeSnapshot.encode(c),GradeSnapshot.encode(updated))){before+=c;after+=updated}
  };require(after.isNotEmpty()){"لا توجد تغييرات جديدة."};return GradeBatchStore.Preview(before,after)
 }
 fun template(courses:List<CourseEntity>):ByteArray{
  fun esc(s:String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
  val rows=listOf(headers)+courses.filter{!it.passedWithoutGrade}.map{listOf(it.code,it.name)+List(headers.size-2){""}}
  val sheet="""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0" rightToLeft="1"/></sheetViews><cols><col min="1" max="1" width="18" customWidth="1"/><col min="2" max="2" width="55" customWidth="1"/><col min="3" max="9" width="24" customWidth="1"/></cols><sheetData>"""+rows.mapIndexed{r,v->"<row r=\"${r+1}\">"+v.mapIndexed{c,x->"<c r=\"${'A'+c}${r+1}\" t=\"inlineStr\"><is><t>${esc(x)}</t></is></c>"}.joinToString("")+"</row>"}.joinToString("")+"</sheetData></worksheet>"
  val files=mapOf("[Content_Types].xml" to """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""","_rels/.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""","xl/workbook.xml" to """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Grades" sheetId="1" r:id="rId1"/></sheets></workbook>""","xl/_rels/workbook.xml.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""","xl/worksheets/sheet1.xml" to sheet)
  return ByteArrayOutputStream().use{out->ZipOutputStream(out).use{z->files.forEach{(n,s)->z.putNextEntry(ZipEntry(n));z.write(s.toByteArray());z.closeEntry()}};out.toByteArray()}
 }
 fun InputStream.readBytesLimited(limit:Int):ByteArray{require(limit>=0);val out=ByteArrayOutputStream();val buffer=ByteArray(8192);while(true){val n=read(buffer);if(n<0)break;require(out.size()+n<=limit){"الملف أكبر من الحد المسموح."};out.write(buffer,0,n)};return out.toByteArray()}
}
