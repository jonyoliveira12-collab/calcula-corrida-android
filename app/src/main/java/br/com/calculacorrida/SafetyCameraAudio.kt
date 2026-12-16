package br.com.calculacorrida

import android.content.Context

/** Audio is opt-in. The choice applies to the next explicitly started recording. */
object SafetyCameraAudio {
    const val EXTRA_AUDIO="camera_audio"
    fun enabled(context:Context)=context.getSharedPreferences("safety_camera",Context.MODE_PRIVATE).getBoolean("audio_enabled",false)
    fun setEnabled(context:Context,enabled:Boolean){context.getSharedPreferences("safety_camera",Context.MODE_PRIVATE).edit().putBoolean("audio_enabled",enabled).apply()}
    const val PX_CONFLICT="Para gravar com áudio, saia do PX primeiro. Você pode continuar gravando vídeo sem áudio."
}
