package com.academicjourney.app.platform
import android.content.Context
import android.net.Uri
import android.security.keystore.*
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import androidx.work.*
import com.academicjourney.app.data.*
import com.academicjourney.app.data.GradeSpreadsheet.readBytesLimited
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
object ScheduledBackup {
 private const val ALIAS="academicjourney.backup.key.v1";private val lock=Mutex()
 fun prefs(c:Context)=c.getSharedPreferences("encrypted_backup",Context.MODE_PRIVATE)
 private fun deviceKey():SecretKey{val s=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};if(s.containsAlias(ALIAS))return s.getKey(ALIAS,null) as SecretKey;return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())}.generateKey()}
 suspend fun configure(c:Context,tree:Uri,days:Int,password:CharArray){try{require(days==1||days==7);require(DocumentFile.fromTreeUri(c,tree)?.canWrite()==true){"اختر مجلدًا قابلًا للكتابة."};val salt=EncryptedBackup.salt();val key=EncryptedBackup.derive(password,salt);try{val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,deviceKey());val wrapped=cipher.doFinal(key);prefs(c).edit().putString("tree",tree.toString()).putInt("days",days).putString("salt",EncryptedBackup.hex(salt)).putString("key",EncryptedBackup.hex(wrapped)).putString("iv",EncryptedBackup.hex(cipher.iv)).putBoolean("enabled",true).remove("error").commit()}finally{key.fill(0)};schedule(c)}finally{password.fill('\u0000')}}
 fun schedule(c:Context){val p=prefs(c);if(!p.getBoolean("enabled",false))return;WorkManager.getInstance(c).enqueueUniquePeriodicWork("academic-encrypted-backup",ExistingPeriodicWorkPolicy.UPDATE,PeriodicWorkRequestBuilder<BackupWorker>(p.getInt("days",1).toLong(),TimeUnit.DAYS).setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build()).build())}
 fun disable(c:Context){WorkManager.getInstance(c).cancelUniqueWork("academic-encrypted-backup");prefs(c).edit().putBoolean("enabled",false).remove("key").remove("iv").commit()}
 suspend fun run(c:Context)=lock.withLock{
  val p=prefs(c);require(p.getBoolean("enabled",false)){"فعّل النسخ الدوري أولًا."};val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,deviceKey(),GCMParameterSpec(128,EncryptedBackup.unhex(p.getString("iv","")!!)));val key=cipher.doFinal(EncryptedBackup.unhex(p.getString("key","")!!));var created:DocumentFile?=null
  try{val db=AcademicDatabase.get(c);val d=db.academicDao();val plain=db.withTransaction{val courses=d.getCourses();require(courses.isNotEmpty());AcademicBackupManager.encode(d.getUniversities(),d.getPrograms(),courses,d.getHighSchoolGrades(),d.getEvents(),d.getHistory(),d.getArchives(),PlanningBackup.read(d)).toString()}
   val bytes=EncryptedBackup.encryptWithKey(plain,key,EncryptedBackup.unhex(p.getString("salt","")!!)).toByteArray();val tree=DocumentFile.fromTreeUri(c,Uri.parse(p.getString("tree",null)))?:error("المجلد غير متاح.")
   created=tree.createFile("application/json","AcademicJourney-encrypted-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(6)}.json")?:error("تعذر إنشاء النسخة.");c.contentResolver.openOutputStream(created.uri,"w")?.use{it.write(bytes);it.flush()}?:error("تعذر كتابة النسخة.")
   val check=c.contentResolver.openInputStream(created.uri)?.use{it.readBytesLimited(44000000)}?:error("تعذر التحقق من النسخة.");require(check.contentEquals(bytes)){"لم تكتمل كتابة الملف."};p.edit().putLong("last_success",System.currentTimeMillis()).remove("error").commit()
  }catch(e:Exception){created?.delete();if(e is CancellationException)throw e;p.edit().putString("error",e.message?:"تعذر النسخ").commit();throw e}finally{key.fill(0)}
 }
}
class BackupWorker(c:Context,p:WorkerParameters):CoroutineWorker(c,p){override suspend fun doWork():Result=try{ScheduledBackup.run(applicationContext);Result.success()}catch(e:CancellationException){throw e}catch(e:Exception){if(runAttemptCount<3)Result.retry()else Result.failure()}}
