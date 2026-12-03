package com.academicjourney.app.domain
import com.academicjourney.app.data.*
import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.min
object JourneyPlanning {
 fun day(t:Long)=Calendar.getInstance().apply{timeInMillis=t;set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)}.timeInMillis
 fun addDays(t:Long,n:Int)=Calendar.getInstance().apply{timeInMillis=t;add(Calendar.DAY_OF_MONTH,n)}.timeInMillis
 fun week(t:Long):Long{val c=Calendar.getInstance().apply{timeInMillis=day(t)};c.add(Calendar.DAY_OF_MONTH,-((c.get(Calendar.DAY_OF_WEEK)+7-Calendar.SATURDAY)%7));return c.timeInMillis}
 fun conflicts(a:AcademicEventEntity,b:AcademicEventEntity)=a.id!=b.id&&a.kind=="EXAM"&&b.kind=="EXAM"&&a.startsAt<b.startsAt+b.durationMinutes*60000L&&b.startsAt<a.startsAt+a.durationMinutes*60000L
 fun countdown(t:Long,now:Long=System.currentTimeMillis()):String{val m=ceil((t-now)/60000.0).toLong();return when{m<=0->"حان الموعد";m>=1440->"متبقي ${m/1440} يوم و${m%1440/60} ساعة";m>=60->"متبقي ${m/60} ساعة و${m%60} دقيقة";else->"متبقي $m دقيقة"}}
 data class Session(val day:Long,val courseId:Long,val minutes:Int)
 data class Plan(val sessions:List<Session>,val shortages:Map<Long,Int>)
 fun plan(events:List<AcademicEventEntity>,plans:List<CoursePlanEntity>,logs:List<StudyLogEntity>,dailyMinutes:Int,now:Long=System.currentTimeMillis(),horizon:Int=14):Plan{
  require(dailyMinutes in 15..720&&horizon in 1..60)
  val exams=events.filter{it.kind=="EXAM"&&it.startsAt>now}.groupBy{it.courseId}.mapValues{it.value.minBy{e->e.startsAt}};val prefs=plans.associateBy{it.courseId}
  val remaining=exams.mapValues{(id,e)->val start=events.filter{it.courseId==id&&it.kind=="EXAM"&&it.startsAt<=now}.maxOfOrNull{day(it.startsAt)}?:0L;((prefs[id]?.targetMinutes?:360)-logs.filter{it.courseId==id&&it.day>=start&&it.day<day(e.startsAt)}.sumOf{it.minutes}).coerceAtLeast(0)}.toMutableMap()
  val sessions=mutableListOf<Session>()
  repeat(horizon){offset->val d=addDays(day(now),offset);var budget=(dailyMinutes-logs.filter{day(it.day)==d}.sumOf{it.minutes}).coerceAtLeast(0)
   while(budget>0){val id=exams.keys.filter{remaining.getValue(it)>0&&d<day(exams.getValue(it).startsAt)}.maxByOrNull{(prefs[it]?.difficulty?:3)*remaining.getValue(it)/ceil((day(exams.getValue(it).startsAt)-d)/86400000.0).coerceAtLeast(1.0)}?:break
    val n=min(30,min(budget,remaining.getValue(id)));sessions+=Session(d,id,n);remaining[id]=remaining.getValue(id)-n;budget-=n
   }
  }
  return Plan(sessions.groupBy{it.day to it.courseId}.map{(k,v)->Session(k.first,k.second,v.sumOf{it.minutes})},remaining.filterValues{it>0})
 }
}
