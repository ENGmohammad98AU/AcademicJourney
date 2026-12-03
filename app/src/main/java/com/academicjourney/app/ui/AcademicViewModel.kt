package com.academicjourney.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.academicjourney.app.data.*
import com.academicjourney.app.platform.JourneyReminders
import com.academicjourney.app.platform.JourneyWidget
import com.academicjourney.app.platform.ScheduledBackup
import com.academicjourney.app.domain.*
import com.academicjourney.app.data.GradeSpreadsheet.readBytesLimited
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

class AcademicViewModel(app: Application) : AndroidViewModel(app) {
    private val appContext = app.applicationContext
    private val database = AcademicDatabase.get(app)
    private val dao = database.academicDao()
    private val prefs = app.getSharedPreferences("journey_preferences", 0)
    val universities = dao.observeUniversities().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allPrograms = dao.observePrograms().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allCourses = dao.observeCourses().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val highSchoolGrades = dao.observeHighSchoolGrades().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allEvents = dao.observeEvents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val programs = allPrograms.map { it.filter { p -> !p.isArchived } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val courses = combine(allCourses, programs) { cs, ps -> cs.filter { c -> ps.any { it.id == c.programId } } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val events = combine(allEvents, courses) { es, cs -> es.filter { e -> cs.any { it.id == e.courseId } } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val plans = dao.observeCoursePlans().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val studyLogs = dao.observeStudyLogs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val studySettings = dao.observeStudySettings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val programStudies = dao.observeProgramStudies().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pendingCelebration = MutableStateFlow<AcademicCelebration?>(null)
    val batchPreview = MutableStateFlow<GradeBatchStore.Preview?>(null)
    val batchBusy = MutableStateFlow(false)
    val lastBatch = MutableStateFlow(prefs.getString("last_batch", "").orEmpty().split(",").filter { it.isNotBlank() })
    private var originalPlanning = PlanningBackup.Data()
    val history = dao.observeHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val archives = dao.observeArchives().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pinnedProgram = MutableStateFlow(prefs.getLong("pinned_program", 0))
    val lastCourse = MutableStateFlow(prefs.getLong("last_course", 0))
    val lastBackup = MutableStateFlow(prefs.getLong("last_backup", 0))
    val message = MutableStateFlow<String?>(null)
    val restorePreview = MutableStateFlow<AcademicBackupManager.RestorePlan?>(null)
    private var restoreOriginalEvents = emptyList<AcademicEventEntity>()
    var restoreBusy = MutableStateFlow(false)
        private set

    fun ensureSeeded() = viewModelScope.launch {
        runCatching {
            database.withTransaction { SeedData.seed(dao); FinancialTechnologyCurriculum.seed(dao); HighSchoolSeedData.seed(dao) }
            ScheduledBackup.schedule(appContext)
            JourneyReminders.reschedule(appContext, dao.getEvents())
            refreshWidget()
        }.onFailure { message.value = "تعذر تحميل البيانات: ${it.message}" }
    }

    private suspend fun refreshWidget() = withContext(Dispatchers.IO) { JourneyWidget.refresh(appContext) }
    private fun mutation(success: String? = null, work: suspend () -> Unit) = viewModelScope.launch {
        runCatching { work() }.onSuccess {
            if (success != null) message.value = success
            runCatching { refreshWidget() }
        }.onFailure { message.value = it.message ?: "تعذر حفظ التغيير." }
    }

    fun pinProgram(id: Long) {
        prefs.edit().putLong("pinned_program", id).apply()
        pinnedProgram.value = id
        mutation { refreshWidget() }
    }
    fun rememberCourse(id: Long) {
        prefs.edit().putLong("last_course", id).apply()
        lastCourse.value = id
    }
    fun setCurrent(id: Long, selected: Boolean) = mutation {
        dao.setCurrentSemester(id, selected)
    }

    private suspend fun record(before: CourseEntity, after: CourseEntity, title: String = after.name) {
        val a = GradeSnapshot.encode(before)
        val b = GradeSnapshot.encode(after)
        if (!GradeSnapshot.same(a, b)) dao.insertHistory(listOf(
            GradeChangeEntity(UUID.randomUUID().toString(), "COURSE", after.id, title, a, b, System.currentTimeMillis())
        ))
    }
    private suspend fun recordSchool(before: HighSchoolGradeEntity, after: HighSchoolGradeEntity) {
        if (before.grade != after.grade) dao.insertHistory(listOf(
            GradeChangeEntity(UUID.randomUUID().toString(), "SCHOOL", after.id, after.subject,
                GradeSnapshot.highSchool(before.grade), GradeSnapshot.highSchool(after.grade), System.currentTimeMillis())
        ))
    }

    fun saveCourse(course: CourseEntity, onSaved: (CourseEntity, CourseEntity) -> Unit = { _, _ -> }) = mutation("تم حفظ الدرجات.") {
        val pair = database.withTransaction {
            val before = dao.getCourse(course.id) ?: error("المقرر غير موجود.")
            // Grade-entry drafts must not overwrite a note saved independently while they were open.
            val after = GradeSnapshot.apply(before, GradeSnapshot.encode(course)).copy(notes = before.notes)
            val program = dao.getPrograms().first { it.id == before.programId }
            JourneyBackup.validateCourse(after, program)
            record(before, after)
            dao.updateCourse(after)
            before to after
        }
        rememberCourse(course.id)
        onSaved(pair.first, pair.second)
    }

    fun saveNotes(id: Long, notes: String) = mutation("تم حفظ الملاحظة.") {
        require(notes.length <= 50_000) { "الملاحظة أطول من الحد المسموح." }
        database.withTransaction {
            val before = dao.getCourse(id) ?: error("المقرر غير موجود.")
            val after = before.copy(notes = notes)
            record(before, after)
            dao.updateCourse(after)
        }
    }

    fun saveHighSchoolGrade(item: HighSchoolGradeEntity) = mutation {
        database.withTransaction {
            val before = dao.getHighSchoolGrade(item.id) ?: error("المادة غير موجودة.")
            require(item.grade == null || item.grade in 0..before.maxGrade)
            val after = before.copy(grade = item.grade)
            recordSchool(before, after)
            dao.updateHighSchoolGrade(after)
        }
    }

    fun undo(id: String) = mutation("تم التراجع عن التعديل. سُجّلت العملية في السجل.") {
        database.withTransaction {
            val change = dao.getChange(id) ?: error("التعديل غير موجود.")
            require(!change.undone) { "سبق التراجع عن هذا التعديل." }
            if (change.targetKind == "COURSE") {
                val current = dao.getCourse(change.targetId) ?: error("المقرر غير موجود.")
                require(GradeSnapshot.same(GradeSnapshot.encode(current), change.afterJson)) {
                    "تغيّرت بيانات المقرر بعد هذا التعديل. تراجع عن التعديل الأحدث أولًا."
                }
                val restored = GradeSnapshot.apply(current, change.beforeJson)
                JourneyBackup.validateCourse(restored, dao.getPrograms().first { it.id == current.programId })
                record(current, restored, "تراجع • ${current.name}")
                dao.updateCourse(restored)
            } else {
                val current = dao.getHighSchoolGrade(change.targetId) ?: error("المادة غير موجودة.")
                require(GradeSnapshot.same(GradeSnapshot.highSchool(current.grade), change.afterJson)) {
                    "تغيّرت الدرجة بعد هذا التعديل. تراجع عن التعديل الأحدث أولًا."
                }
                val json = JSONObject(change.beforeJson)
                val grade = if (json.isNull("grade")) null else json.getInt("grade")
                require(grade == null || grade in 0..current.maxGrade)
                val restored = current.copy(grade = grade)
                recordSchool(current, restored)
                dao.updateHighSchoolGrade(restored)
            }
            dao.markUndone(id)
        }
    }

    fun saveEvent(event: AcademicEventEntity) = mutation("تم حفظ الموعد.") {
        require(event.title.isNotBlank() && event.title.length <= 2000 && event.place.length <= 2000)
        require(event.kind in listOf("EXAM", "ASSIGNMENT"))
        require(event.durationMinutes in 1..720)
        require(event.startsAt > System.currentTimeMillis()) { "اختر موعدًا في المستقبل." }
        require(event.reminderMinutes == null || event.reminderMinutes in listOf(0, 15, 30, 60, 1440, 2880, 10080))
        require(dao.getCourse(event.courseId) != null)
        dao.saveEvent(event.copy(notifiedAt = null))
        JourneyReminders.schedule(appContext, event.copy(notifiedAt = null))
    }
    fun deleteEvent(id: String) = mutation("تم حذف الموعد.") {
        dao.deleteEvent(id)
        JourneyReminders.cancel(appContext, id)
    }

    fun archive(programId: Long, year: Int, semester: Int, label: String) = mutation("حُفظت لقطة الفصل في الأرشيف.") {
        database.withTransaction {
            val p = dao.getPrograms().first { it.id == programId }
            val selected = dao.getCourses().filter { it.programId == programId && it.academicYear == year && it.semester == semester }
            dao.insertArchives(listOf(SemesterSnapshots.create(p, selected, year, semester, label)))
        }
    }

    fun exportBackup(uri: Uri, onResult: (String) -> Unit) = viewModelScope.launch {
        val result = runCatching {
            withContext(Dispatchers.IO) {
                database.withTransaction {
                    AcademicBackupManager.write(appContext, uri, dao.getUniversities(), dao.getPrograms(),
                        dao.getCourses(), dao.getHighSchoolGrades(), dao.getEvents(), dao.getHistory(), dao.getArchives(), PlanningBackup.read(dao))
                }
            }
            val now = System.currentTimeMillis()
            prefs.edit().putLong("last_backup", now).apply()
            lastBackup.value = now
        }
        onResult(result.fold({ "تم حفظ النسخة الاحتياطية: الدرجات والملاحظات وفصلي الحالي والمواعيد والسجل والأرشيف." },
            { "تعذر تصدير النسخة الاحتياطية: ${it.message}" }))
    }

    fun importBackup(uri: Uri, onResult: (String) -> Unit) = viewModelScope.launch {
        if (restoreBusy.value) return@launch
        restoreBusy.value = true
        restorePreview.value = null
        val result = runCatching {
            withContext(Dispatchers.IO) {
                database.withTransaction {
                    val plan = AcademicBackupManager.readAndPlan(appContext, uri, dao.getUniversities(),
                        dao.getPrograms(), dao.getCourses(), dao.getHighSchoolGrades())
                    restoreOriginalEvents = dao.getEvents()
                    originalPlanning = PlanningBackup.read(dao)
                    val eventDifferences = plan.events.mapNotNull { e ->
                        val old = restoreOriginalEvents.firstOrNull { it.id == e.id }
                        if (old == e) null else buildString {
                            append("${e.title} • ")
                            if (old == null) append("إضافة موعد: ${journeyDate(e.startsAt)}")
                            else append("قبل: ${old.title} • ${journeyDate(old.startsAt)} • ${old.place} • تنبيه ${old.reminderMinutes ?: "دون"}\nبعد: ${e.title} • ${journeyDate(e.startsAt)} • ${e.place} • تنبيه ${e.reminderMinutes ?: "دون"}")
                        }
                    }
                    val historyIds = dao.getHistory().map { it.id }.toSet()
                    val archiveIds = dao.getArchives().map { it.id }.toSet()
                    plan.copy(differences = plan.differences + eventDifferences,
                        history = plan.history.filter { it.id !in historyIds },
                        archives = plan.archives.filter { it.id !in archiveIds })
                }
            }
        }
        result.onSuccess { restorePreview.value = it }
        onResult(result.fold({ "راجِع الفروق ثم اختر تطبيق الاستعادة." }, { "تعذر قراءة النسخة: ${it.message}" }))
        restoreBusy.value = false
    }

    fun cancelRestore() { if (!restoreBusy.value) restorePreview.value = null }
    fun confirmRestore() = viewModelScope.launch {
        val plan = restorePreview.value ?: return@launch
        if (restoreBusy.value) return@launch
        restoreBusy.value = true
        val result = runCatching {
            database.withTransaction {
                require(dao.getCourses() == plan.originalCourses && dao.getHighSchoolGrades() == plan.originalHighSchool &&
                    dao.getEvents() == restoreOriginalEvents && PlanningBackup.read(dao) == originalPlanning) { "تغيّرت البيانات منذ المعاينة. أعد فتح النسخة لمراجعة الفروق الجديدة." }
                plan.courses.forEach { c -> record(plan.originalCourses.first { it.id == c.id }, c, "استعادة • ${c.name}") }
                plan.highSchoolGrades.forEach { h -> recordSchool(plan.originalHighSchool.first { it.id == h.id }, h) }
                dao.updateCourses(plan.courses)
                dao.updateHighSchoolGrades(plan.highSchoolGrades)
                plan.events.forEach { dao.saveEvent(it) }
                dao.insertHistory(plan.history)
                dao.insertArchives(plan.archives)
                PlanningBackup.apply(dao, plan.planning)
            }
            runCatching { JourneyReminders.reschedule(appContext, dao.getEvents()) }
            runCatching { refreshWidget() }
        }
        message.value = result.fold({ "تمت الاستعادة. العلامات والسجل والأرشيف محفوظة." }, { "لم تكتمل الاستعادة: ${it.message}" })
        restorePreview.value = null
        restoreBusy.value = false
    }

    fun saveStudyPreferences(daily: Int) = mutation("حُفظ وقت الدراسة.") { require(daily in 15..720); dao.saveStudySettings(StudySettingsEntity(dailyMinutes = daily)) }
    fun saveCoursePlan(id: Long, difficulty: Int, target: Int) = mutation("حُفظت خطة المادة.") { require(difficulty in 1..5 && target in 15..30000); dao.savePlans(listOf(CoursePlanEntity(id, difficulty, target))) }
    fun logStudy(id: Long, minutes: Int) = mutation("سُجّل إنجاز الجلسة.") { require(minutes in 1..720); dao.insertStudyLogs(listOf(StudyLogEntity(UUID.randomUUID().toString(), id, JourneyPlanning.day(System.currentTimeMillis()), minutes))) }
    fun undoStudy(id: String) = mutation("أُلغي تسجيل الجلسة.") { dao.deleteStudyLog(id) }
    fun confirmMbaDuration(id: Long, confirmed: Boolean) = mutation("حُفظ شرط المدة.") { database.withTransaction {
        val p = dao.getPrograms().first { it.id == id }; require(MastersAverage.isMba(p))
        val old = dao.getProgramStudies().firstOrNull { it.programId == id }?.durationConfirmed ?: false
        dao.saveProgramStudies(listOf(ProgramStudyEntity(id, confirmed)))
        val cs = dao.getCourses().filter { it.programId == id }
        if (!old && confirmed && cs.isNotEmpty() && cs.all { GradeCalculator.calculate(it,p).isPassed == true }) pendingCelebration.value = AcademicCelebration.Graduation(p.name)
    } }
    fun previewGrades(drafts: List<CourseEntity>) = mutation {
        val before = mutableListOf<CourseEntity>(); val after = mutableListOf<CourseEntity>()
        database.withTransaction { val ps = dao.getPrograms().associateBy { it.id }; drafts.forEach { d ->
            val c = dao.getCourse(d.id) ?: error("المقرر غير موجود."); require(!c.passedWithoutGrade && !ps.getValue(c.programId).isArchived)
            val updated = GradeSnapshot.apply(c, GradeSnapshot.encode(d)).copy(notes=c.notes); JourneyBackup.validateCourse(updated, ps.getValue(c.programId))
            if (!GradeSnapshot.same(GradeSnapshot.encode(c), GradeSnapshot.encode(updated))) { before += c; after += updated }
        } }; require(after.isNotEmpty()) { "لا توجد تغييرات جديدة." }; batchPreview.value = GradeBatchStore.Preview(before, after)
    }
    fun importExcel(uri: Uri, id: Long) = viewModelScope.launch {
        if (batchBusy.value) return@launch; batchBusy.value = true
        try { batchPreview.value = withContext(Dispatchers.IO) {
            val rows = appContext.contentResolver.openInputStream(uri)?.use { GradeSpreadsheet.read(it) } ?: error("تعذر فتح الملف.")
            database.withTransaction { GradeSpreadsheet.preview(rows, dao.getCourses(), dao.getPrograms().first { it.id == id }) }
        } } catch (e: Exception) { message.value = e.message } finally { batchBusy.value = false }
    }
    fun exportExcel(uri: Uri, id: Long) = mutation("حُفظ قالب Excel. الفراغ يُبقي الدرجة، و - يمسحها.") { withContext(Dispatchers.IO) {
        val bytes = GradeSpreadsheet.template(dao.getCourses().filter { it.programId == id })
        appContext.contentResolver.openOutputStream(uri,"w")?.use { it.write(bytes) } ?: error("تعذر حفظ القالب.")
    } }
    fun applyBatch() = viewModelScope.launch {
        val preview = batchPreview.value ?: return@launch; if (batchBusy.value) return@launch; batchBusy.value = true
        try {
            val before = dao.getCourses(); val ids = GradeBatchStore.apply(database, preview); val after = dao.getCourses()
            lastBatch.value = ids; prefs.edit().putString("last_batch",ids.joinToString(",")).apply(); batchPreview.value=null
            val ps = dao.getPrograms(); val us = dao.getUniversities(); val states = dao.getProgramStudies()
            val celebrations = preview.after.map { it.programId }.distinct().mapNotNull { id -> val p = ps.first { it.id == id }
                AcademicCelebrationDetector.detectTransition(us.first { it.id == p.universityId }.name, p, before.filter { it.programId == id }, after.filter { it.programId == id }, states.firstOrNull { it.programId == id }?.durationConfirmed ?: false) }
            pendingCelebration.value = celebrations.firstOrNull { it is AcademicCelebration.Graduation } ?: celebrations.firstOrNull { it is AcademicCelebration.YearPromotion } ?: celebrations.firstOrNull()
            refreshWidget(); message.value="حُفظت ${ids.size} مادة. يمكن التراجع عن المجموعة."
        } catch (e: Exception) { message.value=e.message } finally { batchBusy.value=false }
    }
    fun undoBatch() = mutation("تم التراجع عن المجموعة كاملة.") { GradeBatchStore.undo(database,lastBatch.value); lastBatch.value=emptyList(); prefs.edit().remove("last_batch").apply() }
    fun configureBackup(tree: Uri, days: Int, password: CharArray) = mutation { withContext(Dispatchers.IO) { ScheduledBackup.configure(appContext,tree,days,password); ScheduledBackup.run(appContext) }; message.value="حُفظت أول نسخة مشفرة وفُعّل النسخ الدوري." }
    fun backupNow() = mutation("حُفظت النسخة المشفرة وتحققنا من اكتمالها.") { withContext(Dispatchers.IO) { ScheduledBackup.run(appContext) } }
    fun disableScheduledBackup() { ScheduledBackup.disable(appContext); message.value="أُوقف النسخ الدوري. النسخ السابقة باقية." }
    fun importEncrypted(uri: Uri, password: CharArray) = viewModelScope.launch {
        if (restoreBusy.value) { password.fill('\u0000'); return@launch }; restoreBusy.value=true
        try { restorePreview.value=withContext(Dispatchers.IO) {
            val encoded=appContext.contentResolver.openInputStream(uri)?.use { String(it.readBytesLimited(44000000),Charsets.UTF_8) } ?: error("تعذر فتح الملف.")
            val json=JSONObject(EncryptedBackup.decrypt(encoded,password))
            database.withTransaction { restoreOriginalEvents=dao.getEvents(); originalPlanning=PlanningBackup.read(dao)
                AcademicBackupManager.plan(json,dao.getUniversities(),dao.getPrograms(),dao.getCourses(),dao.getHighSchoolGrades()).let { it.copy(sourceDescription="نسخة مشفرة",differences=it.differences+"استعادة المواعيد وخطة الدراسة والسجل والأرشيف الموجودة في النسخة.") }
            }
        } } catch (e:Exception) { message.value=e.message } finally { password.fill('\u0000'); restoreBusy.value=false }
    }
}
