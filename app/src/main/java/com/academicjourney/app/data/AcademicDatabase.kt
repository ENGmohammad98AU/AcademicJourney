package com.academicjourney.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UniversityEntity::class,
        ProgramEntity::class,
        CourseEntity::class,
        HighSchoolGradeEntity::class,
        GradeChangeEntity::class,
        AcademicEventEntity::class,
        SemesterArchiveEntity::class,CoursePlanEntity::class,StudyLogEntity::class,StudySettingsEntity::class,ProgramStudyEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AcademicDatabase : RoomDatabase() {
    abstract fun academicDao(): AcademicDao

    companion object {
        @Volatile
        private var INSTANCE: AcademicDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `HighSchoolGradeEntity` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `branch` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `maxGrade` INTEGER NOT NULL,
                        `includedInPercentage` INTEGER NOT NULL,
                        `displayOrder` INTEGER NOT NULL,
                        `grade` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_HighSchoolGradeEntity_branch_subject` " +
                        "ON `HighSchoolGradeEntity` (`branch`, `subject`)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `CourseEntity` ADD COLUMN `studentWorkGrade` REAL")
                db.execSQL("ALTER TABLE `CourseEntity` ADD COLUMN `practicalExamGrade` REAL")

                // Existing Al-Andalus grades remain numerically identical after splitting
                // the old practical field into student work + practical exam.
                db.execSQL(
                    """
                    UPDATE `CourseEntity`
                    SET `studentWorkGrade` = `practicalGrade`, `practicalExamGrade` = 0
                    WHERE `practicalGrade` IS NOT NULL
                      AND `programId` IN (
                          SELECT p.`id` FROM `ProgramEntity` p
                          INNER JOIN `UniversityEntity` u ON u.`id` = p.`universityId`
                          WHERE u.`name` LIKE '%الأندلس%'
                      )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE `ProgramEntity`
                    SET `gradingScheme` = 'ANDALUS_SPLIT_PRACTICAL_THEORY'
                    WHERE `universityId` IN (
                        SELECT `id` FROM `UniversityEntity` WHERE `name` LIKE '%الأندلس%'
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE `CourseEntity`
                    SET `name` = 'اللغة الانكليزية التكميلية (2)'
                    WHERE `name` = 'اللغة الانكليزية التكميلية (1)'
                      AND `academicYear` = 4
                      AND `semester` = 2
                      AND `programId` IN (
                          SELECT p.`id` FROM `ProgramEntity` p
                          INNER JOIN `UniversityEntity` u ON u.`id` = p.`universityId`
                          WHERE u.`name` LIKE '%الأندلس%'
                      )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Keep repeated courses as entered, but make the complementary-English
                // number consistent with its academic year for Al-Andalus University.
                db.execSQL(
                    """
                    UPDATE `CourseEntity`
                    SET `name` = 'اللغة الانكليزية التكميلية (1)'
                    WHERE `academicYear` = 4
                      AND `name` IN (
                          'اللغة الانكليزية التكميلية (1)',
                          'اللغة الانكليزية التكميلية (2)'
                      )
                      AND `programId` IN (
                          SELECT p.`id` FROM `ProgramEntity` p
                          INNER JOIN `UniversityEntity` u ON u.`id` = p.`universityId`
                          WHERE u.`name` LIKE '%الأندلس%'
                      )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE `CourseEntity`
                    SET `name` = 'اللغة الانكليزية التكميلية (2)'
                    WHERE `academicYear` = 5
                      AND `name` IN (
                          'اللغة الانكليزية التكميلية (1)',
                          'اللغة الانكليزية التكميلية (2)'
                      )
                      AND `programId` IN (
                          SELECT p.`id` FROM `ProgramEntity` p
                          INNER JOIN `UniversityEntity` u ON u.`id` = p.`universityId`
                          WHERE u.`name` LIKE '%الأندلس%'
                      )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `CourseEntity` ADD COLUMN `creditHours` INTEGER")
                db.execSQL(
                    "ALTER TABLE `CourseEntity` ADD COLUMN `passedWithoutGrade` INTEGER NOT NULL DEFAULT 0"
                )

                // Normalize two legacy identifiers before applying the supplied curriculum.
                listOf(
                    "Eng1" to "L1",
                    "Eng2" to "L2",
                    "Eng3" to "L3",
                    "Eng4" to "L4",
                    "Eng5" to "L5",
                    "BHR6011" to "BHR611"
                ).forEach { (oldCode, newCode) ->
                    db.execSQL(
                        """
                        UPDATE `CourseEntity`
                        SET `code` = ?
                        WHERE `code` = ?
                          AND `programId` IN (
                              SELECT `id` FROM `ProgramEntity`
                              WHERE `name` LIKE '%إدارة الموارد البشرية%'
                          )
                        """.trimIndent(),
                        arrayOf(newCode, oldCode)
                    )
                }

                HumanResourcesCurriculum.creditHoursByCode.forEach { (code, hours) ->
                    db.execSQL(
                        """
                        UPDATE `CourseEntity`
                        SET `creditHours` = ?
                        WHERE `code` = ?
                          AND `programId` IN (
                              SELECT `id` FROM `ProgramEntity`
                              WHERE `name` LIKE '%إدارة الموارد البشرية%'
                          )
                        """.trimIndent(),
                        arrayOf(hours, code)
                    )
                }

                db.execSQL(
                    """
                    UPDATE `CourseEntity`
                    SET `name` = 'مشروع التخرج'
                    WHERE `code` = 'PHR601'
                      AND `programId` IN (
                          SELECT `id` FROM `ProgramEntity`
                          WHERE `name` LIKE '%إدارة الموارد البشرية%'
                      )
                    """.trimIndent()
                )

                HumanResourcesCurriculum.passedWithoutGradeByCode.forEach { (code, note) ->
                    db.execSQL(
                        """
                        UPDATE `CourseEntity`
                        SET `passedWithoutGrade` = 1,
                            `notes` = CASE
                                WHEN TRIM(`notes`) = '' THEN ?
                                ELSE `notes` || CHAR(10) || ?
                            END
                        WHERE `code` = ?
                          AND `programId` IN (
                              SELECT `id` FROM `ProgramEntity`
                              WHERE `name` LIKE '%إدارة الموارد البشرية%'
                          )
                        """.trimIndent(),
                        arrayOf(note, note, code)
                    )
                }
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Course numbers are curriculum-owned. Updating the existing rows in place keeps
                // their primary keys, grades and notes intact while replacing any missing or
                // manually entered number with the official 2025–2026 value.
                DiplomacyCurriculum.courseNumberByName.forEach { (courseName, courseNumber) ->
                    db.execSQL(
                        """
                        UPDATE `CourseEntity`
                        SET `code` = ?
                        WHERE `name` = ?
                          AND `programId` IN (
                              SELECT `id` FROM `ProgramEntity`
                              WHERE `name` LIKE '%الدراسات الدولية%'
                                AND `name` LIKE '%الدبلوماسية%'
                          )
                        """.trimIndent(),
                        arrayOf(courseNumber, courseName)
                    )
                }
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // A dedicated nullable column keeps direct one-field grades separate from all
                // legacy practical/theory and assignment/exam data.
                db.execSQL("ALTER TABLE `CourseEntity` ADD COLUMN `directGrade` REAL")

                db.execSQL(
                    """
                    INSERT INTO `ProgramEntity` (
                        `universityId`, `name`, `degreeType`, `gradingScheme`,
                        `assignmentWeight`, `examWeight`, `passingGrade`
                    )
                    SELECT u.`id`, ?, ?, ?, 0.0, 0.0, ?
                    FROM `UniversityEntity` u
                    WHERE u.`name` = ?
                      AND NOT EXISTS (
                          SELECT 1 FROM `ProgramEntity` p
                          WHERE p.`universityId` = u.`id` AND p.`name` = ?
                      )
                    """.trimIndent(),
                    arrayOf(
                        LatakiaTranslationCurriculum.PROGRAM_NAME,
                        LatakiaTranslationCurriculum.DEGREE_TYPE,
                        LatakiaTranslationCurriculum.GRADING_SCHEME,
                        LatakiaTranslationCurriculum.PASSING_GRADE,
                        LatakiaTranslationCurriculum.UNIVERSITY_NAME,
                        LatakiaTranslationCurriculum.PROGRAM_NAME
                    )
                )

                // Codes are the stable curriculum identity. NOT EXISTS makes the migration safe
                // even if a pre-release build already inserted one or more of these rows.
                LatakiaTranslationCurriculum.courses.forEach { course ->
                    db.execSQL(
                        """
                        INSERT INTO `CourseEntity` (
                            `programId`, `name`, `code`, `language`, `academicYear`, `semester`,
                            `practicalGrade`, `theoryGrade`, `assignmentGrade`, `examGrade`, `notes`,
                            `studentWorkGrade`, `practicalExamGrade`, `creditHours`,
                            `passedWithoutGrade`, `directGrade`
                        )
                        SELECT p.`id`, ?, ?, 'الإنكليزية', ?, ?,
                               NULL, NULL, NULL, NULL, '', NULL, NULL, NULL, 0, NULL
                        FROM `ProgramEntity` p
                        INNER JOIN `UniversityEntity` u ON u.`id` = p.`universityId`
                        WHERE u.`name` = ? AND p.`name` = ?
                          AND NOT EXISTS (
                              SELECT 1 FROM `CourseEntity` c
                              WHERE c.`programId` = p.`id` AND c.`code` = ?
                          )
                        ORDER BY p.`id`
                        LIMIT 1
                        """.trimIndent(),
                        arrayOf(
                            course.name,
                            course.code,
                            course.academicYear,
                            course.semester,
                            LatakiaTranslationCurriculum.UNIVERSITY_NAME,
                            LatakiaTranslationCurriculum.PROGRAM_NAME,
                            course.code
                        )
                    )
                }
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE CourseEntity ADD COLUMN isCurrentSemester INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS GradeChangeEntity (id TEXT NOT NULL PRIMARY KEY, targetKind TEXT NOT NULL, targetId INTEGER NOT NULL, title TEXT NOT NULL, beforeJson TEXT NOT NULL, afterJson TEXT NOT NULL, createdAt INTEGER NOT NULL, undone INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_GradeChangeEntity_targetId ON GradeChangeEntity (targetId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS AcademicEventEntity (id TEXT NOT NULL PRIMARY KEY, courseId INTEGER NOT NULL, kind TEXT NOT NULL, title TEXT NOT NULL, place TEXT NOT NULL, startsAt INTEGER NOT NULL, reminderMinutes INTEGER, notifiedAt INTEGER, FOREIGN KEY(courseId) REFERENCES CourseEntity(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_AcademicEventEntity_courseId ON AcademicEventEntity (courseId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS SemesterArchiveEntity (id TEXT NOT NULL PRIMARY KEY, programId INTEGER NOT NULL, academicYear INTEGER NOT NULL, semester INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, snapshotJson TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_SemesterArchiveEntity_programId ON SemesterArchiveEntity (programId)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val programmes = "SELECT id FROM ProgramEntity WHERE name LIKE '%الدراسات الدولية%' AND name LIKE '%الدبلوماسية%' AND gradingScheme = 'PRACTICAL_THEORY'"
                // Keep the original components, IDs, notes, dates and archive snapshots intact.
                // Raw sums retain the existing ceiling rule, including fractions such as 76.1.
                db.execSQL("""
                    UPDATE CourseEntity SET directGrade = practicalGrade + theoryGrade
                    WHERE programId IN ($programmes) AND directGrade IS NULL
                      AND practicalGrade BETWEEN 0 AND 100 AND theoryGrade BETWEEN 0 AND 100
                      AND practicalGrade + theoryGrade <= 100
                """.trimIndent())
                val history = mutableListOf<Array<Any>>()
                db.query("SELECT id, beforeJson, afterJson FROM GradeChangeEntity WHERE targetKind = 'COURSE' AND targetId IN (SELECT id FROM CourseEntity WHERE programId IN ($programmes))").use { cursor ->
                    while (cursor.moveToNext()) {
                        val before = cursor.getString(1)
                        val after = cursor.getString(2)
                        history.add(arrayOf(
                            runCatching { DiplomacyCurriculum.upgradeLegacySnapshot(before) }.getOrDefault(before),
                            runCatching { DiplomacyCurriculum.upgradeLegacySnapshot(after) }.getOrDefault(after),
                            cursor.getString(0)
                        ))
                    }
                }
                history.forEach { db.execSQL("UPDATE GradeChangeEntity SET beforeJson = ?, afterJson = ? WHERE id = ?", it) }
                db.execSQL("UPDATE ProgramEntity SET gradingScheme = ?, assignmentWeight = 0, examWeight = 0, passingGrade = ? WHERE id IN ($programmes)",
                    arrayOf(DiplomacyCurriculum.GRADING_SCHEME, DiplomacyCurriculum.PASSING_GRADE))
            }
        }

        val MIGRATION_10_11=object:Migration(10,11){override fun migrate(db:SupportSQLiteDatabase){
            db.execSQL("ALTER TABLE ProgramEntity ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE AcademicEventEntity ADD COLUMN durationMinutes INTEGER NOT NULL DEFAULT 120")
            db.execSQL("CREATE TABLE IF NOT EXISTS CoursePlanEntity (courseId INTEGER NOT NULL PRIMARY KEY, difficulty INTEGER NOT NULL, targetMinutes INTEGER NOT NULL, FOREIGN KEY(courseId) REFERENCES CourseEntity(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE TABLE IF NOT EXISTS StudyLogEntity (id TEXT NOT NULL PRIMARY KEY, courseId INTEGER NOT NULL, day INTEGER NOT NULL, minutes INTEGER NOT NULL, FOREIGN KEY(courseId) REFERENCES CourseEntity(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_StudyLogEntity_courseId ON StudyLogEntity(courseId)")
            db.execSQL("CREATE TABLE IF NOT EXISTS StudySettingsEntity (id INTEGER NOT NULL PRIMARY KEY, dailyMinutes INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS ProgramStudyEntity (programId INTEGER NOT NULL PRIMARY KEY, durationConfirmed INTEGER NOT NULL, FOREIGN KEY(programId) REFERENCES ProgramEntity(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("UPDATE ProgramEntity SET isArchived=1 WHERE name LIKE '%الدراسات الدولية%' AND name LIKE '%الدبلوماسية%'")
            db.execSQL("UPDATE CourseEntity SET creditHours=CASE WHEN UPPER(TRIM(code))='PRJ.40' THEN 22 ELSE 7 END WHERE programId IN (SELECT id FROM ProgramEntity WHERE degreeType LIKE '%ماجستير%' AND name LIKE '%إدارة الأعمال%')")
        }}
        fun get(context: Context): AcademicDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AcademicDatabase::class.java,
                "academic_journey.db"
            )
                .addMigrations(
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,MIGRATION_10_11
                )
                .build()
                .also { INSTANCE = it }
        }
    }
}
