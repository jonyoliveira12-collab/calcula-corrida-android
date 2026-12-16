package br.com.calculacorrida

import android.app.Activity
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic offers remain only in the disposable emulator; real preferences are restored. */
@RunWith(AndroidJUnit4::class)
class CockpitDashboardTest {
    @Test fun gaugesFiltersEmptyStateAndDestinationsSurviveEverySize() {
        val inst=InstrumentationRegistry.getInstrumentation();val context=inst.targetContext
        val names=listOf("user_session","settings","journey","appearance","login_preferences")
        val backup=names.associateWith{context.getSharedPreferences(it,0).all.toMap()}
        var activity:Activity?=null
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use{it.readBytes()}
        fun views(view:View):List<View> = listOf(view)+if(view is ViewGroup)(0 until view.childCount).flatMap{views(view.getChildAt(it))}else emptyList()
        fun close(){inst.runOnMainSync{activity?.finish()};inst.waitForIdleSync();activity=null}
        fun launch(){activity=inst.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));inst.waitForIdleSync()}
        fun screen(name:String){DashboardCapture.save(activity!!,java.io.File(context.filesDir,"screenshots/$name"))}
        try {
            context.getSharedPreferences("settings",0).edit().putBoolean("notification_permission_asked",true).commit()
            val offers=JSONArray().put(JSONObject().put("timestamp",System.currentTimeMillis()).put("app","Uber").put("fare",49.04).put("totalKm",21.9).put("minutes",28.0).put("perKm",2.24).put("perHour",105.09).put("classification","GOOD"))
                .put(JSONObject().put("timestamp",System.currentTimeMillis()-1000).put("app","99").put("fare",20.0).put("totalKm",10.0).put("minutes",20.0).put("perKm",2.0).put("perHour",60.0).put("classification","REVIEW"))
            for((label,size,density) in listOf(Triple("compact","640x1280",320),Triple("phone","864x1920",320),Triple("tablet","1280x800",160))) {
                shell("wm size $size");shell("wm density $density")
                for(theme in listOf("dark","light")) {
                    context.getSharedPreferences("journey",0).edit().putString("offers",offers.toString()).commit()
                    AppAppearance.setTheme(context,theme);SessionManager(context).saveUser("cockpit@teste.invalid","synthetic-token",null);launch()
                    inst.runOnMainSync {
                        val all=views(activity!!.window.decorView);val gauges=all.filterIsInstance<CockpitGaugeView>();assertEquals(2,gauges.size)
                        val version=all.filterIsInstance<TextView>().first{it.text.toString().startsWith("Versão ")}
                        val versionRect=android.graphics.Rect();assertTrue("Version visible on $label/$theme",version.getGlobalVisibleRect(versionRect));assertEquals(version.height,versionRect.height())
                        for(gauge in gauges){val rect=android.graphics.Rect();assertTrue("Gauge visible on $label/$theme",gauge.getGlobalVisibleRect(rect));assertEquals(gauge.width,rect.width())}
                        assertTrue(all.filterIsInstance<TextView>().any{it.text.toString()=="R$ 49,04"})
                        if(label!="compact"){
                            val verdict=all.filterIsInstance<TextView>().first{it.text.toString()=="✓ BOA CORRIDA"}
                            val rect=android.graphics.Rect();assertTrue("Verdict visible without scrolling on $label/$theme",verdict.getGlobalVisibleRect(rect));assertEquals(verdict.height,rect.height())
                        }
                        assertFalse(all.filterIsInstance<TextView>().any{it.text.toString().contains("ASSINATURAS • EM BREVE")})
                        val target=all.filterIsInstance<TextView>().first{it.text.toString()=="R$ 45,00"};val count=all.filterIsInstance<TextView>().first{it.text.toString()=="2"}
                        val targetRect=android.graphics.Rect();val countRect=android.graphics.Rect();assertTrue(target.getGlobalVisibleRect(targetRect));assertTrue(count.getGlobalVisibleRect(countRect));assertTrue("Summary numbers must remain separated on $label/$theme",targetRect.right<countRect.left)
                        assertTrue("Target amount fits its column",target.paint.measureText(target.text.toString())<=target.width-target.paddingLeft-target.paddingRight+1)
                    }
                    screen("cockpit-$label-$theme.png")
                    inst.runOnMainSync{views(activity!!.window.decorView).first{it.contentDescription?.toString()=="Mostrar ofertas: 99"}.performClick()};inst.waitForIdleSync()
                    inst.runOnMainSync{assertTrue(views(activity!!.window.decorView).filterIsInstance<TextView>().any{it.text.toString()=="R$ 20,00"})}
                    close()
                }
            }
            context.getSharedPreferences("journey",0).edit().putString("offers","[]").commit();launch()
            inst.runOnMainSync{
                val all=views(activity!!.window.decorView);assertTrue(all.filterIsInstance<TextView>().any{it.text.toString()=="AGUARDANDO UMA OFERTA"})
                assertTrue(all.filterIsInstance<CockpitGaugeView>().all{it.contentDescription.toString().contains("—")})
                for(destination in listOf("Metas","Histórico","Amigos","PX","Configurações"))assertTrue(all.any{it.contentDescription?.toString()==destination&&it.isClickable})
            }
            screen("cockpit-empty.png");close()
        }finally{
            close();shell("wm size reset");shell("wm density reset")
            for((name,original)in backup){val edit=context.getSharedPreferences(name,0).edit().clear();for((key,value)in original)when(value){is String->edit.putString(key,value);is Boolean->edit.putBoolean(key,value);is Long->edit.putLong(key,value);is Int->edit.putInt(key,value);is Float->edit.putFloat(key,value)};edit.commit()}
        }
    }
}
