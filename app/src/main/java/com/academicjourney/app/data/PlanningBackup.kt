package com.academicjourney.app.data
import org.json.*
import java.util.UUID
object PlanningBackup {
 data class Data(val courses:List<CoursePlanEntity> = emptyList(),val logs:List<StudyLogEntity> = emptyList(),val settings:StudySettingsEntity? = null,val programs:List<ProgramStudyEntity> = emptyList())
 suspend fun read(d:AcademicDao)=Data(d.getPlans(),d.getStudyLogs(),d.getStudySettings(),d.getProgramStudies())
 fun encode(d:Data)=JSONObject().apply{
  put("courses",JSONArray().apply{d.courses.forEach{put(JSONObject().put("courseId",it.courseId).put("difficulty",it.difficulty).put("targetMinutes",it.targetMinutes))}})
  put("logs",JSONArray().apply{d.logs.forEach{put(JSONObject().put("id",it.id).put("courseId",it.courseId).put("day",it.day).put("minutes",it.minutes))}})
  put("dailyMinutes",d.settings?.dailyMinutes?:JSONObject.NULL)
  put("programs",JSONArray().apply{d.programs.forEach{put(JSONObject().put("programId",it.programId).put("durationConfirmed",it.durationConfirmed))}})
 }
 fun decode(o:JSONObject?,courseIds:Map<Long,Long>,programIds:Map<Long,Long>):Data?{
  if(o==null)return null
  fun rows(k:String):List<JSONObject>{val a=o.optJSONArray(k)?:JSONArray();require(a.length()<=100000);return(0 until a.length()).map{a.getJSONObject(it)}}
  val courses=rows("courses").mapNotNull{v->val id=courseIds[v.getLong("courseId")]?:return@mapNotNull null;CoursePlanEntity(id,v.getInt("difficulty").also{require(it in 1..5)},v.getInt("targetMinutes").also{require(it in 15..30000)})}
  val logs=rows("logs").mapNotNull{v->val id=courseIds[v.getLong("courseId")]?:return@mapNotNull null;StudyLogEntity(v.getString("id").also{UUID.fromString(it)},id,v.getLong("day").also{require(it in 1..32503680000000L)},v.getInt("minutes").also{require(it in 1..720)})}
  val programs=rows("programs").mapNotNull{v->programIds[v.getLong("programId")]?.let{ProgramStudyEntity(it,v.getBoolean("durationConfirmed"))}}
  require(courses.distinctBy{it.courseId}.size==courses.size&&logs.distinctBy{it.id}.size==logs.size&&programs.distinctBy{it.programId}.size==programs.size){"سجلات مكررة في الخطة."}
  return Data(courses,logs,if(o.isNull("dailyMinutes"))null else StudySettingsEntity(dailyMinutes=o.getInt("dailyMinutes").also{require(it in 15..720)}),programs)
 }
 suspend fun apply(d:AcademicDao,v:Data?){if(v==null)return;d.savePlans(v.courses);d.insertStudyLogs(v.logs);v.settings?.let{d.saveStudySettings(it)};d.saveProgramStudies(v.programs)}
}
