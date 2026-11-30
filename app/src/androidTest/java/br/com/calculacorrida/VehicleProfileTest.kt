package br.com.calculacorrida

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VehicleProfileTest {
    @Test fun vehicleChoicePersistsAndKeepsIndependentCostsAndLimits() {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        val prefs=context.getSharedPreferences("settings",0)
        val names=listOf("settings","user_session","journey")
        val backups=names.associateWith{context.getSharedPreferences(it,0).all.toMap()}
        var activity:MainActivity?=null
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
        fun choose(label:String) {
            inst.runOnMainSync{views(activity!!.window.decorView).first{it.contentDescription=="Selecionar $label"}.performClick()}
            inst.waitForIdleSync()
        }
        try {
            prefs.edit().clear().commit();DriverDefaults.initialize(context)
            prefs.edit().putFloat("cost_per_km",1.8f).putFloat("good_per_km",2.2f).putFloat("min_per_hour",70f).putBoolean("notification_permission_asked",true).commit()
            SessionManager(context).saveUser("vehicle@example.invalid","fixture-token",null)
            activity=inst.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity;inst.waitForIdleSync()
            choose("Moto")
            assertEquals(VehicleProfile.MOTORCYCLE,VehicleProfile.current(prefs))
            assertEquals(1.8f,prefs.getFloat("cost_per_km",0f),0f)
            prefs.edit().putFloat("cost_per_km",.4f).putFloat("good_per_km",1.3f).putFloat("min_per_hour",35f).commit()
            choose("Carro")
            assertEquals(1.8f,prefs.getFloat("cost_per_km",0f),0f)
            assertEquals(2.2f,prefs.getFloat("good_per_km",0f),0f)
            assertEquals(70f,prefs.getFloat("min_per_hour",0f),0f)
            choose("Moto")
            assertEquals(.4f,prefs.getFloat("cost_per_km",0f),0f)
            assertEquals(1.3f,prefs.getFloat("good_per_km",0f),0f)
            assertEquals(35f,prefs.getFloat("min_per_hour",0f),0f)
            assertFalse(VehicleProfile.select(prefs,"truck"))
            inst.runOnMainSync{activity!!.finish()};inst.waitForIdleSync()
            activity=inst.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity;inst.waitForIdleSync()
            assertEquals(VehicleProfile.MOTORCYCLE,VehicleProfile.current(prefs))
            inst.runOnMainSync{assertTrue(views(activity!!.window.decorView).filterIsInstance<TextView>().any{it.text.toString()=="SEU VEÍCULO • MOTO"})}
            val offer=OfferTextParser.ParsedOffer(18.0,1.0,5.0,18.0,null)
            JourneyStore.record(context,offer,TripCalculator.calculate(18.0,1.0,5.0,18.0)!!,"manual")
            assertEquals("motorcycle",JourneyStore.getRecords(context).first().optString("vehicle"))
        } finally {
            inst.runOnMainSync{activity?.finish()}
            for((name,values)in backups){val e=context.getSharedPreferences(name,0).edit().clear();values.forEach{(k,v)->when(v){is String->e.putString(k,v);is Boolean->e.putBoolean(k,v);is Float->e.putFloat(k,v);is Int->e.putInt(k,v);is Long->e.putLong(k,v)}};e.commit()}
        }
    }
}
