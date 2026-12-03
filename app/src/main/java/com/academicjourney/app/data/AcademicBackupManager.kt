package com.academicjourney.app.data

import android.content.Context
import android.net.Uri
import com.academicjourney.app.BuildConfig
import com.academicjourney.app.domain.GradeCalculator
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Portable, user-controlled backup of editable academic data.
 *
 * Curriculum-owned fields (IDs, course codes/numbers, credit hours and passed-without-grade flags) are intentionally
 * not restored. This lets a backup from an older release be applied safely over a newer
 * curriculum without undoing Room migrations or future corrections.
 */
object AcademicBackupManager {
    private const val FORMAT_ID = "com.academicjourney.app.backup"
    // Version 3 distinguishes intentional empty direct grades from legacy two-field grades.
    private const val SCHEMA_VERSION = 4
    private const val MAX_BACKUP_CHARACTERS = 20_000_000

    data class RestorePlan(
        val courses: List<CourseEntity>,
        val highSchoolGrades: List<HighSchoolGradeEntity>,
        val restoredCourseCount: Int,
        val restoredHighSchoolCount: Int,
        val skippedCount: Int,
        val createdAt: String,
        val differences: List<String>,
        val originalCourses: List<CourseEntity>,
        val originalHighSchool: List<HighSchoolGradeEntity>,
        val events: List<AcademicEventEntity>,
        val history: List<GradeChangeEntity>,
        val archives: List<SemesterArchiveEntity>,
        val sourceDescription: String = "نسخة احتياطية JSON",
        val planning:PlanningBackup.Data?=null
    )

    fun write(
        context: Context,
        uri: Uri,
        universities: List<UniversityEntity>,
        programs: List<ProgramEntity>,
        courses: List<CourseEntity>,
        highSchoolGrades: List<HighSchoolGradeEntity>,
        events: List<AcademicEventEntity> = emptyList(),
        history: List<GradeChangeEntity> = emptyList(),
        archives: List<SemesterArchiveEntity> = emptyList(),
        planning:PlanningBackup.Data?=null
    ) {
        val root = encode(universities, programs, courses, highSchoolGrades, events, history, archives,planning)
        context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
            stream.writer(Charsets.UTF_8).buffered().use { it.write(root.toString(2)) }
        } ?: error("تعذر فتح الملف المحدد للكتابة.")
    }

    fun encode(
        universities: List<UniversityEntity>,
        programs: List<ProgramEntity>,
        courses: List<CourseEntity>,
        highSchoolGrades: List<HighSchoolGradeEntity>,
        events: List<AcademicEventEntity> = emptyList(),
        history: List<GradeChangeEntity> = emptyList(),
        archives: List<SemesterArchiveEntity> = emptyList(),
        planning:PlanningBackup.Data?=null
    ): JSONObject {
        val universitiesById = universities.associateBy { it.id }
        val programsById = programs.associateBy { it.id }

        val courseItems = JSONArray()
        courses.forEach { course ->
            val program = programsById[course.programId]
                ?: error("تعذر العثور على برنامج المقرر ${course.name}.")
            val university = universitiesById[program.universityId]
                ?: error("تعذر العثور على جامعة المقرر ${course.name}.")

            courseItems.put(JSONObject().apply {
                put("sourceId", course.id)
                put("sourceProgramId", course.programId)
                put("isCurrentSemester", course.isCurrentSemester)
                put("university", university.name)
                put("program", program.name)
                put("courseName", course.name)
                put("academicYear", course.academicYear)
                put("semester", course.semester)
                put("code", course.code)
                put("language", course.language)
                putNullable("practicalGrade", course.practicalGrade)
                putNullable("theoryGrade", course.theoryGrade)
                putNullable("assignmentGrade", course.assignmentGrade)
                putNullable("examGrade", course.examGrade)
                putNullable("studentWorkGrade", course.studentWorkGrade)
                putNullable("practicalExamGrade", course.practicalExamGrade)
                putNullable("directGrade", course.directGrade)
                put("notes", course.notes)
                putNullable("creditHoursAtExport", course.creditHours)
                put("passedWithoutGradeAtExport", course.passedWithoutGrade)
            })
        }

        val highSchoolItems = JSONArray()
        highSchoolGrades.forEach { item ->
            highSchoolItems.put(JSONObject().apply {
                put("sourceId", item.id)
                put("branch", item.branch)
                put("subject", item.subject)
                putNullable("grade", item.grade)
                put("maxGradeAtExport", item.maxGrade)
            })
        }

        return JSONObject().apply {
            put("formatId", FORMAT_ID)
            put("schemaVersion", SCHEMA_VERSION)
            put("applicationId", BuildConfig.APPLICATION_ID)
            put("applicationName", "مسيرتي الأكاديمية")
            put("applicationVersion", BuildConfig.VERSION_NAME)
            put("createdAtUtc", utcTimestamp())
            put("courses", courseItems)
            put("highSchoolGrades", highSchoolItems)
            put("journey", JourneyBackup.encode(events, history, archives))
            planning?.let{put("planning",PlanningBackup.encode(it))}
        }

    }

    fun readAndPlan(
        context: Context,
        uri: Uri,
        universities: List<UniversityEntity>,
        programs: List<ProgramEntity>,
        currentCourses: List<CourseEntity>,
        currentHighSchoolGrades: List<HighSchoolGradeEntity>
    ): RestorePlan {
        val input = AcademicImportFile.read(context, uri)
        return plan(input.json, universities, programs, currentCourses, currentHighSchoolGrades)
            .copy(sourceDescription = input.sourceDescription)
    }

    fun plan(
        root: JSONObject,
        universities: List<UniversityEntity>,
        programs: List<ProgramEntity>,
        currentCourses: List<CourseEntity>,
        currentHighSchoolGrades: List<HighSchoolGradeEntity>
    ): RestorePlan {
        require(root.toString().length <= MAX_BACKUP_CHARACTERS) { "بيانات الاستعادة أكبر من الحد المسموح." }
        require(root.optString("formatId") == FORMAT_ID) {
            "هوية ملف النسخة الاحتياطية لا تطابق تطبيق مسيرتي الأكاديمية."
        }
        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion in 1..SCHEMA_VERSION) {
            "إصدار ملف النسخة الاحتياطية غير مدعوم ($schemaVersion)."
        }

        val universitiesById = universities.associateBy { it.id }
        val programsById = programs.associateBy { it.id }
        val courseContexts = currentCourses.mapNotNull { course ->
            val program = programsById[course.programId] ?: return@mapNotNull null
            val university = universitiesById[program.universityId] ?: return@mapNotNull null
            CourseContext(course, university.name, program.name)
        }
        val restoredCourses = linkedMapOf<Long, CourseEntity>()
        val courseIds = mutableMapOf<Long, Long>()
        val programIds = mutableMapOf<Long, Long>()
        val schoolIds = mutableMapOf<Long, Long>()
        var skipped = 0

        val courseItems = root.optJSONArray("courses") ?: JSONArray()
        for (index in 0 until courseItems.length()) {
            val item = courseItems.optJSONObject(index)
            if (item == null) {
                skipped++
                continue
            }
            val university = item.optString("university")
            val program = item.optString("program")
            val courseName = item.optString("courseName")
            val year = item.optInt("academicYear", -1)
            val semester = item.optInt("semester", -1)
            val exportedCode = item.optString("code")

            val exact = courseContexts.firstOrNull {
                it.university == university && it.program == program &&
                    it.course.name == courseName && it.course.academicYear == year &&
                    it.course.semester == semester
            }
            val byStableCode = if (exact == null && exportedCode.isNotBlank()) {
                courseContexts.firstOrNull {
                    it.university == university && it.program == program &&
                        it.course.code == exportedCode
                }
            } else null
            val current = (exact ?: byStableCode)?.course
            if (current == null) {
                skipped++
                continue
            }
            if (item.has("sourceId")) courseIds[item.getLong("sourceId")] = current.id
            if (item.has("sourceProgramId")) programIds[item.getLong("sourceProgramId")] = current.programId

            item.optString("code", current.code).also {
                require(it.length <= 120) { "رقم/رمز مقرر أطول من الحد المسموح." }
            }
            val notes = item.optString("notes", current.notes).also {
                require(it.length <= 50_000) { "ملاحظة مقرر أطول من الحد المسموح." }
            }
            require(current.id !in restoredCourses) { "المقرر ${current.name} مكرر في الملف. لم يتم تغيير أي بيانات." }
            restoredCourses[current.id] = current.copy(
                practicalGrade = item.nullableGrade("practicalGrade"),
                theoryGrade = item.nullableGrade("theoryGrade"),
                assignmentGrade = item.nullableGrade("assignmentGrade"),
                examGrade = item.nullableGrade("examGrade"),
                studentWorkGrade = item.nullableGrade("studentWorkGrade"),
                practicalExamGrade = item.nullableGrade("practicalExamGrade"),
                directGrade = item.nullableGrade("directGrade"),
                notes = notes,
                isCurrentSemester = if (item.has("isCurrentSemester")) item.getBoolean("isCurrentSemester") else current.isCurrentSemester
            )
            val currentProgram = programsById.getValue(current.programId)
            if (schemaVersion < 3 && DiplomacyCurriculum.isProgramme(currentProgram.name)) {
                val old = restoredCourses.getValue(current.id)
                require(GradeCalculator.validatePartialPracticalTheory(old.practicalGrade, old.theoryGrade) == null) {
                    "${current.name}: مجموع العملي والنظري في النسخة القديمة غير صالح."
                }
                restoredCourses[current.id] = DiplomacyCurriculum.upgradeLegacyCourse(old)
            }
            JourneyBackup.validateCourse(restoredCourses.getValue(current.id), currentProgram)
        }

        val highSchoolByIdentity = currentHighSchoolGrades.associateBy { it.branch to it.subject }
        val restoredHighSchool = linkedMapOf<Long, HighSchoolGradeEntity>()
        val highSchoolItems = root.optJSONArray("highSchoolGrades") ?: JSONArray()
        for (index in 0 until highSchoolItems.length()) {
            val item = highSchoolItems.optJSONObject(index)
            if (item == null) {
                skipped++
                continue
            }
            val current = highSchoolByIdentity[item.optString("branch") to item.optString("subject")]
            if (current == null) {
                skipped++
                continue
            }
            val grade = item.nullableInt("grade")
            require(grade == null || grade in 0..current.maxGrade) {
                "درجة ${current.subject} خارج المجال 0–${current.maxGrade}."
            }
            require(current.id !in restoredHighSchool) { "مادة الثانوية ${current.subject} مكررة في الملف." }
            restoredHighSchool[current.id] = current.copy(grade = grade)
            if (item.has("sourceId")) schoolIds[item.getLong("sourceId")] = current.id
        }

        require(restoredCourses.isNotEmpty() || restoredHighSchool.isNotEmpty()) {
            "لا يحتوي الملف درجات لمقررات مطابقة للبرامج الموجودة في التطبيق. لم يتم تغيير أي بيانات."
        }
        val extras = JourneyBackup.decode(root.optJSONObject("journey"), courseIds, programIds, schoolIds, currentCourses, currentHighSchoolGrades, programs, upgradeLegacyDiplomacy = schemaVersion < 3)
        val differences = restoredCourses.values.flatMap { updated ->
            val old = currentCourses.first { it.id == updated.id }
            GradeSnapshot.differences(GradeSnapshot.encode(old), GradeSnapshot.encode(updated)).map { "${old.name} • $it" } +
                if (old.isCurrentSemester != updated.isCurrentSemester) listOf("${old.name} • فصلي الحالي: ${if (updated.isCurrentSemester) "إضافة" else "إزالة"}") else emptyList()
        } + restoredHighSchool.values.flatMap { updated ->
            val old = currentHighSchoolGrades.first { it.id == updated.id }
            GradeSnapshot.differences(GradeSnapshot.highSchool(old.grade), GradeSnapshot.highSchool(updated.grade)).map { "${old.subject} • $it" }
        }
        return RestorePlan(
            courses = restoredCourses.values.toList(),
            highSchoolGrades = restoredHighSchool.values.toList(),
            restoredCourseCount = restoredCourses.size,
            restoredHighSchoolCount = restoredHighSchool.size,
            skippedCount = skipped + extras.skipped,
            createdAt = root.optString("createdAtUtc", "غير محدد"),
            differences = differences,
            originalCourses = currentCourses,
            originalHighSchool = currentHighSchoolGrades,
            events = extras.events,
            history = extras.history,
            archives = extras.archives,
            planning=PlanningBackup.decode(root.optJSONObject("planning"),courseIds,programIds)
        )
    }

    private data class CourseContext(
        val course: CourseEntity,
        val university: String,
        val program: String
    )

    private fun JSONObject.putNullable(key: String, value: Any?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun JSONObject.nullableGrade(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val value = getDouble(key)
        require(value.isFinite() && value in 0.0..100.0) { "قيمة غير صالحة في الحقل $key." }
        return value
    }

    private fun JSONObject.nullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return getInt(key)
    }

    private fun utcTimestamp(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())
}
