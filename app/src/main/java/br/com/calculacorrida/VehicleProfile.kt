package br.com.calculacorrida

import android.content.SharedPreferences

/** Active settings stay compatible with the reader; each vehicle owns its saved numeric values. */
object VehicleProfile {
    const val KEY = "vehicle_profile"
    const val CAR = "car"
    const val MOTORCYCLE = "motorcycle"
    val keys = setOf("min_per_km", "min_per_hour", "cost_per_km", "bad_per_km", "good_per_km",
        "bad_per_hour", "good_per_hour", "min_rating", "good_rating", "min_fare", "min_profit")
    fun current(prefs: SharedPreferences): String = if(prefs.getString(KEY,CAR)==MOTORCYCLE) MOTORCYCLE else CAR
    fun label(mode: String): String = if(mode==MOTORCYCLE) "Moto" else "Carro"
    fun savedKey(mode:String,key:String) = "vehicle_${mode}_$key"

    /** One atomic transaction prevents partially restored limits. Existing settings are never reset. */
    @Synchronized fun select(prefs:SharedPreferences, mode:String):Boolean {
        if(mode !in setOf(CAR,MOTORCYCLE))return false
        val old=current(prefs)
        if(old==mode)return true
        val all=prefs.all
        val edit=prefs.edit()
        for(key in keys) {
            val active=(all[key] as? Number)?.toFloat() ?: continue
            edit.putFloat(savedKey(old,key),active)
            // On first selection inherit the user's values, not an invented motorcycle cost.
            val next=(all[savedKey(mode,key)] as? Number)?.toFloat() ?: active
            edit.putFloat(key,next)
        }
        return edit.putString(KEY,mode).commit()
    }
}
