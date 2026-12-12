package com.academicjourney.app.domain

import com.academicjourney.app.data.CourseEntity
import com.academicjourney.app.data.HighSchoolGradeEntity
import com.academicjourney.app.data.ProgramEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorTests {
    @Test
    fun bscmEnglishWeightsAreScopedToTwoLevelsAndFlowIntoAverages() {
        val bscm = program(GradeCalculator.SVU_WEIGHTED, 25.0, 75.0, 60.0, "علوم الإدارة – إدارة الموارد البشرية")
        val l4 = course(code = "L4", assignmentGrade = 100.0, examGrade = 60.0, creditHours = 3)
        val l5 = l4.copy(id = 2, code = "L5", assignmentGrade = 60.0, examGrade = 100.0)
        val accounting = l4.copy(id = 3, code = "BAC504", creditHours = 5)
        val courses = listOf(l4, l5, accounting)
        assertEquals(listOf(68.0, 92.0, 70.0), courses.map { GradeCalculator.calculate(it, bscm).finalGrade })
        assertEquals(830.0 / 11, GradeCalculator.overallAverage(courses, bscm)!!, 1e-9)
        assertEquals(70.0, GradeCalculator.calculate(l4, bscm.copy(name = "التكنولوجيا المالية وتحليل الأعمال")).finalGrade!!, 0.0)
        assertTrue(GradeExplanation.course(l5, bscm).first().contains("60 × 20% + الامتحان 100 × 80% = 92"))
        assertTrue(GradeExplanation.programWeights(courses, bscm).contains("L4 وL5"))
    }

    @Test
    fun bscmPartialGradesStayIncompleteAndAssistanceFollowsRounding() {
        val p = program(GradeCalculator.SVU_WEIGHTED, 25.0, 75.0, 60.0, "علوم الإدارة – إدارة الموارد البشرية")
        val c = course(code = "L5", assignmentGrade = 2.0, examGrade = 60.0)
        val result = GradeCalculator.calculate(c, p)
        assertEquals(48.4, result.rawGrade!!, 1e-9)
        assertEquals(49.0, result.roundedGrade!!, 0.0)
        assertEquals(1, result.assistancePoints)
        assertEquals(50.0, result.finalGrade!!, 0.0)
        assertNull(GradeCalculator.calculate(c.copy(assignmentGrade = null), p).finalGrade)
        assertNull(GradeCalculator.average(listOf(c.copy(examGrade = null)), p))
        assertTrue(GradeCalculator.calculate(c.copy(code = "L3", passedWithoutGrade = true), p).passedWithoutGrade)
    }

    @Test
    fun bscmEnglishPassesAtFiftyAndNeverReceivesAssistanceTowardsSixty() {
        val p = program(GradeCalculator.SVU_WEIGHTED, 25.0, 75.0, 60.0, "علوم الإدارة – إدارة الموارد البشرية")
        for (code in listOf("L4", "L5")) {
            fun result(mark: Double) = GradeCalculator.calculate(
                course(code = code, assignmentGrade = mark, examGrade = mark), p
            )
            assertEquals(false, result(47.0).isPassed)
            assertEquals(0, result(47.0).assistancePoints)
            for (mark in listOf(48, 49, 50, 55, 58, 59)) {
                val r = result(mark.toDouble())
                assertEquals(true, r.isPassed)
                assertEquals(maxOf(50 - mark, 0), r.assistancePoints)
                assertEquals(maxOf(50, mark).toDouble(), r.finalGrade!!, 0.0)
            }
        }
    }

    @Test
    fun bscmEnglishPassesCountTowardsHoursWithoutChangingOtherThresholds() {
        val p = program(GradeCalculator.SVU_WEIGHTED, 25.0, 75.0, 60.0, "علوم الإدارة – إدارة الموارد البشرية")
        val l4 = course(code = "L4", assignmentGrade = 70.0, examGrade = 45.0, creditHours = 3)
        val l5 = l4.copy(id = 2, code = "L5", assignmentGrade = 0.0, examGrade = 73.0)
        val accounting = l4.copy(id = 3, code = "BAC504", assignmentGrade = 50.0, examGrade = 50.0, creditHours = 5)
        val courses = listOf(l4, l5, accounting)
        val standing = StudentStandingCalculator.calculate("الجامعة الافتراضية السورية", p, courses)
        assertEquals(2, standing.passedCourses)
        assertEquals(6, standing.earnedCreditHours)
        assertEquals(54.5, GradeCalculator.average(listOf(l4, l5), p)!!, 0.0)
        assertEquals(false, GradeCalculator.calculate(accounting, p).isPassed)
        assertEquals(60.0, GradeCalculator.calculate(accounting.copy(assignmentGrade = 59.0, examGrade = 59.0), p).finalGrade!!, 0.0)
        assertEquals(false, GradeCalculator.calculate(l4, p.copy(name = "التكنولوجيا المالية وتحليل الأعمال")).isPassed)
        assertTrue(GradeExplanation.course(l4, p).last().contains("50/100"))
        val summary = GradeExplanation.passingGrades(courses, p)
        assertTrue(summary.contains("50/100 لمقررات L4 وL5"))
        assertTrue(summary.contains("60/100 لبقية المقررات"))
    }

    @Test
    fun scientificPercentageExcludesFrenchAndReligion() {
        val grades = listOf(
            highSchool("العربية", 400, true, 400),
            highSchool("الإنكليزية", 300, true, 300),
            highSchool("الفرنسية", 300, false, 0),
            highSchool("الوطنية", 200, true, 200),
            highSchool("الرياضيات", 600, true, 600),
            highSchool("الفيزياء", 400, true, 400),
            highSchool("الكيمياء", 200, true, 200),
            highSchool("الأحياء", 300, true, 300),
            highSchool("الديانة", 200, false, 0)
        )

        val result = HighSchoolCalculator.calculate(grades)

        assertEquals(2400, result.maximumGrade)
        assertEquals(2400, result.totalGrade)
        assertEquals(100.0, result.percentage, 0.001)
    }

    @Test
    fun literaryPercentageExcludesFrenchOnly() {
        val grades = listOf(
            highSchool("العربية", 600, true, 300),
            highSchool("الفلسفة", 400, true, 200),
            highSchool("التاريخ", 300, true, 150),
            highSchool("الجغرافيا", 300, true, 150),
            highSchool("الديانة", 200, true, 100),
            highSchool("الإنكليزية", 400, true, 200),
            highSchool("الفرنسية", 400, false, 400)
        )

        val result = HighSchoolCalculator.calculate(grades)

        assertEquals(2200, result.maximumGrade)
        assertEquals(1100, result.totalGrade)
        assertEquals(50.0, result.percentage, 0.001)
    }

    @Test
    fun subjectPercentageIsCalculatedIndependentlyForEachHighSchoolSubject() {
        val entered = highSchool("الفيزياء", 400, true, 300)
        val missing = entered.copy(subject = "الكيمياء", maxGrade = 200, grade = null)

        assertEquals(75.0, HighSchoolCalculator.subjectPercentage(entered) ?: 0.0, 0.001)
        assertNull(HighSchoolCalculator.subjectPercentage(missing))
    }

    @Test
    fun universityGradeRulesHandleWeightedAndPracticalTheoryPrograms() {
        val weighted = program(GradeCalculator.SVU_WEIGHTED, 20.0, 80.0, 50.0)
        val weightedResult = GradeCalculator.calculate(
            course(assignmentGrade = 100.0, examGrade = 50.0),
            weighted
        )
        assertEquals(60.0, weightedResult.finalGrade ?: 0.0, 0.001)
        assertTrue(weightedResult.isPassed == true)

        val practicalTheory = program(GradeCalculator.PRACTICAL_THEORY, 0.0, 0.0, 60.0)
        val invalid = GradeCalculator.calculate(
            course(practicalGrade = 60.0, theoryGrade = 50.0),
            practicalTheory
        )
        assertNull(invalid.finalGrade)
        assertNull(invalid.isPassed)

        val failed = GradeCalculator.calculate(
            course(practicalGrade = 25.0, theoryGrade = 30.0),
            practicalTheory
        )
        assertFalse(failed.isPassed == true)
    }

    @Test
    fun practicalGradeCanBeStoredWithoutTheoryAndRemainsPending() {
        val practicalTheory = program(GradeCalculator.PRACTICAL_THEORY, 0.0, 0.0, 50.0)
        val partial = course(practicalGrade = 35.0, theoryGrade = null)

        assertNull(GradeCalculator.validatePartialPracticalTheory(35.0, null))
        assertNull(GradeCalculator.calculate(partial, practicalTheory).finalGrade)
        assertNull(GradeCalculator.calculate(partial, practicalTheory).isPassed)
    }

    @Test
    fun singleFinalGradeUsesOneFieldAndPassesAtFiftyAfterCeiling() {
        val translation = program(
            GradeCalculator.SINGLE_FINAL_GRADE,
            assignment = 0.0,
            exam = 0.0,
            passing = 50.0,
            name = "الترجمة في اللغة الإنكليزية – التعليم المفتوح"
        )

        val missing = GradeCalculator.calculate(course(), translation)
        val failed = GradeCalculator.calculate(course(directGrade = 49.0), translation)
        val roundedPass = GradeCalculator.calculate(course(directGrade = 49.1), translation)

        assertNull(missing.finalGrade)
        assertFalse(failed.isPassed == true)
        assertEquals(49.1, roundedPass.rawGrade ?: 0.0, 0.001)
        assertEquals(50.0, roundedPass.finalGrade ?: 0.0, 0.001)
        assertTrue(roundedPass.isPassed == true)
        assertNull(PartialGradePreviewBuilder.forCourse(course(directGrade = 75.0), translation))
    }

    @Test
    fun partialPreviewShowsEnteredPracticalAndNamesMissingTheory() {
        val preview = PartialGradePreviewBuilder.forCourse(
            course(practicalGrade = 35.0, theoryGrade = null),
            program(GradeCalculator.PRACTICAL_THEORY, 0.0, 0.0, 50.0)
        )

        assertEquals(1, preview?.entered?.size)
        assertEquals("درجة العملي", preview?.entered?.single()?.label)
        assertEquals(35.0, preview?.entered?.single()?.value ?: 0.0, 0.001)
        assertEquals("لم يتم إدخال درجة النظري بعد.", preview?.missingNotice)
    }

    @Test
    fun partialPreviewDisappearsWhenNoGradeOrAllGradesArePresent() {
        assertNull(
            PartialGradePreviewBuilder.build(
                listOf("درجة العملي" to null, "درجة النظري" to null)
            )
        )
        assertNull(
            PartialGradePreviewBuilder.build(
                listOf("درجة العملي" to 35.0, "درجة النظري" to 45.0)
            )
        )
    }

    @Test
    fun partialComponentsStillRejectAnImpossibleTotal() {
        assertEquals(
            "يجب أن يكون مجموع الدرجات المدخلة بين 0 و100.",
            GradeCalculator.validatePartialPracticalTheory(75.0, 30.0)
        )
        assertEquals(
            "يجب أن يكون مجموع الدرجات المدخلة بين 0 و100.",
            GradeCalculator.validatePartialAndalus(60.0, 45.0, null)
        )
    }

    @Test
    fun andalusGradeAddsStudentWorkPracticalExamAndTheoryWithoutExceeding100() {
        val andalus = program(
            GradeCalculator.ANDALUS_SPLIT_PRACTICAL_THEORY,
            assignment = 0.0,
            exam = 0.0,
            passing = 60.0
        )
        val passed = GradeCalculator.calculate(
            course(studentWorkGrade = 20.0, practicalExamGrade = 20.0, theoryGrade = 30.0),
            andalus
        )
        assertEquals(70.0, passed.finalGrade ?: 0.0, 0.001)
        assertTrue(passed.isPassed == true)

        val invalid = GradeCalculator.calculate(
            course(studentWorkGrade = 40.0, practicalExamGrade = 30.0, theoryGrade = 31.0),
            andalus
        )
        assertNull(invalid.finalGrade)
        assertEquals(
            "يجب أن يكون مجموع أعمال الطالب والامتحان العملي والنظري بين 0 و100.",
            GradeCalculator.validateAndalus(40.0, 30.0, 31.0)
        )
    }

    @Test
    fun everyUniversityFractionIsRoundedUp() {
        val weighted = program(GradeCalculator.SVU_WEIGHTED, 20.0, 80.0, 50.0)
        val result = GradeCalculator.calculate(
            course(assignmentGrade = 76.5, examGrade = 76.0),
            weighted
        )

        assertEquals(76.1, result.rawGrade ?: 0.0, 0.001)
        assertEquals(77.0, result.roundedGrade ?: 0.0, 0.001)
        assertEquals(77.0, result.finalGrade ?: 0.0, 0.001)
    }

    @Test
    fun mediaAndHumanResourcesReceiveOnlyNeededAssistanceUpToTwoPoints() {
        val media = program(
            GradeCalculator.SVU_WEIGHTED,
            assignment = 20.0,
            exam = 80.0,
            passing = 50.0,
            name = "الإعلام والاتصال"
        )
        val onePoint = GradeCalculator.calculate(course(assignmentGrade = 49.0, examGrade = 49.0), media)
        val twoPoints = GradeCalculator.calculate(course(assignmentGrade = 48.0, examGrade = 48.0), media)
        val outsideLimit = GradeCalculator.calculate(course(assignmentGrade = 47.0, examGrade = 47.0), media)

        assertEquals(1, onePoint.assistancePoints)
        assertEquals(50.0, onePoint.finalGrade ?: 0.0, 0.001)
        assertTrue(onePoint.isPassed == true)
        assertEquals(2, twoPoints.assistancePoints)
        assertEquals(50.0, twoPoints.finalGrade ?: 0.0, 0.001)
        assertTrue(twoPoints.isPassed == true)
        assertEquals(0, outsideLimit.assistancePoints)
        assertEquals(47.0, outsideLimit.finalGrade ?: 0.0, 0.001)
        assertFalse(outsideLimit.isPassed == true)

        val humanResources = program(
            GradeCalculator.SVU_WEIGHTED,
            assignment = 25.0,
            exam = 75.0,
            passing = 60.0,
            name = "علوم الإدارة – إدارة الموارد البشرية"
        )
        val hrResult = GradeCalculator.calculate(course(assignmentGrade = 59.0, examGrade = 59.0), humanResources)
        assertEquals(1, hrResult.assistancePoints)
        assertEquals(60.0, hrResult.finalGrade ?: 0.0, 0.001)
    }

    @Test
    fun assistanceDoesNotApplyToSvuMasters() {
        val master = program(
            GradeCalculator.SVU_WEIGHTED,
            assignment = 30.0,
            exam = 70.0,
            passing = 60.0,
            name = "ماجستير التأهيل والتخصص في إدارة الأعمال"
        )
        val result = GradeCalculator.calculate(course(assignmentGrade = 59.0, examGrade = 59.0), master)

        assertEquals(0, result.assistancePoints)
        assertEquals(59.0, result.finalGrade ?: 0.0, 0.001)
        assertFalse(result.isPassed == true)
    }

    @Test
    fun mbaAndMcsProjectsUseOneDirectProjectGrade() {
        val mba = program(
            GradeCalculator.SVU_WEIGHTED,
            assignment = 30.0,
            exam = 70.0,
            passing = 60.0,
            name = "ماجستير التأهيل والتخصص في إدارة الأعمال"
        )
        val mcs = program(
            GradeCalculator.SVU_WEIGHTED,
            assignment = 40.0,
            exam = 60.0,
            passing = 60.0,
            name = "ماجستير التأهيل والتخصص في علوم الحاسوب"
        )
        val mbaProject = course(code = "PRJ.40", examGrade = 78.4)
        val mcsProject = course(code = "MPR", examGrade = 64.0)

        assertTrue(ProjectGradePolicy.usesSingleProjectGrade(mbaProject, mba))
        assertTrue(ProjectGradePolicy.usesSingleProjectGrade(mcsProject, mcs))
        assertEquals(78.4, GradeCalculator.calculate(mbaProject, mba).rawGrade ?: 0.0, 0.001)
        assertEquals(79.0, GradeCalculator.calculate(mbaProject, mba).finalGrade ?: 0.0, 0.001)
        assertEquals(64.0, GradeCalculator.calculate(mcsProject, mcs).finalGrade ?: 0.0, 0.001)
        assertNull(PartialGradePreviewBuilder.forCourse(mbaProject, mba))
    }

    @Test
    fun legacyProjectComponentsKeepTheirPreviousWeightedResult() {
        val mcs = program(
            GradeCalculator.SVU_WEIGHTED,
            assignment = 40.0,
            exam = 60.0,
            passing = 60.0,
            name = "ماجستير التأهيل والتخصص في علوم الحاسوب"
        )
        val legacy = course(code = "MPR", assignmentGrade = 80.0, examGrade = 70.0)

        assertEquals(74.0, ProjectGradePolicy.displayedGrade(legacy, mcs) ?: 0.0, 0.001)
        assertEquals(74.0, GradeCalculator.calculate(legacy, mcs).finalGrade ?: 0.0, 0.001)
    }

    @Test
    fun weightedAverageUsesCreditHours() {
        val weighted = program(GradeCalculator.SVU_WEIGHTED, 20.0, 80.0, 50.0)
        val courses = listOf(
            course(id = 1, assignmentGrade = 100.0, examGrade = 100.0, creditHours = 6),
            course(id = 2, assignmentGrade = 50.0, examGrade = 50.0, creditHours = 3)
        )

        assertEquals(83.333, GradeCalculator.average(courses, weighted) ?: 0.0, 0.01)
    }

    @Test
    fun recognizedPassCountsAsSuccessWithoutEnteringTheAverage() {
        val weighted = program(GradeCalculator.SVU_WEIGHTED, 20.0, 80.0, 60.0)
        val recognized = course(id = 1, creditHours = 5, passedWithoutGrade = true)
        val graded = course(id = 2, assignmentGrade = 80.0, examGrade = 80.0, creditHours = 5)

        val recognizedResult = GradeCalculator.calculate(recognized, weighted)

        assertTrue(recognizedResult.isPassed == true)
        assertTrue(recognizedResult.passedWithoutGrade)
        assertNull(recognizedResult.finalGrade)
        assertEquals(80.0, GradeCalculator.average(listOf(recognized, graded), weighted) ?: 0.0, 0.001)
    }

    private fun highSchool(name: String, maximum: Int, included: Boolean, grade: Int) =
        HighSchoolGradeEntity(
            branch = "test",
            subject = name,
            maxGrade = maximum,
            includedInPercentage = included,
            displayOrder = 0,
            grade = grade
        )

    private fun program(
        scheme: String,
        assignment: Double,
        exam: Double,
        passing: Double,
        name: String = "اختبار"
    ) =
        ProgramEntity(
            id = 1,
            universityId = 1,
            name = name,
            gradingScheme = scheme,
            assignmentWeight = assignment,
            examWeight = exam,
            passingGrade = passing
        )

    private fun course(
        id: Long = 1,
        name: String = "اختبار",
        code: String = "",
        practicalGrade: Double? = null,
        theoryGrade: Double? = null,
        assignmentGrade: Double? = null,
        examGrade: Double? = null,
        studentWorkGrade: Double? = null,
        practicalExamGrade: Double? = null,
        directGrade: Double? = null,
        creditHours: Int? = null,
        academicYear: Int = 1,
        semester: Int = 1,
        passedWithoutGrade: Boolean = false
    ) = CourseEntity(
        id = id,
        programId = 1,
        name = name,
        code = code,
        academicYear = academicYear,
        semester = semester,
        practicalGrade = practicalGrade,
        theoryGrade = theoryGrade,
        assignmentGrade = assignmentGrade,
        examGrade = examGrade,
        studentWorkGrade = studentWorkGrade,
        practicalExamGrade = practicalExamGrade,
        directGrade = directGrade,
        creditHours = creditHours,
        passedWithoutGrade = passedWithoutGrade
    )
}
