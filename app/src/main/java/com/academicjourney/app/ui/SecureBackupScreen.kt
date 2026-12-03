package com.academicjourney.app.ui
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.academicjourney.app.platform.ScheduledBackup
@Composable
fun SecureBackupScreen(vm:AcademicViewModel,onBack:()->Unit){
 val context=LocalContext.current;val prefs=remember{ScheduledBackup.prefs(context)};var revision by remember{mutableIntStateOf(0)}
 DisposableEffect(prefs){val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->revision++};prefs.registerOnSharedPreferenceChangeListener(listener);onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}}
 val enabled=remember(revision){prefs.getBoolean("enabled",false)};val last=remember(revision){prefs.getLong("last_success",0)};val error=remember(revision){prefs.getString("error",null)}
 var tree by remember{mutableStateOf(prefs.getString("tree",null)?.let(Uri::parse))};var days by remember{mutableIntStateOf(prefs.getInt("days",1))};var password by remember{mutableStateOf("")};var confirmation by remember{mutableStateOf("")};var restore by remember{mutableStateOf<Uri?>(null)};var restorePassword by remember{mutableStateOf("")};val busy by vm.restoreBusy.collectAsState()
 val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->uri?.let{runCatching{context.contentResolver.takePersistableUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION);tree=it}.onFailure{vm.message.value="تعذر الاحتفاظ بإذن المجلد. اختر مجلدًا آخر."}}}
 val file=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){restore=it}
 JourneyPage("نسخ احتياطي مشفّر",onBack){pad->LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
 item{PearlCard{JourneyHeading(if(enabled)"النسخ الدوري مفعّل"else"حماية درجاتك تلقائيًا",if(last>0)"آخر نسخة مكتملة: ${journeyDate(last)}"else"لم تُنشأ نسخة مشفرة بعد")
 if(error!=null)Text(error,color=MaterialTheme.colorScheme.error)
 Text("احتفظ بكلمة المرور لاستعادة النسخ على هاتف آخر. نسيانها يمنع فتحها، وتغييرها لا يغيّر كلمات مرور الملفات السابقة.")
 OutlinedButton({folder.launch(tree)},Modifier.fillMaxWidth()){Text(if(tree==null)"اختيار مجلد النسخ"else"تغيير المجلد")};tree?.let{Text(it.lastPathSegment.orEmpty(),style=MaterialTheme.typography.bodySmall)}
 Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(days==1,{days=1},label={Text("كل يوم")});FilterChip(days==7,{days=7},label={Text("كل أسبوع")})}
 OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("كلمة مرور • 8 أحرف على الأقل")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
 OutlinedTextField(confirmation,{confirmation=it},Modifier.fillMaxWidth(),label={Text("تأكيد كلمة المرور")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
 Button({tree?.let{vm.configureBackup(it,days,password.toCharArray());password="";confirmation=""}},Modifier.fillMaxWidth(),enabled=tree!=null&&password.length>=8&&password==confirmation){Text("حفظ الإعدادات وإنشاء أول نسخة")}
 if(enabled){OutlinedButton({vm.backupNow()},Modifier.fillMaxWidth()){Text("إنشاء نسخة الآن")};TextButton({vm.disableScheduledBackup()}){Text("إيقاف النسخ الدوري")}}
 Text("قد يؤخر نظام الهاتف النسخ التلقائي لتوفير البطارية. راجع تاريخ آخر نسخة؛ تُحفظ كل نسخة كملف مستقل.",style=MaterialTheme.typography.bodySmall)
 }}
 item{PearlCard{JourneyHeading("استعادة نسخة مشفرة");Text("تُعرض الفروق قبل الحفظ. استخدم استيراد PDF أو JSON من المزيد للتقارير والنسخ غير المشفرة.");Button({file.launch(arrayOf("application/json","text/plain","application/octet-stream"))},Modifier.fillMaxWidth(),enabled=!busy){Text("اختيار النسخة المشفرة")}}}
 }}
 restore?.let{uri->AlertDialog(onDismissRequest={restore=null;restorePassword=""},title={Text("فتح النسخة المشفرة")},text={OutlinedTextField(restorePassword,{restorePassword=it},label={Text("كلمة مرور الملف")},visualTransformation=PasswordVisualTransformation(),singleLine=true)},confirmButton={TextButton({vm.importEncrypted(uri,restorePassword.toCharArray());restorePassword="";restore=null},enabled=restorePassword.isNotEmpty()&&!busy){Text("فتح ومعاينة")}},dismissButton={TextButton({restore=null;restorePassword=""}){Text("إلغاء")}})}
}
