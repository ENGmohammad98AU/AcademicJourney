package com.academicjourney.app.data
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.academicjourney.app.domain.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
class MastersAndPlanningTests {
 private fun p(mcs:Boolean)=ProgramEntity(1,1,if(mcs)"ماجستير علوم الحاسوب"else"ماجستير إدارة الأعمال",degreeType="ماجستير",gradingScheme=GradeCalculator.SVU_WEIGHTED,assignmentWeight=if(mcs)40.0 else 30.0,examWeight=if(mcs)60.0 else 70.0,passingGrade=60.0)
 private fun courses(mcs:Boolean,grade:Double=80.0,project:Double=100.0):List<CourseEntity> = (if(mcs)MastersAverage.mcsCodes.toList() else (1..15).map{"C$it"}).mapIndexed{i,code->CourseEntity(i+1L,1,code,code,academicYear=1,semester=1,assignmentGrade=grade,examGrade=grade)}+CourseEntity(16,1,"مشروع",if(mcs)"MPR"else"PRJ.40",academicYear=2,semester=2,examGrade=project)
 @Test fun mcsUsesFifteenCourseMeanAndProjectQuarterWithoutRoundingAverage(){val cs=courses(true);assertEquals(85.0,MastersAverage.calculate(cs,p(true)).value!!,1e-8);assertEquals(80.0,GradeCalculator.average(cs.dropLast(1),p(true))!!,1e-8);assertEquals(80.5,MastersAverage.calculate(courses(true,76.1,90.2),p(true)).value!!,1e-8)}
 @Test fun incompleteDuplicateAndTransferredGradesCannotCompleteMcs(){val cs=courses(true);assertNull(MastersAverage.calculate(cs.dropLast(1),p(true)).value);assertNull(MastersAverage.calculate(cs.map{if(it.id==1L)it.copy(examGrade=null)else it},p(true)).value);assertNull(MastersAverage.calculate(cs.map{if(it.id==1L)it.copy(passedWithoutGrade=true)else it},p(true)).value);assertNull(MastersAverage.calculate(cs.drop(1)+cs[1],p(true)).value)}
 @Test fun mbaUsesFixedSevenAndTwentyTwoUnitsAndRequiresDurationForGraduation(){val cs=courses(false).mapIndexed{i,c->if(i<15)c.copy(assignmentGrade=61.0+i,examGrade=61.0+i,creditHours=999)else c.copy(examGrade=96.0,creditHours=1)};assertEquals(((61..75).sum()*7+96*22)/127.0,MastersAverage.calculate(cs,p(false)).value!!,1e-8);assertFalse(StudentStandingCalculator.calculate("الجامعة الافتراضية السورية",p(false),cs).isGraduated);assertTrue(StudentStandingCalculator.calculate("الجامعة الافتراضية السورية",p(false),cs,true).isGraduated)}
 @Test fun failedProjectNeverGraduatesEvenWithHighAverage(){val cs=courses(false,100.0,59.0);assertFalse(MastersAverage.calculate(cs,p(false)).allPassed);assertFalse(StudentStandingCalculator.calculate("الجامعة الافتراضية السورية",p(false),cs,true).isGraduated)}
 @Test fun ftbaWeightsPassBoundaryAndIndependentFields(){val p=ProgramEntity(1,1,FinancialTechnologyCurriculum.NAME,gradingScheme=GradeCalculator.SVU_WEIGHTED,assignmentWeight=25.0,examWeight=75.0,passingGrade=60.0);val c=courses(true)[0].copy(assignmentGrade=80.0,examGrade=60.0);assertEquals(65.0,GradeCalculator.calculate(c,p).finalGrade!!,1e-8);val partial=c.copy(examGrade=null);assertNull(GradeCalculator.calculate(partial,p).finalGrade);assertEquals(80.0,PartialGradePreviewBuilder.forCourse(partial,p)!!.entered.single().value,1e-8);assertTrue(GradeCalculator.calculate(c.copy(assignmentGrade=59.1,examGrade=59.1),p).isPassed!!);assertFalse(GradeCalculator.calculate(c.copy(assignmentGrade=59.0,examGrade=59.0),p).isPassed!!);assertNull(GradeCalculator.calculate(c.copy(assignmentGrade=Double.NaN),p).finalGrade)}
 @Test fun overlappingExamsAndTouchingEdgesAreDifferent(){val a=AcademicEventEntity("a",1,"EXAM","a","",1000000,durationMinutes=60);assertFalse(JourneyPlanning.conflicts(a,a));assertTrue(JourneyPlanning.conflicts(a,a.copy(id="b",startsAt=a.startsAt+59*60000)));assertFalse(JourneyPlanning.conflicts(a,a.copy(id="b",startsAt=a.startsAt+60*60000)));assertFalse(JourneyPlanning.conflicts(a,a.copy(id="b",kind="ASSIGNMENT")))}
 @Test fun planRespectsDailyBudgetPriorLogsAndExamDay(){val now=JourneyPlanning.day(1900000000000);val exam=AcademicEventEntity("a",1,"EXAM","a","",JourneyPlanning.addDays(now,2));val logs=listOf(StudyLogEntity("x",1,now,30));val plan=JourneyPlanning.plan(listOf(exam),listOf(CoursePlanEntity(1,5,240)),logs,90,now);assertEquals(150,plan.sessions.sumOf{it.minutes});assertEquals(60,plan.shortages[1L]);assertTrue(plan.sessions.all{it.day<exam.startsAt});assertEquals(60,plan.sessions.filter{it.day==now}.sumOf{it.minutes})}
 @Test fun calendarDaysSurviveDaylightSaving(){val old=TimeZone.getDefault();try{TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));val d=Calendar.getInstance().apply{clear();set(2026,Calendar.MARCH,8)}.timeInMillis;assertEquals(23*3600000L,JourneyPlanning.addDays(d,1)-d);assertEquals(JourneyPlanning.addDays(d,1),JourneyPlanning.day(JourneyPlanning.addDays(d,1)))}finally{TimeZone.setDefault(old)}}
}
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class FinancialTechnologyTests {
 @Test fun seedingIsIdempotentAndPreservesGradesWhileArchivingOldProgramme()=runBlocking{
  val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),AcademicDatabase::class.java).allowMainThreadQueries().build()
  try{val d=db.academicDao();SeedData.seed(d);val old=d.getPrograms().first{DiplomacyCurriculum.isProgramme(it.name)};val c=d.getCourses().first{it.programId==old.id}.copy(directGrade=78.5,notes="علامة محفوظة");d.updateCourse(c);FinancialTechnologyCurriculum.seed(d);val first=d.getCourses();FinancialTechnologyCurriculum.seed(d);assertEquals(first,d.getCourses());assertEquals(c,d.getCourse(c.id));assertTrue(d.getPrograms().first{it.id==old.id}.isArchived)
   val p=d.getPrograms().single{it.name==FinancialTechnologyCurriculum.NAME};assertEquals(25.0,p.assignmentWeight,0.0);assertEquals(75.0,p.examWeight,0.0);assertEquals(60.0,p.passingGrade,0.0);val cs=d.getCourses().filter{it.programId==p.id};assertEquals(47,cs.size);assertEquals(listOf(12,12,12,11),(1..4).map{y->cs.count{it.academicYear==y}});assertEquals(7,cs.count{it.academicYear==2&&it.semester==1});assertEquals(47,cs.map{it.code}.toSet().size)
   val mba=d.getPrograms().single{MastersAverage.isMba(it)};val mc=d.getCourses().filter{it.programId==mba.id};assertEquals(16,mc.size);assertEquals(127,mc.sumOf{it.creditHours?:0});assertTrue(mc.all{it.creditHours==MastersAverage.units(it)})
  }finally{db.close()}
 }
 @Test fun bulkApplyAndUndoAreAtomicAndRejectStaleNotes()=runBlocking{
  val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),AcademicDatabase::class.java).allowMainThreadQueries().build()
  try{val d=db.academicDao();d.insertUniversity(UniversityEntity(1,"جامعة"));d.insertProgram(ProgramEntity(1,1,"برنامج",gradingScheme=GradeCalculator.SINGLE_FINAL_GRADE,passingGrade=50.0));val cs=(1..2).map{CourseEntity(it.toLong(),1,"مقرر $it","$it",academicYear=1,semester=1,directGrade=60.0)};cs.forEach{d.insertCourse(it)};val after=cs.map{it.copy(directGrade=80.0)}
   d.updateCourse(cs[1].copy(notes="أحدث"));assertTrue(runCatching{GradeBatchStore.apply(db,GradeBatchStore.Preview(cs,after))}.isFailure);assertEquals(cs[0],d.getCourse(1));assertTrue(d.getHistory().isEmpty())
   d.updateCourse(cs[1]);val ids=GradeBatchStore.apply(db,GradeBatchStore.Preview(cs,after));assertEquals(after,d.getCourses());d.updateCourse(after[1].copy(notes="لا تمسح"));assertTrue(runCatching{GradeBatchStore.undo(db,ids)}.isFailure);assertEquals(after[0],d.getCourse(1));d.updateCourse(after[1]);GradeBatchStore.undo(db,ids);assertEquals(cs,d.getCourses())
  }finally{db.close()}
 }
}
class ImportEncryptionTests {
 private val p=ProgramEntity(1,1,"برنامج",gradingScheme=GradeCalculator.SVU_WEIGHTED,assignmentWeight=25.0,examWeight=75.0,passingGrade=60.0)
 private val c=CourseEntity(2,1,"الاقتصاد","BEC",academicYear=1,semester=1,assignmentGrade=25.0)
 @Test fun excelTemplateRoundTripArabicNumbersAndClear(){val rows=GradeSpreadsheet.read(GradeSpreadsheet.template(listOf(c)).inputStream());assertEquals("BEC",rows.single()["code"]);val change=GradeSpreadsheet.preview(listOf(mapOf("code" to "BEC","assignmentGrade" to "٨٥٫٥","examGrade" to "۶۰")),listOf(c),p);assertEquals(85.5,change.after.single().assignmentGrade!!,0.0);assertEquals(60.0,change.after.single().examGrade!!,0.0);assertNull(GradeSpreadsheet.preview(listOf(mapOf("code" to "BEC","assignmentGrade" to "-")),listOf(c),p).after.single().assignmentGrade)}
 @Test fun spreadsheetRejectsDuplicateWrongFieldUnknownAndNonFinite(){listOf(listOf(mapOf("code" to "BEC","examGrade" to "70"),mapOf("code" to "BEC","examGrade" to "80")),listOf(mapOf("code" to "BAD","examGrade" to "70")),listOf(mapOf("code" to "BEC","theoryGrade" to "70")),listOf(mapOf("code" to "BEC","examGrade" to "NaN")),listOf(mapOf("code" to "BEC","examGrade" to "101"))).forEach{assertTrue(runCatching{GradeSpreadsheet.preview(it,listOf(c),p)}.isFailure)}}
 @Test fun singleProjectColumnMapsToProjectField(){val project=c.copy(code="MPR");val after=GradeSpreadsheet.preview(listOf(mapOf("code" to "MPR","directGrade" to "90")),listOf(project),p).after.single();assertNull(after.assignmentGrade);assertEquals(90.0,after.examGrade!!,0.0)}
 @Test fun encryptedBackupsArePortableRandomizedAndAuthenticated(){val plain="{\"notes\":\"درجات محفوظة\"}";val pw="test-only-password".toCharArray();val a=EncryptedBackup.encrypt(plain,pw);val b=EncryptedBackup.encrypt(plain,pw);assertNotEquals(a,b);assertEquals(plain,EncryptedBackup.decrypt(a,pw));assertTrue(runCatching{EncryptedBackup.decrypt(a,"wrong-password".toCharArray())}.isFailure);val json=JSONObject(a);val key="data";val value=json.getString(key);json.put(key,(if(value[0]=='0')"1"else"0")+value.drop(1));assertTrue(runCatching{EncryptedBackup.decrypt(json.toString(),pw)}.isFailure)}
 @Test fun planningRemapsIdsAndOldBackupLeavesPlanUntouched(){val data=PlanningBackup.Data(listOf(CoursePlanEntity(2,4,300)),listOf(StudyLogEntity(UUID.randomUUID().toString(),2,1900000000000,30)),StudySettingsEntity(dailyMinutes=120),listOf(ProgramStudyEntity(1,true)));val restored=PlanningBackup.decode(PlanningBackup.encode(data),mapOf(2L to 22L),mapOf(1L to 11L))!!;assertEquals(22L,restored.courses.single().courseId);assertEquals(11L,restored.programs.single().programId);assertEquals(120,restored.settings!!.dailyMinutes);assertNull(PlanningBackup.decode(null,emptyMap(),emptyMap()))}
}
