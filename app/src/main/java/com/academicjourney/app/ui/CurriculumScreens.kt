package com.academicjourney.app.ui
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
@Composable
fun CurriculumScreen(vm:AcademicViewModel,onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope();var zoom by rememberSaveable{mutableStateOf(false)};var pages by remember{mutableStateOf(emptyList<Bitmap>())};var failure by remember{mutableStateOf<String?>(null)}
 LaunchedEffect(Unit){runCatching{withContext(Dispatchers.IO){val f=File(context.cacheDir,"ftba-curriculum.pdf");context.assets.open("ftba-curriculum.pdf").use{input->f.outputStream().use{input.copyTo(it)}};PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY)).use{r->(0 until r.pageCount).map{n->r.openPage(n).use{page->Bitmap.createBitmap(1400,(1400.0*page.height/page.width).toInt(),Bitmap.Config.ARGB_8888).also{b->b.eraseColor(android.graphics.Color.WHITE);page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)}}}}}}.onSuccess{pages=it}.onFailure{failure=it.message}}
 val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->uri?.let{scope.launch{runCatching{withContext(Dispatchers.IO){context.assets.open("ftba-curriculum.pdf").use{input->context.contentResolver.openOutputStream(it,"w")?.use{out->input.copyTo(out)}?:error("تعذر فتح وجهة الحفظ")}}}.onSuccess{vm.message.value="حُفظت الاستمارة الأصلية."}.onFailure{vm.message.value="تعذر الحفظ: ${it.message}"}}}}
 JourneyPage("استمارة التكنولوجيا المالية وتحليل الأعمال",onBack){pad->LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
 item{PearlCard{Text("الاستمارة الأصلية المرفقة بالبرنامج • 47 مقررًا");Text("الوظيفة × 25% + الامتحان × 75%، وحد النجاح 60. يمكن حفظ كل حقل مستقلًا.");OutlinedButton({zoom=!zoom},Modifier.fillMaxWidth()){Text(if(zoom)"ملاءمة عرض الصفحة"else"تكبير الصفحة")};Button({export.launch("FTBA-curriculum.pdf")},Modifier.fillMaxWidth()){Text("حفظ الاستمارة PDF")}}}
 if(failure!=null)item{Text(failure.orEmpty(),color=MaterialTheme.colorScheme.error)}
 if(pages.isEmpty()&&failure==null)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
 items(pages){bitmap->BoxWithConstraints(Modifier.fillMaxWidth()){val width=maxWidth*if(zoom)2f else 1f;Box(Modifier.horizontalScroll(rememberScrollState())){Image(bitmap.asImageBitmap(),"صفحة الاستمارة",Modifier.width(width).aspectRatio(bitmap.width.toFloat()/bitmap.height))}}}
 }}
}
@Composable
fun RemovedProgramsScreen(vm:AcademicViewModel,onBack:()->Unit){
 val ps by vm.allPrograms.collectAsState();val cs by vm.allCourses.collectAsState();val us by vm.universities.collectAsState();val context=LocalContext.current;var selected by rememberSaveable{mutableStateOf(0L)}
 val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->val p=ps.firstOrNull{it.id==selected};if(uri!=null&&p!=null)ReportPrinter.exportProgramReport(context,uri,us.firstOrNull{it.id==p.universityId}?.name.orEmpty(),p,cs.filter{it.programId==p.id}){vm.message.value=it}}
 JourneyPage("سجلات البرامج السابقة",onBack){pad->LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
 item{Text("أزيلت هذه البرامج من القائمة النشطة. تبقى درجاتها وملاحظاتها محفوظة للقراءة والتصدير، وتشملها النسخة الاحتياطية.")}
 ps.filter{it.isArchived}.forEach{p->item(key="program:${p.id}"){PearlCard{JourneyHeading(p.name);Button({selected=p.id;export.launch("AcademicJourney-archive-${p.id}.pdf")},Modifier.fillMaxWidth()){Text("تصدير سجل البرنامج PDF")}}};items(cs.filter{it.programId==p.id},key={it.id}){c->PearlCard{CourseSummary(c,p);if(c.notes.isNotBlank())Text(c.notes,style=MaterialTheme.typography.bodySmall)}}}
 }}
}
