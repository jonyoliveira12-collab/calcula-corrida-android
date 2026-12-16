package br.com.calculacorrida

import android.app.Activity
import android.content.Intent
import android.media.MediaExtractor
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SafetyCameraAudioTest {
    @Test fun optInFromJdSavesAudioAndVideoAcrossLockedSegmentsAndBlocksPxMicrophone() {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use{it.readBytes()}
        fun waitFor(message:String,condition:()->Boolean){val end=android.os.SystemClock.elapsedRealtime()+20000;while(!condition()&&android.os.SystemClock.elapsedRealtime()<end)Thread.sleep(100);assertTrue(message+": "+SafetyCameraService.failureReason,condition())}
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
        listOf("CAMERA","RECORD_AUDIO").forEach{shell("pm grant ${context.packageName} android.permission.$it")}
        if(android.os.Build.VERSION.SDK_INT>=33)shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val preferences=context.getSharedPreferences("safety_camera",0);val original=preferences.all["audio_enabled"]
        val folder=File(context.filesDir,"safety-videos");val before=folder.listFiles().orEmpty().map{it.name}.toSet()
        var activity:Activity?=null
        try {
            SafetyCameraAudio.setEnabled(context,false)
            activity=inst.startActivitySync(Intent(context,SafetyCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()
            inst.runOnMainSync{
                val toggle=views(activity!!.window.decorView).filterIsInstance<Switch>().single{it.text=="Gravar áudio do ambiente"}
                assertFalse(toggle.isChecked);toggle.isChecked=true
            }
            assertTrue(SafetyCameraAudio.enabled(context))
            inst.runOnMainSync{activity!!.finish()};activity=null
            SafetyCameraService.segmentDurationForTests=3500
            activity=inst.startActivitySync(Intent(context,SafetyCameraStartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor("JD starts the explicitly selected audio mode"){SafetyCameraService.recording && SafetyCameraService.usesMicrophone}
            assertTrue(context.getSystemService(android.app.NotificationManager::class.java).activeNotifications.any{it.id==741 && it.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().contains("com áudio")})
            // A visible controls screen represents the user's attempt to join PX.
            // Keep foreground-service startup rules separate from the microphone guard.
            activity=inst.startActivitySync(Intent(context,SafetyCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            inst.waitForIdleSync()
            // A second microphone owner must be rejected without stopping the camera.
            inst.runOnMainSync{context.startForegroundService(Intent(context,PxService::class.java).setAction(PxService.JOIN).putExtra("channel","00000000-0000-0000-0000-000000000001"))}
            waitFor("PX explains the camera microphone conflict"){!PxService.status.value.active && PxService.status.value.status.contains("câmera com áudio")}
            assertTrue(SafetyCameraService.recording)
            inst.runOnMainSync{activity!!.finish()};activity=null
            val firstStart=SafetyCameraService.recordingStartedAt
            shell("input keyevent KEYCODE_SLEEP")
            waitFor("The second audio segment starts while locked"){SafetyCameraService.completedSegments>=1 && SafetyCameraService.recordingStartedAt>firstStart}
            val secondStart=SafetyCameraService.recordingStartedAt
            waitFor("Audio sessions continue into consecutive files while locked"){SafetyCameraService.completedSegments>=2 && SafetyCameraService.recordingStartedAt>secondStart}
            assertFalse(context.getSystemService(android.os.PowerManager::class.java).isInteractive)
            Thread.sleep(1800)
            SafetyCameraControls.openOrStop(context)
            waitFor("JD stop releases both camera and microphone"){!SafetyCameraService.recording && !SafetyCameraService.usesMicrophone}
            inst.waitForIdleSync()
            val saved=folder.listFiles().orEmpty().filter{it.name !in before}
            assertTrue("Consecutive audio/video clips are saved",saved.size>=3)
            for(video in saved){
                val extractor=MediaExtractor()
                try {
                    extractor.setDataSource(video.absolutePath)
                    assertEquals("Each MP4 has one video and one audio track",2,extractor.trackCount)
                    val tracks=(0 until extractor.trackCount).associateBy{extractor.getTrackFormat(it).getString("mime")!!}
                    val audio=tracks.entries.single{it.key.startsWith("audio/")};val image=tracks.entries.single{it.key.startsWith("video/")}
                    assertEquals("audio/mp4a-latm",audio.key)
                    for(track in listOf(audio.value,image.value)){
                        extractor.selectTrack(track);extractor.seekTo(0,MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        var samples=0;while(extractor.sampleTime>=0){samples++;if(!extractor.advance())break}
                        assertTrue("Every saved track contains encoded samples",samples>=5)
                        extractor.unselectTrack(track)
                    }
                } finally {extractor.release()}
            }
        } finally {
            SafetyCameraService.segmentDurationForTests=null
            shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard")
            inst.runOnMainSync{context.stopService(Intent(context,SafetyCameraService::class.java));context.stopService(Intent(context,PxService::class.java));activity?.finish()}
            inst.waitForIdleSync()
            preferences.edit().apply{if(original is Boolean)putBoolean("audio_enabled",original)else remove("audio_enabled")}.commit()
            folder.listFiles().orEmpty().filter{it.name !in before}.forEach{it.delete()}
        }
    }
}
