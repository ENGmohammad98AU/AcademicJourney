package com.academicjourney.app.ui
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.academicjourney.app.data.*
import com.academicjourney.app.domain.*
import org.json.JSONObject

@Composable
fun ProgramPicker(programs:List<ProgramEntity>,universities:List<UniversityEntity>,id:Long,onSelect:(Long)->Unit) {
 var open by remember { mutableStateOf(false) }
 Box { OutlinedButton({open=true},Modifier.fillMaxWidth()){Text(programs.firstOrNull{it.id==id}?.name?:"اختر البرنامج ▾")}
 DropdownMenu(open,{open=false},Modifier.heightIn(max=360.dp)){programs.forEach{p->DropdownMenuItem(text={Column{Text(p.name);Text(universities.firstOrNull{it.id==p.universityId}?.name.orEmpty(),style=MaterialTheme.typography.bodySmall)}},onClick={onSelect(p.id);open=false})}} }
}
@Composable
fun SmartToolsScreen(mode:String,initialId:Long,vm:AcademicViewModel,onBack:()->Unit){
 val ps by vm.programs.collectAsState();val us by vm.universities.collectAsState();val all by vm.courses.collectAsState();val archives by vm.archives.collectAsState();val busy by vm.batchBusy.collectAsState();val last by vm.lastBatch.collectAsState()
 var id by rememberSaveable{mutableStateOf(initialId)};var query by rememberSaveable{mutableStateOf("")};var expanded by rememberSaveable{mutableStateOf(0L)};var json by rememberSaveable(id,mode){mutableStateOf("{}")}
 val drafts=remember(json){JSONObject(json)};val p=ps.firstOrNull{it.id==id};val cs=all.filter{it.programId==id};val proposed=cs.map{c->drafts.optString(c.id.toString()).takeIf{it.isNotBlank()}?.let{GradeSnapshot.apply(c,it)}?:c}
 val template=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){it?.let{uri->vm.exportExcel(uri,id)}}
 val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){it?.let{uri->vm.importExcel(uri,id)}}
 JourneyPage(when(mode){"simulator"->"محاكي المعدل";"batch"->"إدخال درجات جماعي";else->"تحليل أدائي"},onBack){pad->LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  item{ProgramPicker(ps,us,id){id=it;expanded=0;query=""}}
  if(p==null)item{Text("اختر برنامجك لعرض الأدوات والنتائج.")}
  else if(mode=="analysis"){
   item{PearlCard{JourneyHeading("الصورة العامة",GradeExplanation.average(cs,p));Text("المعدل: ${GradeExplanation.number(GradeCalculator.overallAverage(cs,p))}",style=MaterialTheme.typography.headlineSmall)}}
   var previous:Double?=null
   cs.groupBy{it.academicYear to it.semester}.toSortedMap(compareBy<Pair<Int,Int>>{it.first}.thenBy{it.second}).forEach{(term,selected)->
    val avg=GradeCalculator.average(selected,p);val delta=avg?.let{a->previous?.let{a-it}};if(avg!=null)previous=avg
    item(key="term:$term"){PearlCard{JourneyHeading("السنة ${term.first} • الفصل ${term.second}","${selected.count{GradeCalculator.calculate(it,p).finalGrade!=null}} من ${selected.size} درجات مكتملة");Text("المعدل ${GradeExplanation.number(avg)}"+(delta?.let{" • التغيّر ${if(it>=0)"+"else""}${GradeExplanation.number(it)}"}?:""));if(avg!=null)LinearProgressIndicator(progress={(avg/100).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())}}
   }
   item{JourneyHeading("مواد تحتاج اهتمامًا","أقل خمس نتائج مكتملة؛ العلامات الجزئية لا تدخل في المقارنة")}
   items(cs.filter{GradeCalculator.calculate(it,p).finalGrade!=null}.sortedBy{GradeCalculator.calculate(it,p).finalGrade}.take(5)){c->PearlCard{CourseSummary(c,p)}}
   item{JourneyHeading("اتجاه اللقطات المحفوظة","تظهر اللقطات كما كانت يوم أرشفتها")}
   items(archives.filter{it.programId==id}.sortedByDescending{it.createdAt}.take(8)){a->val data=JSONObject(a.snapshotJson);PearlCard{Text(a.label);Text("${journeyDate(a.createdAt)} • المعدل ${GradeExplanation.number(if(data.isNull("average"))null else data.getDouble("average"))}")}}
  }else{
   item{PearlCard{JourneyHeading(if(mode=="simulator")"ماذا لو تغيّرت درجاتي؟"else"جهّز الدرجات ثم راجعها");Text(if(mode=="simulator")"هذه مسودة مستقلة. لا تغيّر الدرجات المحفوظة أو حالة الطالب."else"لا تُحفظ المسودة إلا بعد معاينة الفروق وتأكيد المجموعة.")
    Text("الحالي: ${GradeExplanation.number(GradeCalculator.overallAverage(cs,p))} • المتوقع: ${GradeExplanation.number(GradeCalculator.overallAverage(proposed,p))}",fontWeight=FontWeight.Bold);Text("النجاح المتوقع: ${proposed.count{GradeCalculator.calculate(it,p).isPassed==true}} من ${cs.size}")
    if(MastersAverage.applies(p))Text(MastersAverage.calculate(proposed,p).explanation,style=MaterialTheme.typography.bodySmall)
    TextButton({json="{}"}){Text("مسح المسودة")}
    if(mode=="batch"){
     Button({vm.previewGrades(proposed.filter{drafts.has(it.id.toString())})},enabled=drafts.length()>0&&!busy,modifier=Modifier.fillMaxWidth()){Text("معاينة ${drafts.length()} مادة قبل الحفظ")}
     OutlinedButton({template.launch("AcademicJourney-grades-$id.xlsx")},Modifier.fillMaxWidth()){Text("تنزيل قالب Excel")}
     OutlinedButton({importer.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/octet-stream"))},Modifier.fillMaxWidth(),enabled=!busy){Text("استيراد Excel ومعاينة الدرجات")}
     Text("اترك الخانة فارغة للإبقاء على درجتها، أو ضع - لمسحها. للمشروع استخدم عمود directGrade. تقبل الأرقام العربية والإنكليزية.",style=MaterialTheme.typography.bodySmall)
     TextButton({vm.undoBatch()},enabled=last.isNotEmpty()&&!busy){Text("التراجع عن آخر مجموعة محفوظة")}
    }
   }}
   item{OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("بحث بالاسم أو الرمز")},singleLine=true)}
   items(proposed.filter{CourseSearch.matches(it,query)},key={it.id}){c->PearlCard{
    TextButton({expanded=if(expanded==c.id)0 else c.id},Modifier.fillMaxWidth()){Text("${c.code} • ${c.name}${if(drafts.has(c.id.toString()))" • مسودة"else""}")}
    if(expanded==c.id)GradeEntryCard(c,p,if(mode=="simulator")"احتساب في المحاكاة"else"إضافة إلى المسودة"){updated->json=JSONObject(json).put(c.id.toString(),GradeSnapshot.encode(updated)).toString()}else CourseSummary(c,p)
   }}
  }
 }}
}
@Composable
fun BatchPreviewDialog(preview:GradeBatchStore.Preview,busy:Boolean,onConfirm:()->Unit,onCancel:()->Unit){
 AlertDialog(onDismissRequest={if(!busy)onCancel()},title={Text("معاينة ${preview.after.size} مادة")},text={LazyColumn(Modifier.heightIn(max=430.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  items(preview.before.zip(preview.after)){(before,after)->Column{Text(after.name,fontWeight=FontWeight.Bold);val old=JSONObject(GradeSnapshot.encode(before));val new=JSONObject(GradeSnapshot.encode(after));GradeSnapshot.fields.forEach{(key,label)->if(old.opt(key).toString()!=new.opt(key).toString())Text("$label: ${old.opt(key).takeUnless{it==JSONObject.NULL}?:"—"} ← ${new.opt(key).takeUnless{it==JSONObject.NULL}?:"—"}")}}}
 }},confirmButton={TextButton(onConfirm,enabled=!busy){Text(if(busy)"جارٍ الحفظ…"else"حفظ المجموعة")}},dismissButton={TextButton(onCancel,enabled=!busy){Text("إلغاء")}})
}
@Composable
fun MastersSummary(program:ProgramEntity,courses:List<CourseEntity>){val r=MastersAverage.calculate(courses,program);PearlCard{JourneyHeading("معدل التخرج",r.explanation);Text(GradeExplanation.number(r.value),style=MaterialTheme.typography.headlineMedium,maxLines=1,softWrap=false);if(MastersAverage.isMcs(program))Text("متوسط المقررات: ${GradeExplanation.number(r.courseMean)} • المشروع: ${GradeExplanation.number(r.projectGrade)}");if(!r.complete)Text("أكمل علامات المقررات الخمسة عشر والمشروع لاحتساب المعدل النهائي.")}}
@Composable
fun MbaSettingsScreen(id:Long,vm:AcademicViewModel,onBack:()->Unit){val all by vm.courses.collectAsState();val states by vm.programStudies.collectAsState();val confirmed=states.firstOrNull{it.programId==id}?.durationConfirmed?:false
 JourneyPage("وحدات MBA وشروط التخرج",onBack){pad->LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
 item{PearlCard{JourneyHeading("127 وحدة في الخطة","15 مقررًا × 7 وحدات + المشروع × 22 وحدة");Text("يتطلب التخرج النجاح في جميع المقررات والمشروع ضمن المدة القصوى المعتمدة لدى الجامعة.");Row{Checkbox(confirmed,{vm.confirmMbaDuration(id,it)});Text("أؤكد أنني أتممت البرنامج ضمن المدة القصوى المعتمدة",Modifier.weight(1f))};Text("لا يغيّر هذا التأكيد المعدل. تظهر حالة متخرج بعد اكتمال النجاح والتأكيد.",style=MaterialTheme.typography.bodySmall)}}
 items(all.filter{it.programId==id},key={it.id}){c->PearlCard{Text("${c.name} • ${c.code}");Text("${MastersAverage.units(c)} وحدات معتمدة")}}
 }}
}
