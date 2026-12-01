package br.com.calculacorrida

import android.app.Activity
import android.content.Intent
import android.media.MediaExtractor
import android.os.SystemClock
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PxMessageHistoryTest {
 @Test fun realAudioUploadAndOfflineHistoryUseIndependentPxVolume(){
  val inst=InstrumentationRegistry.getInstrumentation();val c=inst.targetContext;val prefs=c.getSharedPreferences("px_audio",0);val names=listOf("px_audio","user_session");val backups=names.associateWith{c.getSharedPreferences(it,0).all.toMap()}
  val oldVoice=PxVoiceDependencies.create;val oldGateway=PxDependencies.gateway;val oldHistory=PxHistoryDependencies.create;val oldFriends=FriendsDependencies.gateway
  val channel=UUID.randomUUID().toString();val account=UUID.randomUUID().toString();val session=UUID.randomUUID().toString();val clip=UUID.randomUUID().toString();val recordedMode=java.util.concurrent.atomic.AtomicBoolean(true);val liveConnections=AtomicInteger();val uploads=AtomicInteger();var uploaded:ByteArray?=null;var activity:Activity?=null
  fun main(run:()->Unit)=inst.runOnMainSync{run()}
  fun views(v:View):List<View> =listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
  fun waitFor(message:String,check:()->Boolean){val end=SystemClock.elapsedRealtime()+15000;while(!check()&&SystemClock.elapsedRealtime()<end)Thread.sleep(80);assertTrue(message,check())}
  fun shell(cmd:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use{it.readBytes()}
  try {
   val payload=Base64.encodeToString(JSONObject().put("sub",account).put("session_id",session).toString().toByteArray(),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
   main{SessionManager(c).saveUser("px-history@example.invalid","fixture.$payload.fixture",null)}
   shell("pm grant ${c.packageName} android.permission.RECORD_AUDIO");if(android.os.Build.VERSION.SDK_INT>=31)shell("pm grant ${c.packageName} android.permission.BLUETOOTH_CONNECT");if(android.os.Build.VERSION.SDK_INT>=33)shell("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
   PxDependencies.gateway={object:PxGateway{override fun currentAccount()=true;override fun call(action:String,data:JSONObject)=if(action=="list")JSONObject().put("channels",JSONArray().put(JSONObject().put("id",channel).put("name","Histórico QA").put("kind","private").put("accepted",true)))else JSONObject().put("ok",true).put("recorded",recordedMode.get()).put("direct_ptt",true).put("can_talk",true)}}
   PxVoiceDependencies.create={_,_,_->object:PxVoice{override val mayPublish=true;override suspend fun connect(url:String,token:String){liveConnections.incrementAndGet()};override suspend fun microphone(enabled:Boolean)=true;override fun volumes(muted:Boolean){};override fun close(){}}}
   FriendsDependencies.gateway={_,_->object:FriendsGateway{override fun call(action:String,data:JSONObject)=JSONObject().put("friends",JSONArray())}}
   PxHistoryDependencies.create={object:PxHistoryGateway{
    override fun call(action:String,data:JSONObject):JSONObject=when(action){
     "reserve"->JSONObject().put("id",clip)
     "history"->JSONObject().put("tip",if(uploads.get()>0)1 else 0).put("enabled",true).put("clips",if(uploads.get()>0)JSONArray().put(JSONObject().put("id",clip).put("sequence",1).put("owner",account).put("name","Mensagem recebida offline").put("created_at","2026-12-01T12:00:00Z").put("duration_ms",1000).put("sha256",java.security.MessageDigest.getInstance("SHA-256").digest(uploaded!!).joinToString(""){"%02x".format(it)}))else JSONArray())
     "poll"->JSONObject().put("enabled",true).put("clips",JSONArray())
     else->JSONObject().put("channels",JSONArray())
    }
    override fun upload(channel:String,clip:String,bytes:ByteArray):JSONObject{uploaded=bytes;uploads.incrementAndGet();return JSONObject().put("ok",true)}
    override fun media(channel:String,clip:String)=uploaded!!
   }}
   activity=inst.startActivitySync(Intent(c,PxActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()
   waitFor("channel shown"){var found=false;main{found=views(activity!!.window.decorView).filterIsInstance<TextView>().any{it.text.toString()=="Entrar no canal"}};found}
   main{views(activity!!.window.decorView).filterIsInstance<TextView>().first{it.text.toString()=="Entrar no canal"}.performClick()}
   waitFor("recorded channel connects"){PxService.status.value.connected&&PxService.status.value.recorded}
   main{PxVolume.set(c,25)};assertEquals(.25f,PxVolume.get(c),0f)
   main{PxService.press()};waitFor("microphone records"){PxService.status.value.talking};Thread.sleep(1200);main{PxService.release()}
   waitFor("recorded bytes uploaded"){uploads.get()==1};assertFalse(PxService.status.value.talking)
   recordedMode.set(false);waitFor("mode switches back to live without losing channel"){PxService.status.value.connected&&!PxService.status.value.recorded&&liveConnections.get()==1};assertFalse(PxService.status.value.talking)
   val file=java.io.File(c.cacheDir,"px-history-test.m4a");file.writeBytes(uploaded!!);val extractor=MediaExtractor();extractor.setDataSource(file.absolutePath);assertEquals(1,extractor.trackCount);assertTrue(extractor.getTrackFormat(0).getString("mime")!!.startsWith("audio/"));extractor.release();file.delete()
   main{c.stopService(Intent(c,PxService::class.java));activity?.finish()};Thread.sleep(250)
   activity=inst.startActivitySync(Intent(c,PxHistoryActivity::class.java).putExtra("channel",channel).putExtra("name","Histórico QA").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()
   waitFor("offline message visible without joining live channel"){var found=false;main{found=views(activity!!.window.decorView).filterIsInstance<TextView>().any{it.text.toString().contains("Mensagem recebida offline")}};found}
   assertFalse(PxService.status.value.active);assertEquals(.25f,PxVolume.get(c),0f)
  }finally{
   main{activity?.finish();c.stopService(Intent(c,PxService::class.java))};Thread.sleep(200)
   PxVoiceDependencies.create=oldVoice;PxDependencies.gateway=oldGateway;PxHistoryDependencies.create=oldHistory;FriendsDependencies.gateway=oldFriends
   for((name,values)in backups){val e=c.getSharedPreferences(name,0).edit().clear();values.forEach{(k,v)->when(v){is String->e.putString(k,v);is Boolean->e.putBoolean(k,v);is Int->e.putInt(k,v);is Long->e.putLong(k,v);is Float->e.putFloat(k,v)}};e.commit()}
   c.getSharedPreferences("px_seen_$account",0).edit().clear().commit()
  }
 }
}
