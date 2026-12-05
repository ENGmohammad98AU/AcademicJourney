package com.academicjourney.app.ui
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
import com.academicjourney.app.domain.JourneyPlanning
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
private fun studyDay(t:Long)=DateFormat.getDateInstance(DateFormat.FULL).format(Date(t))
@Composable
fun WeekCalendar(events:List<AcademicEventEntity>,courses:List<CourseEntity>,onEdit:(AcademicEventEntity)->Unit){
 var week by rememberSaveable{mutableStateOf(JourneyPlanning.week(System.currentTimeMillis()))};var now by remember{mutableStateOf(System.currentTimeMillis())}
 LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();delay(60_000)}}
 Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){TextButton({week=JourneyPlanning.addDays(week,-7)}){Text("السابق")};TextButton({week=JourneyPlanning.week(now)}){Text("هذا الأسبوع")};TextButton({week=JourneyPlanning.addDays(week,7)}){Text("التالي")}}
 repeat(7){offset->val day=JourneyPlanning.addDays(week,offset);val selected=events.filter{JourneyPlanning.day(it.startsAt)==day}.sortedBy{it.startsAt}
 PearlCard{Text(studyDay(day),fontWeight=FontWeight.Bold,color=if(day==JourneyPlanning.day(now))MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
 if(selected.isEmpty())Text("لا مواعيد",style=MaterialTheme.typography.bodySmall)
 selected.forEach{e->TextButton({onEdit(e)},Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){
 Text("${e.title} • ${courses.firstOrNull{it.id==e.courseId}?.name.orEmpty()}");Text("${journeyDate(e.startsAt)} • ${e.durationMinutes} دقيقة",style=MaterialTheme.typography.bodySmall);Text(JourneyPlanning.countdown(e.startsAt,now),style=MaterialTheme.typography.bodySmall)
 val overlaps=events.filter{JourneyPlanning.conflicts(e,it)};if(overlaps.isNotEmpty())Text("تعارض مع: "+overlaps.joinToString("، "){it.title+" • "+courses.firstOrNull{c->c.id==it.courseId}?.name.orEmpty()},color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
 }}}
 }} }
}
@Composable
fun StudyPlanScreen(vm:AcademicViewModel,onBack:()->Unit){
 val courses by vm.courses.collectAsState();val events by vm.events.collectAsState();val prefs by vm.plans.collectAsState();val logs by vm.studyLogs.collectAsState();val settings by vm.studySettings.collectAsState()
 val daily=settings?.dailyMinutes?:90;var input by rememberSaveable(daily){mutableStateOf(daily.toString())};var edit by rememberSaveable{mutableStateOf(0L)};var now by remember{mutableStateOf(System.currentTimeMillis())}
 LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();delay(60_000)}}
 val activeLogs=logs.filter{l->courses.any{it.id==l.courseId}};val plan=remember(events,prefs,activeLogs,daily,now){JourneyPlanning.plan(events,prefs,activeLogs,daily,now)}
 JourneyPage("خطة دراستي",onBack){pad->LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
 item{PearlCard{JourneyHeading("أسبوعان بخطوات واضحة","توزّع الخطة الوقت قبل يوم الامتحان وفق قربه وصعوبة المادة والوقت المتبقي.");OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text("وقت الدراسة اليومي بالدقائق • 15 إلى 720")},singleLine=true);TextButton({input.toIntOrNull()?.let{vm.saveStudyPreferences(it)}},enabled=input.toIntOrNull() in 15..720){Text("حفظ الوقت اليومي")};Text("تُعاد موازنة الخطة بعد تسجيل إنجازك.",style=MaterialTheme.typography.bodySmall)}}
 val upcoming=events.filter{it.kind=="EXAM"&&it.startsAt>now}.map{it.courseId}.distinct()
 if(upcoming.isEmpty())item{PearlCard{Text("أضف مواعيد امتحاناتك من المواعيد لتظهر خطة الدراسة هنا.")}}
 items(courses.filter{it.id in upcoming},key={"pref:${it.id}"}){c->val pref=prefs.firstOrNull{it.courseId==c.id};PearlCard(onClick={edit=c.id}){JourneyHeading(c.name,"الصعوبة ${pref?.difficulty?:3}/5 • الهدف ${pref?.targetMinutes?:360} دقيقة • اضغط للتعديل")}}
 if(plan.shortages.isNotEmpty())item{PearlCard{JourneyHeading("وقت لم تتسع له الخطة");plan.shortages.forEach{(id,m)->Text("${courses.firstOrNull{it.id==id}?.name.orEmpty()}: $m دقيقة",color=MaterialTheme.colorScheme.error)};Text("ارفع الوقت اليومي أو عدّل هدف المادة. المعروض يغطي 14 يومًا ولا يضع جلسات في يوم الامتحان.",style=MaterialTheme.typography.bodySmall)}}
 plan.sessions.groupBy{it.day}.forEach{(day,sessions)->item(key="day:$day"){JourneyHeading(studyDay(day),"${sessions.sumOf{it.minutes}} دقيقة مقترحة")};items(sessions,key={"${it.day}:${it.courseId}"}){s->PearlCard{Text(courses.firstOrNull{it.id==s.courseId}?.name.orEmpty(),fontWeight=FontWeight.Bold);Text("${s.minutes} دقيقة");if(day==JourneyPlanning.day(now))Button({vm.logStudy(s.courseId,s.minutes)},Modifier.fillMaxWidth()){Text("أنجزت الجلسة")}}}}
 item{JourneyHeading("آخر جلسات أنجزتها")};items(activeLogs.sortedByDescending{it.day}.take(10),key={it.id}){l->PearlCard{Text("${courses.firstOrNull{it.id==l.courseId}?.name.orEmpty()} • ${l.minutes} دقيقة");Text(studyDay(l.day),style=MaterialTheme.typography.bodySmall);TextButton({vm.undoStudy(l.id)}){Text("التراجع عن تسجيل الجلسة")}}}
 }}
 courses.firstOrNull{it.id==edit}?.let{c->val pref=prefs.firstOrNull{it.courseId==c.id};var difficulty by rememberSaveable(edit){mutableStateOf(pref?.difficulty?:3)};var target by rememberSaveable(edit){mutableStateOf((pref?.targetMinutes?:360).toString())}
 AlertDialog(onDismissRequest={edit=0},title={Text(c.name)},text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Text("الصعوبة: $difficulty من 5");Slider(difficulty.toFloat(),{difficulty=it.toInt().coerceIn(1,5)},valueRange=1f..5f,steps=3);OutlinedTextField(target,{target=it},label={Text("إجمالي التحضير بالدقائق • 15 إلى 30000")},singleLine=true)}},confirmButton={TextButton({vm.saveCoursePlan(c.id,difficulty,target.toInt());edit=0},enabled=target.toIntOrNull() in 15..30000){Text("حفظ")}},dismissButton={TextButton({edit=0}){Text("إلغاء")}})
 }
}
