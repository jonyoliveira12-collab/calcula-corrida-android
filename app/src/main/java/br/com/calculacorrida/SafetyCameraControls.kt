package br.com.calculacorrida
import android.content.Context
import android.content.Intent

object SafetyCameraControls {
    fun openOrStop(context:Context,stopOnly:Boolean=SafetyCameraService.recording) {
        if(stopOnly) context.stopService(Intent(context,SafetyCameraService::class.java))
        else context.startActivity(Intent(context,SafetyCameraStartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
