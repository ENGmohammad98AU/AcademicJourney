package com.academicjourney.app.domain
import com.academicjourney.app.data.*
object MastersAverage {
 val mcsCodes=setOf("STP","NTP","WP1","PRB","DBS","WP2","IAI","CYS","CIT","SWP","AWD","IDM","MAD","DSA","MLT")
 fun isMcs(p:ProgramEntity)=p.degreeType.contains("ماجستير")&&p.name.contains("علوم الحاسوب")
 fun isMba(p:ProgramEntity)=p.degreeType.contains("ماجستير")&&p.name.contains("إدارة الأعمال")
 fun applies(p:ProgramEntity)=isMcs(p)||isMba(p)
 fun units(c:CourseEntity)=if(c.code.trim().uppercase()=="PRJ.40")22 else 7
 data class Result(val value:Double?,val courseMean:Double?,val projectGrade:Double?,val complete:Boolean,val allPassed:Boolean,val explanation:String)
 fun calculate(courses:List<CourseEntity>,p:ProgramEntity):Result {
  val projectCode=if(isMcs(p))"MPR"else"PRJ.40";val project=courses.singleOrNull{it.code.trim().uppercase()==projectCode};val taught=courses.filter{it.code.trim().uppercase()!=projectCode}
  val valid=project!=null&&taught.size==15&&taught.map{it.code.trim().uppercase()}.toSet().size==15&&(!isMcs(p)||taught.map{it.code.trim().uppercase()}.toSet()==mcsCodes)
  val grades=taught.map{GradeCalculator.calculate(it,p).finalGrade};val pg=project?.let{GradeCalculator.calculate(it,p).finalGrade};val complete=valid&&grades.all{it!=null}&&pg!=null
  val mean=if(valid&&grades.all{it!=null})grades.filterNotNull().average()else null
  val value=if(!complete)null else if(isMcs(p))mean!!*.75+pg!!*.25 else courses.sumOf{GradeCalculator.calculate(it,p).finalGrade!!*units(it)}/courses.sumOf{units(it)}
  return Result(value,mean,pg,complete,valid&&courses.all{GradeCalculator.calculate(it,p).isPassed==true},if(isMcs(p))"المعدل النهائي = متوسط 15 مقررًا × 75% + درجة مشروع الماجستير × 25%. يظهر بعد اكتمال الدرجات."else"المعدل النهائي = (مجموع درجات المقررات × 7 + درجة المشروع × 22) ÷ مجموع الوحدات. لكل مقرر 7 وحدات وللمشروع 22 وحدة؛ مجموع الخطة الحالية 127 وحدة.")
 }
}
