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
    @Test fun visibleStartBackgroundCaptureAndStopProducePrivateSilentVideo() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val context=inst.targetContext
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        shell("pm grant ${context.packageName} android.permission.CAMERA")
        if(android.os.Build.VERSION.SDK_INT>=33) shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val folder=File(context.filesDir,"safety-videos")
        val before=folder.listFiles().orEmpty().map { it.name }.toSet()
        var activity:Activity?=null
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
        fun waitUntil(condition:()->Boolean) { val end=System.currentTimeMillis()+15000; while(!condition() && System.currentTimeMillis()<end) Thread.sleep(100); assertTrue("Camera failure: "+SafetyCameraService.failureReason,condition()) }
        try {
            assertFalse(SafetyCameraService.recording)
            activity=inst.startActivitySync(Intent(context,SafetyCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            inst.waitForIdleSync()
            assertFalse("Opening controls must not start camera",SafetyCameraService.recording)
            inst.runOnMainSync { views(activity!!.window.decorView).filterIsInstance<Button>().first { it.text=="Iniciar gravação" }.performClick() }
            waitUntil { SafetyCameraService.recording }
            shell("input keyevent KEYCODE_HOME")
            Thread.sleep(2500)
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
            } finally { extractor.release() }
        } finally {
            context.stopService(Intent(context,SafetyCameraService::class.java))
            inst.runOnMainSync { activity?.finish() }
            folder.listFiles().orEmpty().filter { it.name !in before }.forEach { it.delete() }
        }
    }
}
