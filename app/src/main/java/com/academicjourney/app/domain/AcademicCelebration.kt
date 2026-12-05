package com.academicjourney.app.domain

import com.academicjourney.app.data.CourseEntity
import com.academicjourney.app.data.ProgramEntity

sealed interface AcademicCelebration {
    data class CourseSuccess(val courseName: String) : AcademicCelebration
    data class YearPromotion(val year: Int) : AcademicCelebration
    data class Graduation(val programName: String) : AcademicCelebration
}

/** Detects only a new academic achievement caused by the grade being saved. */
object AcademicCelebrationDetector {
    fun detectTransition(universityName:String,program:ProgramEntity,before:List<CourseEntity>,after:List<CourseEntity>,durationConfirmed:Boolean=false):AcademicCelebration? {
        val newly=after.filter{c->GradeCalculator.calculate(c,program).isPassed==true&&before.firstOrNull{it.id==c.id}?.let{GradeCalculator.calculate(it,program).isPassed}!=true};if(newly.isEmpty())return null
        val a=StudentStandingCalculator.calculate(universityName,program,before,durationConfirmed);val z=StudentStandingCalculator.calculate(universityName,program,after,durationConfirmed)
        return when{!a.isGraduated&&z.isGraduated->AcademicCelebration.Graduation(program.name);(z.currentYear?:0)>(a.currentYear?:0)->AcademicCelebration.YearPromotion(z.currentYear!!);else->AcademicCelebration.CourseSuccess(if(newly.size==1)newly.first().name else "${newly.size} مقررات")}
    }
    fun detect(
        universityName: String,
        program: ProgramEntity,
        courses: List<CourseEntity>,
        originalCourse: CourseEntity,
        updatedCourse: CourseEntity,
        durationConfirmed:Boolean=false
    ): AcademicCelebration? {
        if (originalCourse.id != updatedCourse.id || originalCourse.programId != updatedCourse.programId) {
            return null
        }

        val wasPassed = GradeCalculator.calculate(originalCourse, program).isPassed == true
        val isNowPassed = GradeCalculator.calculate(updatedCourse, program).isPassed == true
        if (wasPassed || !isNowPassed) return null

        val before = StudentStandingCalculator.calculate(universityName, program, courses,durationConfirmed)
        val afterCourses = courses.map { course ->
            if (course.id == updatedCourse.id) updatedCourse else course
        }
        val after = StudentStandingCalculator.calculate(universityName, program, afterCourses,durationConfirmed)

        return when {
            !before.isGraduated && after.isGraduated ->
                AcademicCelebration.Graduation(program.name)
            before.currentYear != null &&
                after.currentYear != null &&
                after.currentYear > before.currentYear ->
                AcademicCelebration.YearPromotion(after.currentYear)
            else -> AcademicCelebration.CourseSuccess(updatedCourse.name)
        }
    }
}
