package br.com.calculacorrida

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.Gravity
import android.widget.*

/** A visible, transient start sheet satisfies Android's while-in-use camera permission rules. */
class SafetyCameraStartActivity:Activity() {
    private val handler=Handler(Looper.getMainLooper())
    private var resumed=false
    private var asked=false
    private var initiated=false
    private var completed=false
    private var requestedAudio=false
    private fun dp(n:Int)=(resources.displayMetrics.density*n).toInt()
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        requestedAudio=state?.getBoolean(SafetyCameraAudio.EXTRA_AUDIO)?:SafetyCameraAudio.enabled(this)
        val p=AppAppearance.palette(this)
        window.setBackgroundDrawable(GradientDrawable().apply{setColor(p.panel);cornerRadius=dp(24).toFloat();setStroke(dp(1),p.border)})
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(24),dp(24),dp(24),dp(20))}
        body.addView(TextView(this).apply{text="Iniciando câmera pela JD";textSize=20f;typeface=Typeface.DEFAULT_BOLD;setTextColor(p.text);gravity=Gravity.CENTER})
        body.addView(ProgressBar(this).apply{indeterminateTintList=android.content.res.ColorStateList.valueOf(p.gold)},LinearLayout.LayoutParams(dp(36),dp(36)).apply{topMargin=dp(18);bottomMargin=dp(18)})
        body.addView(TextView(this).apply{text="Você volta ao seu aplicativo assim que a gravação começar. O aviso do Android permanece visível.";textSize=13f;setTextColor(p.muted);gravity=Gravity.CENTER})
        body.addView(Button(this).apply{text="Cancelar";isAllCaps=false;setTextColor(p.gold);setOnClickListener{finish()}},LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(12)})
        setContentView(body);setFinishOnTouchOutside(false)
    }
    override fun onResume(){super.onResume();resumed=true;window.setLayout(minOf(dp(360),resources.displayMetrics.widthPixels-dp(40)),-2);handler.post{startWhenVisible()}}
    override fun onPause(){resumed=false;super.onPause()}
    override fun onWindowFocusChanged(focus:Boolean){super.onWindowFocusChanged(focus);if(focus)handler.post{startWhenVisible()}}
    private fun startWhenVisible() {
        if(!resumed||!hasWindowFocus()||isFinishing||initiated)return
        if(SafetyCameraService.recording){completed=true;finish();return}
        if(requestedAudio&&PxService.status.value.active){Toast.makeText(this,SafetyCameraAudio.PX_CONFLICT,Toast.LENGTH_LONG).show();finish();return}
        val permissions=mutableListOf(Manifest.permission.CAMERA)
        if(requestedAudio)permissions.add(Manifest.permission.RECORD_AUDIO)
        if(Build.VERSION.SDK_INT>=33)permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing=permissions.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isNotEmpty()){
            if(!asked){asked=true;requestPermissions(missing.toTypedArray(),72)}
            return
        }
        if(!getSystemService(NotificationManager::class.java).areNotificationsEnabled()){
            Toast.makeText(this,"Ative as notificações do JD para gravar com aviso visível.",Toast.LENGTH_LONG).show();finish();return
        }
        try {
            initiated=true
            startForegroundService(Intent(this,SafetyCameraService::class.java).putExtra(SafetyCameraAudio.EXTRA_AUDIO,requestedAudio))
            val deadline=SystemClock.elapsedRealtime()+15000
            handler.post(object:Runnable{override fun run(){
                if(SafetyCameraService.recording){completed=true;finish()}
                else if(SystemClock.elapsedRealtime()>=deadline){Toast.makeText(this@SafetyCameraStartActivity,"A câmera não iniciou. Confira permissões e espaço livre.",Toast.LENGTH_LONG).show();finish()}
                else handler.postDelayed(this,100)
            }})
        }catch(_:Exception){Toast.makeText(this,"Não foi possível iniciar a câmera.",Toast.LENGTH_LONG).show();finish()}
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==72){if(results.isEmpty()||results.any{it!=PackageManager.PERMISSION_GRANTED}){Toast.makeText(this,"Autorize câmera, notificações e, se ativado, microfone para gravar.",Toast.LENGTH_LONG).show();finish()}else handler.post{startWhenVisible()}}
    }
    override fun onSaveInstanceState(out:Bundle){out.putBoolean(SafetyCameraAudio.EXTRA_AUDIO,requestedAudio);super.onSaveInstanceState(out)}
    override fun onDestroy(){handler.removeCallbacksAndMessages(null);if(initiated&&!completed)stopService(Intent(this,SafetyCameraService::class.java));super.onDestroy()}
}
