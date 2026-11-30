package br.com.calculacorrida

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

/** First-run values and a non-destructive split of legacy shared classification/goal keys. */
object DriverDefaults {
    fun missing(existing:Map<String,*>):Map<String,Any> {
        val defaults=linkedMapOf<String,Any>(
            "min_per_km" to 1.65f,"min_per_hour" to 45f,"cost_per_km" to 1.50f,
            "bad_per_km" to 1.10f,"good_per_km" to ((existing["min_per_km"] as? Number)?.toFloat()?:1.54f),
            "bad_per_hour" to ((existing["min_per_hour"] as? Number)?.toFloat()?:30f),"good_per_hour" to 44f,
            "min_rating" to 4.60f,"good_rating" to 4.65f,"min_fare" to 0f,"min_profit" to 0f,
            "show_rating" to true,"show_time" to true,"show_profit" to false,"voice_enabled" to false,
            "label_bad" to "Vixe não dá","label_review" to "Será?","label_good" to "Bora carai"
        )
        return defaults.filterKeys{!existing.containsKey(it)}
    }
    fun initialize(context:Context) {
        val prefs=context.getSharedPreferences("settings",Context.MODE_PRIVATE)
        val values=missing(prefs.all)
        if(values.isEmpty())return
        val edit=prefs.edit()
        values.forEach{(key,value)->when(value){is Float->edit.putFloat(key,value);is Boolean->edit.putBoolean(key,value);is String->edit.putString(key,value)}}
        edit.commit()
    }
    fun value(prefs:SharedPreferences,key:String,default:Float):Float = prefs.getFloat(key,when(key){
        "good_per_km"->prefs.getFloat("min_per_km",default)
        "bad_per_hour"->prefs.getFloat("min_per_hour",default)
        else->default
    })
}
class JhonDriverApplication:Application() {
    override fun onCreate(){super.onCreate();DriverDefaults.initialize(this)}
}
