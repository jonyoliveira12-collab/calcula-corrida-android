package br.com.calculacorrida

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import androidx.core.content.FileProvider

/** Visible, user-initiated entry point required before starting a camera foreground service. */
class SafetyCameraActivity : Activity() {
    private val handler=android.os.Handler(android.os.Looper.getMainLooper())
    private var waiting=false
    private var requestedAudio=false
    private var renderedRecording=false
    private val colors by lazy { AppAppearance.palette(this) }
    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
    private fun text(value:String,size:Int,color:Int=colors.text,bold:Boolean=false)=TextView(this).apply {
        text=value; textSize=size.toFloat();setTextColor(color)
        typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
        setLineSpacing(dp(3).toFloat(),1f)
    }
    private fun space(parent:LinearLayout,height:Int) { parent.addView(View(this),LinearLayout.LayoutParams(1,dp(height))) }
    private fun panel()=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL;setPadding(dp(22),dp(22),dp(22),dp(22))
        background=DriverPremium.surface(this@SafetyCameraActivity);elevation=dp(2).toFloat()
    }
    private fun button(value:String,primary:Boolean=false,click:()->Unit)=Button(this).apply {
        text=value;isAllCaps=false;textSize=15f;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        setTextColor(if(primary)Color.rgb(25,24,19) else colors.text)
        backgroundTintList=null
        background=if(primary) GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(255,229,159),Color.rgb(215,165,58))).apply{cornerRadius=dp(16).toFloat()}
            else DriverPremium.surface(this@SafetyCameraActivity)
        minHeight=dp(54);setPadding(dp(18),dp(12),dp(18),dp(12))
        stateListAnimator=null;setOnClickListener{click()}
    }
    override fun onCreate(state: Bundle?) {
        AppAppearance.apply(this);super.onCreate(state);AppAppearance.styleWindow(this)
        requestedAudio=state?.getBoolean(SafetyCameraAudio.EXTRA_AUDIO)?:SafetyCameraAudio.enabled(this)
        renderedRecording=SafetyCameraService.recording
        val outer=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setBackgroundColor(colors.background);setPadding(dp(20),dp(12),dp(20),dp(28)) }
        val page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        outer.gravity=Gravity.CENTER_HORIZONTAL
        outer.addView(page,LinearLayout.LayoutParams(-1,-2).apply { if(resources.configuration.screenWidthDp>1120)width=dp(1080) })
        val header=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        header.addView(button("‹ Voltar"){finish()},LinearLayout.LayoutParams(dp(102),dp(48)))
        header.addView(text("JD  /  SEGURANÇA",11,colors.gold,true).apply{gravity=Gravity.END;letterSpacing=.12f},LinearLayout.LayoutParams(0,-2,1f))
        page.addView(header);space(page,24)
        page.addView(text("Sua segurança.\nSeu controle.",32,colors.text,true))
        space(page,8);page.addView(text("Câmera de segurança",16,colors.muted));space(page,24)
        val body=LinearLayout(this).apply { orientation=if(resources.configuration.screenWidthDp>=700)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL;gravity=Gravity.TOP }
        val controls=panel()
        val badge=text(if(SafetyCameraService.recording)"●  GRAVANDO" else "●  PRONTA PARA GRAVAR",10,if(SafetyCameraService.recording)colors.red else colors.green,true).apply { letterSpacing=.1f;gravity=Gravity.CENTER }
        controls.addView(badge);space(controls,18)
        controls.addView(SafetyLensView(this),LinearLayout.LayoutParams(dp(140),dp(140)).apply{gravity=Gravity.CENTER_HORIZONTAL})
        space(controls,18)
        controls.addView(text(if(SafetyCameraService.recording)"Gravação em andamento" else "Proteção no seu percurso",21,colors.text,true).apply{gravity=Gravity.CENTER})
        space(controls,8)
        val recordingMode=text(if(SafetyCameraService.usesMicrophone || (!SafetyCameraService.recording && SafetyCameraAudio.enabled(this)))"Vídeo com áudio, salvo somente neste aparelho." else "Vídeo sem áudio, salvo somente neste aparelho.",13,colors.muted).apply{gravity=Gravity.CENTER}
        controls.addView(recordingMode)
        space(controls,16)
        controls.addView(Switch(this).apply {
            text="Gravar áudio do ambiente";textSize=15f;setTextColor(colors.text)
            isChecked=if(SafetyCameraService.recording)SafetyCameraService.usesMicrophone else SafetyCameraAudio.enabled(this@SafetyCameraActivity)
            isEnabled=!SafetyCameraService.recording
            setOnCheckedChangeListener{_,enabled->
                SafetyCameraAudio.setEnabled(this@SafetyCameraActivity,enabled)
                recordingMode.text=if(enabled)"Vídeo com áudio, salvo somente neste aparelho." else "Vídeo sem áudio, salvo somente neste aparelho."
            }
        },LinearLayout.LayoutParams(-1,dp(52)))
        controls.addView(text("Com áudio, o microfone fica reservado para a câmera. Para usar o PX, grave sem áudio. A opção vale para a próxima gravação.",12,colors.muted))
        space(controls,24)
        controls.addView(button(if(renderedRecording)"Parar e salvar vídeo" else "Iniciar gravação",true) {
            // Keep the action consistent with its label if capture ended in
            // the background. A stale STOP control must never start a new clip.
            if(renderedRecording) { stopService(Intent(this,SafetyCameraService::class.java));finish() }
            else {
                if(SafetyCameraService.recording){finish();return@button}
                requestedAudio=SafetyCameraAudio.enabled(this)
                if(requestedAudio&&PxService.status.value.active){Toast.makeText(this,SafetyCameraAudio.PX_CONFLICT,Toast.LENGTH_LONG).show();return@button}
                val required=mutableListOf(Manifest.permission.CAMERA)
                if(requestedAudio)required.add(Manifest.permission.RECORD_AUDIO)
                if(android.os.Build.VERSION.SDK_INT>=33)required.add(Manifest.permission.POST_NOTIFICATIONS)
                val missing=required.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
                if(missing.isNotEmpty())requestPermissions(missing.toTypedArray(),71) else begin()
            }
        },LinearLayout.LayoutParams(-1,dp(56)))
        space(controls,16)
        val limits=LinearLayout(this).apply{gravity=Gravity.CENTER}
        listOf("15 min por arquivo","Continua automaticamente").forEach{value->limits.addView(text(value,11,colors.gold).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,-2,1f))}
        controls.addView(limits);space(controls,20)
        controls.addView(View(this).apply{setBackgroundColor(colors.border)},LinearLayout.LayoutParams(-1,dp(1)));space(controls,14)
        controls.addView(text("GRAVAÇÃO TRANSPARENTE",10,colors.gold,true).apply{letterSpacing=.08f})
        space(controls,6);controls.addView(text("A notificação e os indicadores de câmera e, quando ativado, microfone ficam visíveis. Avise outras pessoas se aparecerem no vídeo.",12,colors.muted))
        val gallery=panel()
        val files=File(filesDir,"safety-videos").listFiles().orEmpty().filter{it.extension=="mp4"&&it.length()>0}.sortedByDescending{it.lastModified()}
        gallery.addView(text("Seus vídeos",22,colors.text,true));space(gallery,6)
        gallery.addView(text(if(files.isEmpty())"Tudo organizado, só para você." else "${files.size} gravação(ões) neste aparelho",13,colors.muted));space(gallery,24)
        if(files.isEmpty()) {
            gallery.addView(SafetyLensView(this),LinearLayout.LayoutParams(dp(64),dp(64)).apply{gravity=Gravity.CENTER_HORIZONTAL})
            space(gallery,16);gallery.addView(text("Seu próximo registro fica aqui",16,colors.text,true).apply{gravity=Gravity.CENTER})
            space(gallery,8);gallery.addView(text("Depois de parar a gravação, você poderá assistir, compartilhar ou excluir o vídeo.",13,colors.muted).apply{gravity=Gravity.CENTER})
            space(gallery,24)
        }
        files.forEach{file->
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(14),dp(14),dp(14),dp(14));background=DriverPremium.surface(this@SafetyCameraActivity);isClickable=true;isFocusable=true;contentDescription="Abrir opções do vídeo de "+java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale("pt","BR")).format(java.util.Date(file.lastModified()))}
            row.addView(text("▷",28,colors.gold),LinearLayout.LayoutParams(dp(42),-2))
            val info=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
            info.addView(text(java.text.SimpleDateFormat("dd MMM • HH:mm",java.util.Locale("pt","BR")).format(java.util.Date(file.lastModified())),15,colors.text,true))
            info.addView(text("Vídeo privado • ${file.length()/1024/1024} MB",11,colors.muted))
            row.addView(info,LinearLayout.LayoutParams(0,-2,1f));row.addView(text("⋮",25,colors.muted))
            row.setOnClickListener{videoActions(file)}
            gallery.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        }
        gallery.addView(text("Arquivos privados • Sem envio automático",11,colors.gold).apply{gravity=Gravity.CENTER})
        val wide=resources.configuration.screenWidthDp>=700
        body.addView(controls,if(wide)LinearLayout.LayoutParams(0,-2,1f).apply{rightMargin=dp(18)}else LinearLayout.LayoutParams(-1,-2))
        body.addView(gallery,if(wide)LinearLayout.LayoutParams(0,-2,1f)else LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(18)})
        page.addView(body)
        setContentView(ScrollView(this).apply{isFillViewport=true;addView(outer)})
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(outer){view,insets->
            val bars=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            view.setPadding(dp(20)+bars.left,dp(12)+bars.top,dp(20)+bars.right,dp(28)+bars.bottom);insets
        }
    }
    override fun onResume(){
        super.onResume()
        if(!waiting && renderedRecording!=SafetyCameraService.recording)recreate()
    }
    private fun videoActions(file:File) {
        android.app.AlertDialog.Builder(this).setTitle("Vídeo de segurança")
            .setItems(arrayOf("Assistir","Compartilhar","Excluir")){_,action->
                if(SafetyCameraService.recording)Toast.makeText(this,"Pare a gravação antes de abrir os vídeos.",Toast.LENGTH_LONG).show()
                else if(action==2)android.app.AlertDialog.Builder(this).setMessage("Excluir este vídeo permanentemente?")
                    .setPositiveButton("Excluir"){_,_->if(file.delete())recreate()}.setNegativeButton("Cancelar",null).show()
                else {
                    val uri=FileProvider.getUriForFile(this,packageName+".safety-videos",file)
                    val intent=if(action==0)Intent(Intent.ACTION_VIEW).setDataAndType(uri,"video/mp4") else Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM,uri)
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try{startActivity(Intent.createChooser(intent,"Vídeo de segurança"))}catch(_:Exception){Toast.makeText(this,"Nenhum aplicativo compatível disponível.",Toast.LENGTH_LONG).show()}
                }
            }.setNegativeButton("Cancelar",null).show()
    }
    private fun begin() {
        if(waiting) return
        if(!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) {
            Toast.makeText(this,"Ative as notificações do JD nos ajustes do Android para iniciar a gravação com aviso visível.",Toast.LENGTH_LONG).show()
            return
        }
        try {
            waiting=true
            startForegroundService(Intent(this,SafetyCameraService::class.java).putExtra(SafetyCameraAudio.EXTRA_AUDIO,requestedAudio))
            val deadline=android.os.SystemClock.elapsedRealtime()+15000
            handler.post(object:Runnable {
                override fun run() {
                    if(SafetyCameraService.recording) { waiting=false; finish() }
                    else if(android.os.SystemClock.elapsedRealtime()>=deadline) {
                        waiting=false
                        stopService(Intent(this@SafetyCameraActivity,SafetyCameraService::class.java))
                        Toast.makeText(this@SafetyCameraActivity,"A câmera não iniciou. Confira as permissões e tente novamente.",Toast.LENGTH_LONG).show()
                    } else handler.postDelayed(this,100)
                }
            })
        }
        catch (_: Exception) { waiting=false; Toast.makeText(this,"Não foi possível iniciar a câmera. Tente novamente com o aplicativo aberto.",Toast.LENGTH_LONG).show() }
    }
    override fun onSaveInstanceState(out:Bundle){out.putBoolean(SafetyCameraAudio.EXTRA_AUDIO,requestedAudio);super.onSaveInstanceState(out)}
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if(waiting && !SafetyCameraService.recording) stopService(Intent(this,SafetyCameraService::class.java))
        super.onDestroy()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==71 && results.isNotEmpty() && results.all { it==PackageManager.PERMISSION_GRANTED }) begin()
        else if(code==71) Toast.makeText(this,"Autorize câmera, notificações e, se ativado, microfone para gravar.",Toast.LENGTH_LONG).show()
    }
}
