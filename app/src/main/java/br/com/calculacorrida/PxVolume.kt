package br.com.calculacorrida

import android.content.Context

object PxVolume {
    fun get(context:Context):Float=context.getSharedPreferences("px_audio",0).getInt("volume",100).coerceIn(0,100)/100f
    fun set(context:Context,percent:Int){context.getSharedPreferences("px_audio",0).edit().putInt("volume",percent.coerceIn(0,100)).apply()}
}
