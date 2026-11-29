package br.com.calculacorrida

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Emulator display capture can be null while API 26 resizes; app-view capture remains real rendering. */
internal object DashboardCapture {
    fun save(activity:Activity,file:File) {
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.waitForIdleSync()
        var image:Bitmap?=null
        repeat(3){if(image==null){Thread.sleep(150);image=inst.uiAutomation.takeScreenshot()}}
        if(image==null){
            inst.runOnMainSync{
                val view=activity.window.decorView
                check(view.width>0&&view.height>0){"App view must be laid out before capture"}
                image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(image!!))
            }
            println("System screenshot unavailable after resize; captured the actual app view.")
        }
        file.parentFile?.mkdirs()
        file.outputStream().use{check(image!!.compress(Bitmap.CompressFormat.PNG,100,it))}
        image!!.recycle()
    }
}
