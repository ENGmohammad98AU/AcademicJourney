package com.academicjourney.app.data
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*
object EncryptedBackup {
 const val FORMAT="com.academicjourney.app.encrypted-backup";const val ITERATIONS=600000
 private const val AAD="$FORMAT|1|PBKDF2WithHmacSHA1|600000|AES/GCM/NoPadding"
 fun salt()=ByteArray(16).also{SecureRandom().nextBytes(it)}
 fun derive(p:CharArray,s:ByteArray):ByteArray{require(p.size>=8){"كلمة المرور يجب ألا تقل عن 8 أحرف."};require(s.size==16);val spec=PBEKeySpec(p,s,ITERATIONS,256);return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded}finally{spec.clearPassword()}}
 fun encrypt(plain:String,p:CharArray):String{val s=salt();val k=derive(p,s);return try{encryptWithKey(plain,k,s)}finally{k.fill(0)}}
 fun encryptWithKey(plain:String,key:ByteArray,salt:ByteArray):String{
  val bytes=plain.toByteArray(Charsets.UTF_8);require(bytes.size<=20000000);val iv=ByteArray(12).also{SecureRandom().nextBytes(it)}
  val encrypted=try{Cipher.getInstance("AES/GCM/NoPadding").run{init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv));updateAAD(AAD.toByteArray());doFinal(bytes)}}finally{bytes.fill(0)}
  return JSONObject().put("formatId",FORMAT).put("version",1).put("iterations",ITERATIONS).put("kdf","PBKDF2WithHmacSHA1").put("cipher","AES/GCM/NoPadding").put("salt",hex(salt)).put("iv",hex(iv)).put("data",hex(encrypted)).toString()
 }
 fun decrypt(encoded:String,p:CharArray):String{
  require(encoded.length<=44000000);val o=JSONObject(encoded);require(o.getString("formatId")==FORMAT&&o.getInt("version")==1&&o.getInt("iterations")==ITERATIONS&&o.getString("kdf")=="PBKDF2WithHmacSHA1"&&o.getString("cipher")=="AES/GCM/NoPadding"){"صيغة النسخة المشفرة غير مدعومة."}
  val s=unhex(o.getString("salt"));val iv=unhex(o.getString("iv"));require(s.size==16&&iv.size==12);val key=derive(p,s)
  return try{val bytes=Cipher.getInstance("AES/GCM/NoPadding").run{init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv));updateAAD(AAD.toByteArray());doFinal(unhex(o.getString("data")))};try{require(bytes.size<=20000000);String(bytes,Charsets.UTF_8)}finally{bytes.fill(0)}}catch(e:AEADBadTagException){throw IllegalArgumentException("كلمة المرور غير صحيحة أو الملف تالف.",e)}finally{key.fill(0)}
 }
 fun hex(b:ByteArray)=b.joinToString(""){"%02x".format(it)}
 fun unhex(s:String):ByteArray{require(s.length%2==0&&s.all{it.digitToIntOrNull(16)!=null});return ByteArray(s.length/2){s.substring(it*2,it*2+2).toInt(16).toByte()}}
}
