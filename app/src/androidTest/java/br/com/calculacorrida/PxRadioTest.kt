package br.com.calculacorrida

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PxRadioTest {
    @Test fun optInBubbleHoldReleaseCancelAndStopAreIndependentOfReader()=fixture{f->
        assertFalse(PxService.status.value.active);assertFalse(PxService.overlayVisibleForTest());assertEquals(0,f.enabled.get())
        f.join();f.waitFor("PX connects"){PxService.status.value.connected};assertFalse("No duplicate overlay inside the PX screen",PxService.overlayVisibleForTest());f.screenshot()
        assertFalse(PxService.status.value.talking);assertEquals(0,f.enabled.get());assertEquals(f.readerSetting,f.context.getSharedPreferences("settings",0).getBoolean("reader_paused",false))
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("press publishes"){f.enabled.get()==1&&PxService.status.value.talking};f.touch(MotionEvent.ACTION_UP);f.waitFor("release mutes"){!f.microphone};assertFalse(PxService.status.value.talking)
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("second capture starts"){f.enabled.get()==2};f.touch(MotionEvent.ACTION_CANCEL);f.waitFor("cancel mutes"){!f.microphone}
        f.main{f.activity!!.finish()};f.activity=null
        assertTrue(PxService.status.value.active);f.waitFor("separate bubble appears outside PX"){PxService.overlayVisibleForTest()}
        f.overlayTouch(MotionEvent.ACTION_DOWN);f.waitFor("background bubble starts voice"){f.enabled.get()==3&&f.microphone};f.overlayTouch(MotionEvent.ACTION_UP);f.waitFor("background release stops voice"){!f.microphone}
        f.stop();f.waitFor("bubble removed after stop"){!PxService.status.value.active&&!PxService.overlayVisibleForTest()};assertFalse(f.microphone)
    }
    @Test fun cameraAudioCannotInterruptAnActivePxChannel()=fixture{f->
        f.join();f.waitFor("PX connects"){PxService.status.value.connected}
        f.main{f.context.startForegroundService(Intent(f.context,SafetyCameraService::class.java).putExtra(SafetyCameraAudio.EXTRA_AUDIO,true))}
        f.waitFor("Audio camera is rejected while PX owns its channel"){
            SafetyCameraService.failureReason.startsWith("PX microphone conflict") && !SafetyCameraService.recording && !SafetyCameraService.usesMicrophone
        }
        assertTrue(PxService.status.value.connected)
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("PX still transmits"){f.microphone}
        f.touch(MotionEvent.ACTION_UP);f.waitFor("PX still releases the microphone"){!f.microphone}
    }
    @Test fun authorizedChannelStartsLocallyWithoutAnyTalkRequest()=fixture{f->
        f.direct=true;f.join();f.waitFor("PX connects"){PxService.status.value.connected};f.claimGate=CountDownLatch(1)
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("local microphone starts"){f.microphone};assertEquals("No network floor request on direct PTT",0,f.claims.get())
        f.touch(MotionEvent.ACTION_UP);f.waitFor("local microphone stops"){!f.microphone};assertFalse(PxService.status.value.talking)
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("second hold starts"){f.enabled.get()==2};f.touch(MotionEvent.ACTION_CANCEL);f.waitFor("cancel stops immediately"){!f.microphone};assertEquals(0,f.claims.get())
    }
    @Test fun releasingBeforeGrantNeverStartsMicrophone()=fixture{f->
        f.join();f.waitFor("PX connects"){PxService.status.value.connected};f.claimGate=CountDownLatch(1)
        f.touch(MotionEvent.ACTION_DOWN);assertTrue("Touch feedback is immediate while authorization is pending",PxService.status.value.requesting);f.waitFor("claim requested"){f.claims.get()>0};f.touch(MotionEvent.ACTION_UP);f.claimGate!!.countDown();Thread.sleep(600);assertEquals(0,f.enabled.get());assertFalse(f.microphone)
    }
    @Test fun audioInterruptionKeepsChannelButAccountChangeStillStopsIt()=fixture{f->
        f.join();f.waitFor("PX connects"){PxService.status.value.connected};f.touch(MotionEvent.ACTION_DOWN);f.waitFor("voice starts"){f.microphone};f.main{f.voiceEvent?.invoke("focus-lost","")};f.waitFor("interruption releases microphone"){!f.microphone&&PxService.status.value.audioInterrupted};assertTrue(PxService.status.value.connected);assertTrue(PxService.status.value.active)
        f.main{f.context.startService(Intent(f.context,PxService::class.java).setAction(PxService.RESUME_AUDIO))};f.waitFor("listening resumes without reopening microphone"){!PxService.status.value.audioInterrupted};assertFalse(f.microphone);assertEquals(1,f.enabled.get())
        f.main{f.voiceEvent?.invoke("reconnecting","")};f.waitFor("transport retry retains channel"){PxService.status.value.active&&!PxService.status.value.connected};f.main{f.voiceEvent?.invoke("reconnected","")};f.waitFor("transport recovers without another join"){PxService.status.value.connected};assertFalse(f.microphone)
        f.valid=false;f.main{f.context.getSharedPreferences("user_session",0).edit().putString("access_token","another-test-account").apply()};f.waitFor("account change stops PX"){!PxService.status.value.active};assertFalse(f.microphone)
    }
    @Test fun tapModeStopsOnSecondTapAndWorksFromSeparateBubble()=fixture{f->
        f.main{PxService.setTapMode(f.context,true)};f.join();f.waitFor("PX connects"){PxService.status.value.connected}
        assertTrue(PxService.status.value.tapToTalk)
        f.touch(MotionEvent.ACTION_DOWN);assertFalse(f.microphone);f.touch(MotionEvent.ACTION_UP);f.waitFor("tap starts voice"){f.microphone}
        f.touch(MotionEvent.ACTION_DOWN);f.touch(MotionEvent.ACTION_UP);f.waitFor("second tap stops"){!f.microphone}
        f.main{f.activity!!.finish()};f.activity=null;f.waitFor("bubble visible"){PxService.overlayVisibleForTest()}
        f.overlayTouch(MotionEvent.ACTION_DOWN);f.overlayTouch(MotionEvent.ACTION_UP);f.waitFor("bubble tap starts"){f.microphone}
        f.overlayTouch(MotionEvent.ACTION_DOWN);f.overlayTouch(MotionEvent.ACTION_UP);f.waitFor("bubble second tap stops"){!f.microphone}
        f.main{PxService.setTapMode(f.context,false)};assertFalse(PxService.status.value.tapToTalk)
    }
    @Test fun screenOffRetainsChannelAndNeverLeavesMicrophoneOn()=fixture{f->
        f.direct=true;f.join();f.waitFor("PX connects"){PxService.status.value.connected};val channel=PxService.status.value.channel
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("voice starts"){f.microphone};f.screen(false)
        f.waitFor("screen lock stops only transmission"){!f.microphone&&!PxService.overlayVisibleForTest()};Thread.sleep(4000)
        assertTrue(PxService.status.value.active);assertTrue(PxService.status.value.connected);assertEquals(channel,PxService.status.value.channel);assertEquals(1,f.connections.get());assertTrue(f.ticks.get()>0)
        f.screen(true);assertTrue(PxService.status.value.connected);assertFalse(f.microphone)
    }
    @Test fun temporaryNetworkFailureAndTransportDisconnectKeepTheChannelWithoutReopeningMicrophone()=fixture{f->
        f.direct=true;f.join();f.waitFor("PX connects"){PxService.status.value.connected};val channel=PxService.status.value.channel
        val audio=f.context.getSystemService(android.content.Context.AUDIO_SERVICE)as android.media.AudioManager;val systemVolume=audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        f.main{PxVolume.set(f.context,35)};f.waitFor("PX gain applied to receiver"){f.volume==.35f}
        assertEquals(systemVolume,audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
        f.main{f.voiceEvent?.invoke("track","")};assertEquals(.35f,f.volume,0f)
        f.touch(MotionEvent.ACTION_DOWN);f.waitFor("voice starts"){f.microphone};f.tickFailures=2
        f.waitFor("temporary failure releases microphone"){!f.microphone};assertTrue(PxService.status.value.active)
        f.waitFor("server heartbeat recovers"){f.ticks.get()>2};assertTrue(PxService.status.value.connected);assertEquals(1,f.connections.get())
        f.main{f.voiceEvent?.invoke("disconnected","")};f.waitFor("transport reconnects automatically"){f.connections.get()==2&&PxService.status.value.connected}
        assertEquals(channel,PxService.status.value.channel);assertFalse(f.microphone);assertEquals(1,f.enabled.get())
    }
    @Test fun realFingerDriftDoesNotCancelHoldOrDragTheBubble()=fixture{f->
        f.direct=true;f.join();f.waitFor("PX connects"){PxService.status.value.connected}
        val rect=android.graphics.Rect();f.main{fun locate(v:View):View?{if(v is PxTalkButton)return v;if(v is ViewGroup)for(i in 0 until v.childCount)locate(v.getChildAt(i))?.let{return it};return null};val v=locate(f.activity!!.window.decorView)!!;v.requestRectangleOnScreen(android.graphics.Rect(0,0,v.width,v.height),true)}
        Thread.sleep(250)
        f.main{fun locate(v:View):View?{if(v is PxTalkButton)return v;if(v is ViewGroup)for(i in 0 until v.childCount)locate(v.getChildAt(i))?.let{return it};return null};assertTrue(locate(f.activity!!.window.decorView)!!.getGlobalVisibleRect(rect))}
        fun inject(action:Int,x:Float,y:Float){val now=SystemClock.uptimeMillis();val e=MotionEvent.obtain(now,now,action,x,y,0).apply{source=android.view.InputDevice.SOURCE_TOUCHSCREEN};assertTrue(f.inst.uiAutomation.injectInputEvent(e,true));e.recycle()}
        inject(MotionEvent.ACTION_DOWN,rect.centerX().toFloat(),rect.centerY().toFloat());f.waitFor("Real finger starts voice"){f.microphone}
        inject(MotionEvent.ACTION_MOVE,rect.centerX().toFloat(),rect.bottom+30f);Thread.sleep(250)
        assertTrue("Parent scrolling must not steal an active hold",f.microphone)
        inject(MotionEvent.ACTION_UP,rect.centerX().toFloat(),rect.bottom+30f);f.waitFor("Release outside stops"){!f.microphone}
        f.main{f.activity!!.finish()};f.activity=null;f.waitFor("Bubble visible"){PxService.overlayVisibleForTest()}
        f.waitFor("Bubble laid out"){var ready=false;f.main{ready=PxService.overlayRectForTest()?.isEmpty==false};ready};var original:android.graphics.Rect?=null;f.main{original=PxService.overlayRectForTest()};val b=original!!
        inject(MotionEvent.ACTION_DOWN,b.centerX().toFloat(),b.centerY().toFloat());f.waitFor("Bubble starts voice"){f.microphone}
        inject(MotionEvent.ACTION_MOVE,b.centerX()+30f,b.centerY()+30f);Thread.sleep(250)
        assertTrue("Drift in talk area must not release microphone",f.microphone)
        f.main{assertEquals("Drift must not drag bubble",b,PxService.overlayRectForTest())}
        inject(MotionEvent.ACTION_UP,b.centerX()+30f,b.centerY()+30f);f.waitFor("Bubble release stops"){!f.microphone}
        val starts=f.enabled.get()
        inject(MotionEvent.ACTION_DOWN,b.centerX().toFloat(),b.top+5f)
        inject(MotionEvent.ACTION_MOVE,b.centerX().toFloat(),b.top+65f)
        inject(MotionEvent.ACTION_UP,b.centerX().toFloat(),b.top+65f)
        f.main{assertNotEquals("Header moves bubble",b,PxService.overlayRectForTest())}
        assertEquals("Dragging header must not transmit",starts,f.enabled.get());assertFalse(f.microphone)
    }
    private fun fixture(run:(Fixture)->Unit){val f=Fixture();try{f.setup();run(f)}finally{f.cleanup()}}
    private class Fixture {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        @Volatile var tickFailures=0
        @Volatile var volume=1f
        var activity:Activity?=null;var valid=true;var direct=false;var microphone=false;val enabled=AtomicInteger();val connections=AtomicInteger();val ticks=AtomicInteger();val claims=AtomicInteger();var claimGate:CountDownLatch?=null
        var voiceEvent:((String,String)->Unit)?=null
        private val channel=UUID.randomUUID().toString();private val oldGateway=PxDependencies.gateway;private val oldVoice=PxVoiceDependencies.create;private val oldFriends=FriendsDependencies.gateway
        private val prefs=context.getSharedPreferences("user_session",0);private val original=prefs.all.toMap();private val audioPrefs=context.getSharedPreferences("px_audio",0);private val originalAudio=audioPrefs.all.toMap()
        private val settings=context.getSharedPreferences("settings",0);val readerSetting=settings.getBoolean("reader_paused",false)
        fun main(block:()->Unit)=inst.runOnMainSync(block)
        fun waitFor(message:String,test:()->Boolean){val end=SystemClock.elapsedRealtime()+12000;while(!test()&&SystemClock.elapsedRealtime()<end)Thread.sleep(60);assertTrue(message,test())}
        private fun shell(cmd:String){android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use{it.readBytes()}}
        private fun find(view:View,label:String):Button?{if(view is Button&&view.text.toString()==label)return view;if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),label)?.let{return it};return null}
        fun screen(on:Boolean){shell("input keyevent ${if(on)224 else 223}");if(on)shell("wm dismiss-keyguard")}
        fun setup(){
            screen(true);audioPrefs.edit().putBoolean("tap_to_talk",false).commit()
            main{context.stopService(Intent(context,PxService::class.java))};Thread.sleep(150)
            PxDependencies.gateway={object:PxGateway{override fun currentAccount()=valid;override fun call(action:String,data:JSONObject):JSONObject{if(action=="connect")connections.incrementAndGet();if(action=="tick"){ticks.incrementAndGet();if(tickFailures>0){tickFailures--;throw java.io.IOException("Synthetic temporary network failure")}};if(action=="claim"){claims.incrementAndGet();claimGate?.await(5,TimeUnit.SECONDS)};return if(action=="list")JSONObject().put("ok",true).put("channels",JSONArray().put(JSONObject().put("id",channel).put("name","Douglas").put("kind","private").put("accepted",true)))else JSONObject().put("ok",true).put("direct_ptt",direct).put("url","wss://synthetic.invalid").put("token","synthetic-token").put("name","Douglas").put("can_talk",action=="claim"||action=="tick").put("lease_ms",8000)}}}
            PxVoiceDependencies.create={_,_,event->voiceEvent=event;object:PxVoice{override val mayPublish=true;override suspend fun connect(url:String,token:String){};override suspend fun microphone(enabledNow:Boolean):Boolean{this@Fixture.microphone=enabledNow;if(enabledNow)enabled.incrementAndGet();return true};override fun resumeAudio(){event("focus-gained","")};override fun setVolume(level:Float){this@Fixture.volume=level};override fun volumes(muted:Boolean){};override fun close(){this@Fixture.microphone=false}}}
            FriendsDependencies.gateway={_,_->object:FriendsGateway{override fun call(action:String,data:JSONObject)=JSONObject().put("friends",JSONArray())}}
            main{SessionManager(context).saveUser("px-native@example.invalid","synthetic-token",null)}
            shell("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}");if(android.os.Build.VERSION.SDK_INT>=33)shell("pm grant ${context.packageName} ${Manifest.permission.POST_NOTIFICATIONS}");if(android.os.Build.VERSION.SDK_INT>=31)shell("pm grant ${context.packageName} ${Manifest.permission.BLUETOOTH_CONNECT}");shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
            activity=inst.startActivitySync(Intent(context,PxActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()
        }
        fun join(){if(activity==null)activity=inst.startActivitySync(Intent(context,PxActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitFor("channel loads"){var found=false;main{found=find(activity!!.window.decorView,"Entrar no canal")!=null};found};main{find(activity!!.window.decorView,"Entrar no canal")!!.performClick()}}
        private fun findTalk(view:View):PxTalkButton?{if(view is PxTalkButton)return view;if(view is ViewGroup)for(i in 0 until view.childCount)findTalk(view.getChildAt(i))?.let{return it};return null}
        fun touch(action:Int){main{val button=findTalk(activity!!.window.decorView)!!;val t=SystemClock.uptimeMillis();val e=MotionEvent.obtain(t,t,action,25f,25f,0);button.dispatchTouchEvent(e);e.recycle()}}
        private var gestureRect:android.graphics.Rect?=null
        fun overlayTouch(action:Int){waitFor("Overlay has a laid-out touch target"){var ready=false;main{ready=PxService.overlayRectForTest()?.isEmpty==false};ready};var rect:android.graphics.Rect?=null;main{rect=PxService.overlayRectForTest()};if(action==MotionEvent.ACTION_DOWN)gestureRect=rect;val r=gestureRect?:rect?:error("PX overlay missing");val now=SystemClock.uptimeMillis();val event=MotionEvent.obtain(now,now,action,r.centerX().toFloat(),r.centerY().toFloat(),0);event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN;assertTrue(inst.uiAutomation.injectInputEvent(event,true));event.recycle();if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)gestureRect=null}
        fun screenshot(){Thread.sleep(200);val bitmap=inst.uiAutomation.takeScreenshot()?:error("Screenshot unavailable");val dir=java.io.File(context.filesDir,"screenshots").apply{mkdirs()};java.io.File(dir,"px-central-${context.resources.configuration.screenWidthDp}.png").outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        fun stop(){main{context.stopService(Intent(context,PxService::class.java))}}
        fun cleanup(){screen(true);audioPrefs.edit().clear().apply();val ae=audioPrefs.edit();for((k,v)in originalAudio)when(v){is String->ae.putString(k,v);is Boolean->ae.putBoolean(k,v)};ae.apply();val now=SystemClock.uptimeMillis();val cancel=MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,0f,0f,0);cancel.source=android.view.InputDevice.SOURCE_TOUCHSCREEN;runCatching{inst.uiAutomation.injectInputEvent(cancel,true)};cancel.recycle();claimGate?.countDown();stop();main{activity?.finish()};Thread.sleep(250);PxDependencies.gateway=oldGateway;PxVoiceDependencies.create=oldVoice;FriendsDependencies.gateway=oldFriends;main{prefs.edit().clear().apply();val e=prefs.edit();for((k,v)in original)when(v){is String->e.putString(k,v);is Boolean->e.putBoolean(k,v);is Int->e.putInt(k,v);is Long->e.putLong(k,v)};e.apply()}}
    }
}
