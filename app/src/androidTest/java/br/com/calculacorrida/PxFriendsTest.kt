package br.com.calculacorrida

import android.app.Activity
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PxFriendsTest {
    @Test fun addAcceptSearchAndStartPrivateConversationInsidePx() {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        val session=context.getSharedPreferences("user_session",0);val backup=session.all.toMap()
        val oldFriends=FriendsDependencies.gateway;val oldPx=PxDependencies.gateway;val oldVoice=PxVoiceDependencies.create
        val douglas=UUID.randomUUID().toString();val maria=UUID.randomUUID().toString();val channel=UUID.randomUUID().toString()
        val publishing=java.util.concurrent.atomic.AtomicBoolean(false)
        val invited=AtomicInteger();val accepted=AtomicInteger();val privateCalls=AtomicInteger();val snapshots=AtomicInteger()
        val acceptedMaria=java.util.concurrent.atomic.AtomicBoolean(false)
        var activity:Activity?=null
        fun main(run:()->Unit)=inst.runOnMainSync{run()}
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
        fun find(label:String):TextView?=activity?.let{views(it.window.decorView).filterIsInstance<TextView>().firstOrNull{v->v.text.toString()==label}}
        fun waitFor(label:String="state",run:()->Boolean){val until=System.currentTimeMillis()+15000;while(!run()&&System.currentTimeMillis()<until)Thread.sleep(100);assertTrue(label,run())}
        fun click(label:String){waitFor{var yes=false;main{yes=find(label)!=null};yes};main{find(label)!!.performClick()};inst.waitForIdleSync()}
        fun shell(cmd:String)=ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use{it.readBytes()}
        val ui=inst.uiAutomation
        val originalInfo=ui.serviceInfo
        ui.serviceInfo=ui.serviceInfo.apply{flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS}
        try {
            FriendsDependencies.gateway={_,_->object:FriendsGateway{override fun call(action:String,data:JSONObject):JSONObject {
                when(action){"request"->{assertEquals("ABCDEF123456",data.getString("code"));invited.incrementAndGet()};"respond"->{assertEquals(maria,data.getString("peer"));assertTrue(data.getBoolean("accept"));acceptedMaria.set(true);accepted.incrementAndGet()};"snapshot"->snapshots.incrementAndGet();else->error("Unexpected friend action")}
                return JSONObject().put("me",JSONObject().put("code","012345ABCDEF")).put("friends",JSONArray()
                    .put(JSONObject().put("id",douglas).put("name","Douglas").put("state","accepted").put("online",true))
                    .put(JSONObject().put("id",maria).put("name","Maria").put("state",if(acceptedMaria.get())"accepted" else "pending").put("incoming",true)))
            }}}
            PxDependencies.gateway={object:PxGateway{override fun currentAccount()=true;override fun call(action:String,data:JSONObject):JSONObject {
                if(action=="private"){assertEquals(douglas,data.getString("peer"));privateCalls.incrementAndGet();return JSONObject().put("channel",channel)}
                if(action=="list")return JSONObject().put("channels",if(privateCalls.get()==0)JSONArray()else JSONArray().put(JSONObject().put("id",channel).put("name","Douglas").put("kind","private").put("accepted",true)))
                return JSONObject().put("ok",true).put("direct_ptt",true).put("url","wss://fixture.invalid").put("token","fixture-token").put("name","Douglas").put("can_talk",false).put("lease_ms",8000)
            }}}
            PxVoiceDependencies.create={_,_,_->object:PxVoice{override val mayPublish=true;override suspend fun connect(url:String,token:String){};override suspend fun microphone(enabled:Boolean):Boolean{publishing.set(enabled);return true};override fun volumes(muted:Boolean){};override fun close(){}}}
            main{SessionManager(context).saveUser("px-friends@example.invalid","fixture-token",null)}
            shell("pm grant ${context.packageName} android.permission.RECORD_AUDIO")
            if(android.os.Build.VERSION.SDK_INT>=33)shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
            if(android.os.Build.VERSION.SDK_INT>=31)shell("pm grant ${context.packageName} android.permission.BLUETOOTH_CONNECT")
            activity=inst.startActivitySync(Intent(context,PxActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()
            waitFor{snapshots.get()>0};click("Amigos");waitFor{snapshots.get()>=2};Thread.sleep(200)
            click("+ Adicionar amigo")
            fun dialogRoot()=ui.windows.mapNotNull{it.root}.firstOrNull{it.findAccessibilityNodeInfosByText("Adicionar amigo ao PX").isNotEmpty()}
            fun editable(node:android.view.accessibility.AccessibilityNodeInfo?):android.view.accessibility.AccessibilityNodeInfo? {
                if(node==null)return null
                if(node.isEditable&&node.isVisibleToUser)return node
                for(i in 0 until node.childCount)editable(node.getChild(i))?.let{return it}
                return null
            }
            waitFor("Add-friend dialog is visible"){dialogRoot()!=null}
            waitFor("Code field is editable"){editable(dialogRoot())!=null}
            val input=editable(dialogRoot())!!;val args=android.os.Bundle().apply{putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"ABCDEF123456")}
            assertTrue(input.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,args))
            val send=dialogRoot()!!.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()
                ?:dialogRoot()!!.findAccessibilityNodeInfosByText("Enviar convite").first()
            assertTrue(send.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            waitFor("Invite is submitted"){invited.get()==1};waitFor{var yes=false;main{yes=find("Aceitar")!=null};yes};Thread.sleep(200)
            click("Aceitar");waitFor{accepted.get()==1};waitFor{var gone=false;main{gone=find("Aceitar")==null};gone}
            main{val search=views(activity!!.window.decorView).filterIsInstance<EditText>().first{it.hint=="Buscar amigo pelo nome"};search.setText("Dou")}
            main{assertNotNull(find("Douglas"));assertNull(find("Maria"))}
            DashboardCapture.save(activity!!,java.io.File(context.filesDir,"screenshots/px-friends.png"))
            click("Conversar no PX");waitFor{privateCalls.get()==1&&PxService.status.value.connected}
            waitFor{var ready=false;main{ready=find("Canal atual")!=null};ready}
            main{PxService.press()};waitFor{PxService.status.value.talking&&publishing.get()}
            click("Amigos");waitFor{!PxService.status.value.talking&&!publishing.get()}
            assertTrue("Friends management keeps listening without leaving the microphone on",PxService.status.value.connected)
        } finally {
            context.stopService(Intent(context,PxService::class.java));main{activity?.finish()};Thread.sleep(200)
            ui.serviceInfo=originalInfo
            FriendsDependencies.gateway=oldFriends;PxDependencies.gateway=oldPx;PxVoiceDependencies.create=oldVoice
            val edit=session.edit().clear();backup.forEach{(k,v)->when(v){is String->edit.putString(k,v);is Boolean->edit.putBoolean(k,v);is Long->edit.putLong(k,v);is Int->edit.putInt(k,v)}};edit.commit()
        }
    }
}
