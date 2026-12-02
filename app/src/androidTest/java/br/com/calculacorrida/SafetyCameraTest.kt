package br.com.calculacorrida

import android.app.Activity
import android.content.Intent
import android.media.MediaExtractor
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SafetyCameraTest {
    @Test fun visibleStartBackgroundCaptureAndStopProducePrivateSilentVideo()=capture(false)
    @Test fun jdStartsWithoutOpeningControlsAndRecordsFramesWhileScreenIsOff()=capture(true)
    @Test fun segmentsContinueWithScreenOffAndExplicitStopNeverRestarts() {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use{it.readBytes()}
        fun waitFor(message:String,condition:()->Boolean){val end=android.os.SystemClock.elapsedRealtime()+20000;while(!condition()&&android.os.SystemClock.elapsedRealtime()<end)Thread.sleep(100);assertTrue(message+": "+SafetyCameraService.failureReason,condition())}
        shell("pm grant ${context.packageName} android.permission.CAMERA")
        if(android.os.Build.VERSION.SDK_INT>=33)shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val folder=File(context.filesDir,"safety-videos");val before=folder.listFiles().orEmpty().map{it.name}.toSet()
        var activity:Activity?=null
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
        try {
            SafetyCameraService.segmentDurationForTests=4000
            activity=inst.startActivitySync(Intent(context,SafetyCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            inst.waitForIdleSync()
            inst.runOnMainSync{views(activity!!.window.decorView).filterIsInstance<Button>().first{it.text=="Iniciar gravação"}.performClick()}
            waitFor("Initial recording starts"){SafetyCameraService.recording}
            val initialStart=SafetyCameraService.recordingStartedAt
            shell("input keyevent KEYCODE_SLEEP")
            waitFor("Consecutive files start with screen locked"){SafetyCameraService.completedSegments>=2&&SafetyCameraService.recordingStartedAt>initialStart}
            assertFalse(context.getSystemService(android.os.PowerManager::class.java).isInteractive)
            assertTrue(context.getSystemService(android.app.NotificationManager::class.java).activeNotifications.any{it.id==741})
            Thread.sleep(1800)
            SafetyCameraControls.openOrStop(context)
            waitFor("Explicit stop ends the session"){!SafetyCameraService.recording}
            inst.waitForIdleSync()
            val saved=folder.listFiles().orEmpty().filter{it.name !in before}
            assertTrue("Every segment is preserved",saved.size>=3)
            for(video in saved){
                val extractor=MediaExtractor()
                try{extractor.setDataSource(video.absolutePath);assertEquals(1,extractor.trackCount);assertTrue(extractor.getTrackFormat(0).getString("mime")!!.startsWith("video/"));extractor.selectTrack(0);var frames=0;while(extractor.sampleTime>=0){frames++;if(!extractor.advance())break};assertTrue("Each saved segment contains real video frames",frames>=5)}finally{extractor.release()}
            }
            Thread.sleep(4800)
            assertFalse("Manual stop must never restart camera",SafetyCameraService.recording)
            assertEquals(saved.map{it.name}.toSet(),folder.listFiles().orEmpty().filter{it.name !in before}.map{it.name}.toSet())
        } finally {
            SafetyCameraService.segmentDurationForTests=null
            shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard")
            inst.runOnMainSync{context.stopService(Intent(context,SafetyCameraService::class.java));activity?.finish()}
            inst.waitForIdleSync();folder.listFiles().orEmpty().filter{it.name !in before}.forEach{it.delete()}
        }
    }
    private fun capture(fromJd:Boolean) {
        val inst=InstrumentationRegistry.getInstrumentation()
        val context=inst.targetContext
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        shell("pm grant ${context.packageName} android.permission.CAMERA")
        if(android.os.Build.VERSION.SDK_INT>=33) shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val folder=File(context.filesDir,"safety-videos")
        val before=folder.listFiles().orEmpty().map { it.name }.toSet()
        var activity:Activity?=null
        var jdBubble:View?=null
        val wm=context.getSystemService(android.view.WindowManager::class.java)
        var lockFromUs=0L;var lockToUs=0L
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
        fun waitUntil(condition:()->Boolean) { val end=System.currentTimeMillis()+15000; while(!condition() && System.currentTimeMillis()<end) Thread.sleep(100); assertTrue("Camera failure: "+SafetyCameraService.failureReason,condition()) }
        try {
            assertFalse(SafetyCameraService.recording)
            if(fromJd) {
                shell("input keyevent KEYCODE_HOME")
                val controls=inst.addMonitor(SafetyCameraActivity::class.java.name,null,true)
                try {
                    shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
                    val bubble=android.widget.TextView(context).apply {
                        text="JD";gravity=android.view.Gravity.CENTER;setTextColor(android.graphics.Color.BLACK);setBackgroundColor(android.graphics.Color.WHITE)
                        setOnClickListener{SafetyCameraControls.openOrStop(context,false)}
                    }
                    val dp=context.resources.displayMetrics.density
                    inst.runOnMainSync {
                        wm.addView(bubble,android.view.WindowManager.LayoutParams((56*dp).toInt(),(56*dp).toInt(),android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,android.graphics.PixelFormat.TRANSLUCENT).apply{gravity=android.view.Gravity.TOP or android.view.Gravity.START;x=(12*dp).toInt();y=(140*dp).toInt()})
                        jdBubble=bubble
                    }
                    val rect=android.graphics.Rect()
                    waitUntil{var ready=false;inst.runOnMainSync{ready=bubble.getGlobalVisibleRect(rect)&&!rect.isEmpty};ready}
                    Thread.sleep(150)
                    val position=IntArray(2);inst.runOnMainSync{bubble.getLocationOnScreen(position)}
                    val now=android.os.SystemClock.uptimeMillis()
                    for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){
                        val event=android.view.MotionEvent.obtain(now,android.os.SystemClock.uptimeMillis(),action,position[0]+bubble.width/2f,position[1]+bubble.height/2f,0).apply{source=android.view.InputDevice.SOURCE_TOUCHSCREEN}
                        assertTrue(inst.uiAutomation.injectInputEvent(event,true));event.recycle()
                    }
                    waitUntil{SafetyCameraService.recording}
                    inst.runOnMainSync{wm.removeViewImmediate(bubble);jdBubble=null}
                    assertEquals("JD start must not open the full controls",0,controls.hits)
                } finally {inst.removeMonitor(controls)}
            } else {
                activity=inst.startActivitySync(Intent(context,SafetyCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                inst.waitForIdleSync()
                assertFalse("Opening controls must not start camera",SafetyCameraService.recording)
                inst.runOnMainSync { views(activity!!.window.decorView).filterIsInstance<Button>().first { it.text=="Iniciar gravação" }.performClick() }
                waitUntil { SafetyCameraService.recording }
            }
            val startedAt=SafetyCameraService.recordingStartedAt
            Thread.sleep(500)
            shell("input keyevent KEYCODE_HOME")
            Thread.sleep(2500)
            if(fromJd) {
                shell("input keyevent KEYCODE_SLEEP")
                waitUntil{!context.getSystemService(android.os.PowerManager::class.java).isInteractive}
                lockFromUs=(android.os.SystemClock.elapsedRealtime()-startedAt+500)*1000
                Thread.sleep(3000)
                lockToUs=(android.os.SystemClock.elapsedRealtime()-startedAt-500)*1000
                assertTrue("Camera keeps capturing with display off",SafetyCameraService.recording)
                assertTrue("Foreground recording notification stays active",context.getSystemService(android.app.NotificationManager::class.java).activeNotifications.any{it.id==741})
            }
            assertTrue("Capture continues in background",SafetyCameraService.recording)
            val noOpen=inst.addMonitor(SafetyCameraActivity::class.java.name,null,true)
            try {
                SafetyCameraControls.openOrStop(context)
                waitUntil { !SafetyCameraService.recording }
                assertEquals("JD stop must not open the app",0,noOpen.hits)
            } finally { inst.removeMonitor(noOpen) }
            waitUntil { !SafetyCameraService.recording }
            inst.waitForIdleSync()
            val video=folder.listFiles().orEmpty().single { it.name !in before }
            assertTrue(video.length()>1000)
            val extractor=MediaExtractor()
            try {
                extractor.setDataSource(video.absolutePath)
                assertEquals("Video only; never compete with PX microphone",1,extractor.trackCount)
                assertTrue(extractor.getTrackFormat(0).getString("mime")!!.startsWith("video/"))
                if(fromJd){
                    extractor.selectTrack(0)
                    var lockedFrames=0
                    while(extractor.sampleTime>=0){if(extractor.sampleTime in lockFromUs..lockToUs)lockedFrames++;if(!extractor.advance())break}
                    assertTrue("Actual video frames must exist during the locked-screen interval",lockedFrames>=5)
                }
            } finally { extractor.release() }
        } finally {
            shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard")
            context.stopService(Intent(context,SafetyCameraService::class.java))
            inst.runOnMainSync { jdBubble?.let{runCatching{wm.removeViewImmediate(it)}};activity?.finish() }
            folder.listFiles().orEmpty().filter { it.name !in before }.forEach { it.delete() }
        }
    }
}
