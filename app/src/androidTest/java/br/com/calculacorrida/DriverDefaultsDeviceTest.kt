package br.com.calculacorrida

import android.app.Activity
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
class DriverDefaultsDeviceTest {
    @Test fun freshSettingsAndTrafficRangesRemainIndependentAcrossScreens() {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        val names=listOf("settings","user_session");val backup=names.associateWith{context.getSharedPreferences(it,0).all.toMap()}
        val prefs=context.getSharedPreferences("settings",0);var activity:Activity?=null
        fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
        fun labels()=views(activity!!.window.decorView).filterIsInstance<TextView>().map{it.text.toString()}
        fun tab(name:String){inst.runOnMainSync{views(activity!!.window.decorView).first{it.contentDescription==name&&it.isClickable}.performClick()};inst.waitForIdleSync()}
        try {
            prefs.edit().clear().commit();DriverDefaults.initialize(context)
            prefs.edit().putBoolean("notification_permission_asked",true).commit()
            SessionManager(context).saveUser("defaults@example.invalid","fixture-token",null)
            activity=inst.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()
            tab("Metas")
            inst.runOnMainSync{
                val all=labels();assertTrue(all.any{it.contains("R$ 1,10")&&it.contains("R$ 1,54")})
                assertTrue(all.any{it.contains("R$ 30,00")&&it.contains("R$ 44,00")})
                assertTrue(all.any{it.contains("4,60")&&it.contains("4,65")})
            }
            tab("Configurações")
            inst.runOnMainSync{val all=labels();assertTrue(all.any{it.startsWith("R$ 1,65")});assertTrue(all.any{it.startsWith("R$ 45,00")});assertTrue(all.any{it.startsWith("R$ 1,50")})}
            assertTrue(prefs.getBoolean("show_rating",false));assertTrue(prefs.getBoolean("show_time",false));assertFalse(prefs.getBoolean("show_profit",true));assertFalse(prefs.getBoolean("voice_enabled",true))
            prefs.edit().putFloat("min_per_km",3f).putFloat("min_per_hour",75f).commit();tab("Metas")
            inst.runOnMainSync{assertTrue(labels().any{it.contains("R$ 1,10")&&it.contains("R$ 1,54")});assertTrue(labels().any{it.contains("R$ 30,00")&&it.contains("R$ 44,00")})}
            val intent=SupportContact.intent("Conta e acesso")
            assertEquals(Intent.ACTION_VIEW,intent.action);assertEquals("wa.me",intent.data!!.host);assertEquals("/5541995976826",intent.data!!.path);assertTrue(intent.data!!.getQueryParameter("text")!!.contains("Conta e acesso"))
        } finally {
            inst.runOnMainSync{activity?.finish()}
            for((name,original)in backup){val edit=context.getSharedPreferences(name,0).edit().clear();original.forEach{(k,v)->when(v){is String->edit.putString(k,v);is Boolean->edit.putBoolean(k,v);is Float->edit.putFloat(k,v);is Int->edit.putInt(k,v);is Long->edit.putLong(k,v)}};edit.commit()}
        }
    }
}
