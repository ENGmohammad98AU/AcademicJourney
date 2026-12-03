package com.academicjourney.app.data
import com.academicjourney.app.domain.*
object FinancialTechnologyCurriculum {
 const val NAME="الإجازة في التكنولوجيا المالية وتحليل الأعمال"
 data class Subject(val year:Int,val semester:Int,val code:String,val name:String)
 val subjects=listOf(
  Subject(1,1,"GBS101","مهارات التواصل وحل المشكلات"),
  Subject(1,1,"GHS102","لغة الأعمال"),
  Subject(1,1,"GMA103","رياضيات الأعمال والتمويل"),
  Subject(1,1,"IPG107","مقدمة في البرمجة (Python)"),
  Subject(1,1,"BMN104","أساسيات إدارة الأعمال"),
  Subject(1,1,"BFB110","مقدمة في التمويل"),
  Subject(1,2,"BEC105","مبادئ الاقتصاد"),
  Subject(1,2,"BAC106","مبادئ المحاسبة والتحليل المالي"),
  Subject(1,2,"BQM111","إحصاءات الأعمال والتمويل"),
  Subject(1,2,"BFB108","أساسيات التكنولوجيا المالية"),
  Subject(1,2,"BQM112","مهارات Excel المتقدم وتحليل الجداول المالية"),
  Subject(1,2,"IIS113","قواعد البيانات واستعلامات SQL"),
  Subject(2,1,"BFB216","الإدارة المالية"),
  Subject(2,1,"BFB217","النقود والبنوك والأسواق المالية"),
  Subject(2,1,"BQM210","تحليل وعلم بيانات الأعمال (Python/NumPy/Pandas)"),
  Subject(2,1,"BQM218","الرياضيات لعلوم البيانات والتمويل الكمي"),
  Subject(2,1,"IIS212","نظم المعلومات المالية"),
  Subject(2,1,"BMN109","أخلاقيات تحليل الأعمال والتشريعات المالية والامتثال"),
  Subject(2,1,"BFB207","النمذجة المالية"),
  Subject(2,2,"BQM208","الاقتصاد القياسي المالي والسلاسل الزمنية"),
  Subject(2,2,"BFB215","الاستثمارات وإدارة المحافظ المالية"),
  Subject(2,2,"BFB213","الصيرفة الرقمية"),
  Subject(2,2,"BFB206","أنظمة الدفع الإلكتروني"),
  Subject(2,2,"IPG211","هياكل البيانات والخوارزميات لتحليل الأعمال"),
  Subject(3,1,"IIS302","البلوكشين والعقود الذكية"),
  Subject(3,1,"IIS309","ذكاء الأعمال وتصور البيانات"),
  Subject(3,1,"IIS312","التعلم الآلي لتحليل الأعمال"),
  Subject(3,1,"BQM307","التمويل الكمي والحاسوبي"),
  Subject(3,1,"IIS308","هندسة البيانات المالية والحوسبة السحابية"),
  Subject(3,1,"IPG205","أساسيات البرمجة الإحصائية لتحليل البيانات – R"),
  Subject(3,2,"IIS317","الأمن السيبراني المالي"),
  Subject(3,2,"BFB303","العملات الرقمية والتمويل اللامركزي (DeFi)"),
  Subject(3,2,"BFB321","إدارة المخاطر المالية"),
  Subject(3,2,"IPG318","البرمجة وواجهات Open Banking وAPIs"),
  Subject(3,2,"IIS316","التكنولوجيا التنظيمية (RegTech)"),
  Subject(3,2,"IIS304","إنترنت الأشياء وتقنيات التأمين الرقمي"),
  Subject(4,1,"BQM315","البيانات الضخمة وتحليلاتها في التمويل"),
  Subject(4,1,"BFB305","التداول الخوارزمي والأسواق الرقمية"),
  Subject(4,1,"IIS313","الذكاء الاصطناعي التوليدي في الأعمال"),
  Subject(4,1,"BQM314","التنبؤ بالأعمال والتحليلات التنبؤية"),
  Subject(4,1,"BQM311","علوم القرارات وبحوث العمليات"),
  Subject(4,1,"GHS320","مشروع التخرج (1)"),
  Subject(4,2,"BMN306","إدارة المنتجات المالية الرقمية"),
  Subject(4,2,"IIS319","حوكمة البيانات وإدارة مشاريع التحليل"),
  Subject(4,2,"BMN323","القيادة والتحول الرقمي"),
  Subject(4,2,"IIS322","مختبر التكنولوجيا المالية وتحليل البيانات"),
  Subject(4,2,"GHS401","مشروع التخرج (2)")
 )
 suspend fun seed(dao:AcademicDao){
  dao.getPrograms().filter{DiplomacyCurriculum.isProgramme(it.name)}.forEach{dao.setProgramArchived(it.id,true)}
  val mba=dao.getPrograms().filter{MastersAverage.isMba(it)}.map{it.id}.toSet()
  dao.getCourses().filter{it.programId in mba&&it.creditHours!=MastersAverage.units(it)}.forEach{dao.updateCourse(it.copy(creditHours=MastersAverage.units(it)))}
  val u=dao.getUniversities().firstOrNull{it.name=="الجامعة الافتراضية السورية"}?:return
  val existing=dao.getPrograms().firstOrNull{it.universityId==u.id&&it.name==NAME}
  val p=existing?:ProgramEntity(universityId=u.id,name=NAME,degreeType="إجازة",gradingScheme=GradeCalculator.SVU_WEIGHTED,assignmentWeight=25.0,examWeight=75.0,passingGrade=60.0)
  val id=existing?.id?:dao.insertProgram(p)
  if(existing!=null&&(p.gradingScheme!=GradeCalculator.SVU_WEIGHTED||p.assignmentWeight!=25.0||p.examWeight!=75.0||p.passingGrade!=60.0)){
   dao.updateProgram(p.copy(gradingScheme=GradeCalculator.SVU_WEIGHTED,assignmentWeight=25.0,examWeight=75.0,passingGrade=60.0))
   dao.getCourses().filter{it.programId==id&&it.directGrade!=null&&it.assignmentGrade==null&&it.examGrade==null}.forEach{dao.updateCourse(it.copy(assignmentGrade=it.directGrade,examGrade=it.directGrade))}
  }
  val codes=dao.getCourses().filter{it.programId==id}.map{it.code}.toSet()
  subjects.filter{it.code !in codes}.forEach{dao.insertCourse(CourseEntity(programId=id,name=it.name,code=it.code,academicYear=it.year,semester=it.semester))}
 }
}
