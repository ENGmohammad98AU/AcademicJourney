package com.academicjourney.app.data

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.academicjourney.app.domain.GradeCalculator
import com.academicjourney.app.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JourneyUiTests {
    @get:Rule val compose = createComposeRule()
    private val p = ProgramEntity(2, 1, "برنامج الاختبار", gradingScheme = GradeCalculator.PRACTICAL_THEORY, passingGrade = 50.0)
    private val c = CourseEntity(3, 2, "مادة الاختبار", "101", academicYear = 1, semester = 1, practicalGrade = 20.0)

    @Test fun bscmEnglishPreviewAndReportUseTheSeededCourseWithoutChangingItsMarks() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(app, AcademicDatabase::class.java)
            .allowMainThreadQueries().build()
        val (program, english) = try {
            runBlocking {
                val dao = db.academicDao()
                SeedData.seed(dao)
                val program = dao.getPrograms().single { it.name.contains("علوم الإدارة") }
                program to dao.getCourses().filter { it.programId == program.id && it.code in setOf("L4", "L5") }
            }
        } finally { db.close() }
        assertEquals(2, english.size)
        english.forEach {
            val marks = it.copy(assignmentGrade = 70.0, examGrade = 45.0)
            assertEquals("الوظيفة (20%): 70.00\nالامتحان (80%): 45.00", AcademicReportPdf.components(marks, program))
            val result = GradeCalculator.calculate(marks, program)
            assertEquals(50.0, result.finalGrade!!, 0.0)
            assertEquals(true, result.isPassed)
            assertEquals(0, result.assistancePoints)
        }
        val l4 = english.single { it.code == "L4" }.copy(assignmentGrade = 70.0)
        lateinit var root: View
        var saved: CourseEntity? = null
        compose.setContent {
            val view = LocalView.current
            SideEffect { root = view.rootView }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
                AcademicJourneyTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        JourneyHeading(program.name, l4.name + " • L4")
                        GradeEntryCard(l4, program) { saved = it }
                    }
                }
            }
        }
        compose.onNodeWithText("الوظيفة 20% والامتحان 80%", substring = true).assertIsDisplayed()
        compose.onNodeWithText("حد النجاح: 50/100", substring = true).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("درجة الامتحان")).performTextInput("45")
        compose.onNodeWithText("50.00/100").assertIsDisplayed()
        compose.onNodeWithText("ناجح").assertIsDisplayed()
        compose.onNodeWithText("تحديث الدرجات المتاحة").performClick()
        compose.runOnIdle { assertEquals(l4.copy(examGrade = 45.0), saved) }
        capture(root, "bscm-english")
    }

    @Test fun partialGradeStaysVisibleAndDraftSurvivesCollapse() {
        val vm = AcademicViewModel(ApplicationProvider.getApplicationContext<Application>())
        var saved: CourseEntity? = null
        compose.setContent {
            AcademicJourneyTheme {
                var expanded by remember { mutableStateOf(false) }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    CourseAccordion(c, p, expanded, { expanded = !expanded }, { saved = it }, vm, {})
                }
            }
        }
        compose.onNodeWithText("لم يتم إدخال درجة النظري بعد.").assertExists()
        compose.onNodeWithText(c.name).performClick()
        compose.onNode(hasSetTextAction() and hasText("درجة النظري")).performScrollTo().performTextInput("60")
        compose.onNodeWithText(c.name).performScrollTo().performClick()
        compose.onNodeWithText(c.name).performClick()
        compose.onNode(hasSetTextAction() and hasText("درجة النظري")).assertTextContains("60")
        compose.onNodeWithText("تحديث الدرجات المتاحة").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(60.0, saved?.theoryGrade); assertEquals(20.0, saved?.practicalGrade) }
    }

    @Test fun dashboardRendersFourNavigationDestinations() {
        lateinit var rootView: View
        compose.setContent {
            val view = LocalView.current
            SideEffect { rootView = view.rootView }
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
            ) {
                AcademicJourneyTheme {
                    JourneyDashboard(listOf(UniversityEntity(1, "جامعة الاختبار")), listOf(p), listOf(c), emptyList(),
                        p.id, 0, {}, {}, {}, {}, {})
                }
            }
        }
        listOf("الرئيسية", "مواعيدي", "الإحصائيات", "المزيد").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText(p.name).assertExists()
        capture(rootView, "dashboard")
    }

    private fun capture(rootView: View, name: String) {
        // Robolectric has no hardware frame producer for Compose's forceRedraw/PixelCopy.
        // Draw the real measured Android view with native Skia, as ShadowPixelCopy does.
        compose.runOnIdle {
            assertTrue(rootView.width > 0 && rootView.height > 0)
            val image = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
            rootView.draw(Canvas(image))
            val file = File("build/reports/journey-ui/$name.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun programsRememberDifferentTermsAndSearchAcrossYears() {
        val vm = AcademicViewModel(ApplicationProvider.getApplicationContext<Application>())
        val second = c.copy(id = 4, name = "الإحصاء", code = "ST202", academicYear = 2, semester = 2)
        val other = p.copy(id = 5, name = "برنامج آخر")
        var program by mutableStateOf(p)
        compose.setContent {
            AcademicJourneyTheme {
                key(program.id) {
                    val courses = if (program == p) listOf(c, second) else listOf(c.copy(id = 6, programId = other.id))
                    ProgramMaterials(program, courses, emptyList(), vm, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithContentDescription("السنة الثانية، الفصل الثاني").performClick()
        compose.onNodeWithText(second.name).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("١٠١")
        compose.onNodeWithText(c.name).assertIsDisplayed()
        compose.onNodeWithContentDescription("مسح البحث والتصفية").performClick()
        compose.onNodeWithText(second.name).assertIsDisplayed()
        compose.runOnIdle { program = other }
        compose.onNodeWithText("اختر السنة").assertIsDisplayed()
        compose.onNodeWithText("السنة الأولى").performClick()
        compose.runOnIdle { program = p }
        compose.onNodeWithText(second.name).assertIsDisplayed()
        compose.onNodeWithText(c.name).assertDoesNotExist()
        compose.runOnIdle { program = other }
        compose.onNodeWithText(c.name).assertIsDisplayed()
    }

    @Test fun scheduleAndEditFromClosedTileWithoutChangingGradesOrOtherCourses() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AcademicViewModel(app)
        val dao = AcademicDatabase.get(app).academicDao()
        val program = p.copy(name = "الهندسة الطبية")
        val first = c.copy(name = "الرياضيات الهندسية")
        val neighbor = c.copy(id = 4, code = "102", name = "الفيزياء الطبية", theoryGrade = 58.0)
        val courses = listOf(first, neighbor)
        runBlocking {
            dao.insertUniversity(UniversityEntity(1, "جامعة الاختبار"))
            dao.insertProgram(program)
            courses.forEach { dao.insertCourse(it) }
        }
        lateinit var rootView: View
        compose.setContent {
            val view = LocalView.current
            SideEffect { rootView = view.rootView }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
                AcademicJourneyTheme {
                    val events by vm.events.collectAsState()
                    ProgramMaterials(program, courses, events, vm, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("السنة الأولى").performClick()
        val a = compose.onNodeWithText(first.name).fetchSemanticsNode().boundsInRoot
        val b = compose.onNodeWithText(neighbor.name).fetchSemanticsNode().boundsInRoot
        assertTrue(a.left > b.left && a.top == b.top)
        compose.onNodeWithText("لم يتم إدخال درجة النظري بعد.").assertIsDisplayed()
        compose.onNodeWithContentDescription("إضافة موعد: ${first.name}").performClick()
        compose.onNodeWithText("اختر المادة").assertDoesNotExist()
        compose.onNodeWithText("تسليم وظيفة").performClick()
        compose.onNodeWithText("حفظ الموعد").performClick()
        compose.onNodeWithText("موعد جديد").assertDoesNotExist()
        // Room resumes on the Android main looper, outside Compose's test clock.
        fun awaitKind(kind: String) {
            try {
                compose.waitUntil(10_000) {
                    compose.waitForIdle()
                    vm.events.value.singleOrNull()?.kind == kind
                }
            } catch (timeout: ComposeTimeoutException) {
                val stored = runBlocking { dao.getEvents() }.map { it.kind }
                throw AssertionError("Expected $kind, stored=$stored, message=${vm.message.value}", timeout)
            }
        }
        awaitKind("ASSIGNMENT")
        val created = vm.events.value.single()
        assertEquals(first.id, created.courseId)
        assertEquals("ASSIGNMENT", created.kind)
        compose.onNodeWithText(created.title).performClick()
        compose.onNodeWithText("تعديل الموعد").assertIsDisplayed()
        compose.onNodeWithText("امتحان").performClick()
        compose.onNodeWithText("حفظ الموعد").performClick()
        awaitKind("EXAM")
        assertEquals(created.id, vm.events.value.single().id)
        assertEquals(first.id, vm.events.value.single().courseId)
        assertEquals(courses, runBlocking { dao.getCourses() }.sortedBy { it.id })
        compose.onNodeWithText("امتحان").assertIsDisplayed()
        capture(rootView, "course-cards")
        compose.onNodeWithText(first.name).performClick()
        val theory = hasSetTextAction() and hasText("درجة النظري")
        compose.onNode(theory).performScrollTo().performTextInput("68")
        compose.onNodeWithContentDescription("طي التفاصيل").performScrollTo().performClick()
        compose.onNodeWithText(first.name).performClick()
        compose.onNode(theory).assertTextContains("68")
    }

    @Test fun diplomacyHasOneEditableFieldAndKeepsLegacyPartialVisible() {
        var saved: CourseEntity? = null
        val diploma = p.copy(name = "الدراسات الدولية والدبلوماسية – التعليم المفتوح",
            gradingScheme = DiplomacyCurriculum.GRADING_SCHEME, passingGrade = 50.0)
        compose.setContent {
            AcademicJourneyTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GradeEntryCard(c, diploma) { saved = it }
                }
            }
        }
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        compose.onNodeWithText("العملي المحفوظ سابقًا").assertExists()
        compose.onNodeWithText("لم يتم إدخال الدرجة النهائية بعد.").assertExists()
        compose.onNode(hasSetTextAction() and hasText("الدرجة النهائية")).performScrollTo().performTextInput("76.1")
        compose.onNodeWithText("حفظ الدرجة النهائية").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(76.1, saved!!.directGrade!!, 0.0001)
            assertEquals(20.0, saved!!.practicalGrade!!, 0.0)
            assertEquals(77.0, GradeCalculator.calculate(saved!!, diploma).finalGrade!!, 0.0)
        }
    }
}
