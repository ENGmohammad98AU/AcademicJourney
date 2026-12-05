package com.academicjourney.app.data
import androidx.room.withTransaction
import java.util.UUID
object GradeBatchStore {
 data class Preview(val before:List<CourseEntity>,val after:List<CourseEntity>)
 suspend fun apply(db:AcademicDatabase,p:Preview):List<String> = db.withTransaction {
  val d=db.academicDao();require(p.before.isNotEmpty()&&p.before.map{it.id}==p.after.map{it.id}&&p.before.distinctBy{it.id}.size==p.before.size)
  val ps=d.getPrograms().associateBy{it.id}
  val changes=p.before.zip(p.after).map{(before,after)->val c=d.getCourse(before.id)?:error("المقرر غير موجود.")
   require(GradeSnapshot.same(GradeSnapshot.encode(c),GradeSnapshot.encode(before))){"تغيّرت الدرجات أو الملاحظات منذ المعاينة. أعد فتحها."};val pr=ps.getValue(c.programId);require(!c.passedWithoutGrade&&!pr.isArchived)
   val updated=GradeSnapshot.apply(c,GradeSnapshot.encode(after));JourneyBackup.validateCourse(updated,pr)
   GradeChangeEntity(UUID.randomUUID().toString(),"COURSE",c.id,"إدخال جماعي • ${c.name}",GradeSnapshot.encode(c),GradeSnapshot.encode(updated),System.currentTimeMillis()) to updated
  };d.insertHistory(changes.map{it.first});d.updateCourses(changes.map{it.second});changes.map{it.first.id}
 }
 suspend fun undo(db:AcademicDatabase,ids:List<String>)=db.withTransaction{
  val d=db.academicDao();require(ids.isNotEmpty()&&ids.distinct().size==ids.size)
  val pairs=ids.map{id->val h=d.getChange(id)?:error("التعديل غير موجود.");require(!h.undone&&h.targetKind=="COURSE"){"سبق التراجع عن المجموعة."};val c=d.getCourse(h.targetId)?:error("المقرر غير موجود.");require(GradeSnapshot.same(GradeSnapshot.encode(c),h.afterJson)){"هناك تعديل أحدث. لم يتم التراجع عن أي مادة."};h to GradeSnapshot.apply(c,h.beforeJson)}
  require(pairs.distinctBy{it.first.targetId}.size==pairs.size)
  pairs.forEach{(h,c)->JourneyBackup.validateCourse(c,d.getPrograms().first{it.id==c.programId});d.insertHistory(listOf(GradeChangeEntity(UUID.randomUUID().toString(),"COURSE",c.id,"تراجع جماعي • ${c.name}",h.afterJson,h.beforeJson,System.currentTimeMillis())));d.updateCourse(c);d.markUndone(h.id)}
 }
}
