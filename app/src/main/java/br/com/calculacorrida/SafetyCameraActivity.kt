package br.com.calculacorrida

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.*
import java.io.File
import androidx.core.content.FileProvider

/** Visible, user-initiated entry point required before starting a camera foreground service. */
class SafetyCameraActivity : Activity() {
    private val handler=android.os.Handler(android.os.Looper.getMainLooper())
    private var waiting=false
    override fun onCreate(state: Bundle?) {
        AppAppearance.apply(this)
        super.onCreate(state)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32,48,32,32) }
        layout.addView(TextView(this).apply { text="Câmera de segurança"; textSize=24f })
        layout.addView(TextView(this).apply { text="Vídeo sem áudio, salvo apenas neste aparelho. A notificação e o indicador de câmera permanecem visíveis. Avise outras pessoas caso apareçam na gravação. Cada vídeo tem limite de 15 minutos ou 500 MB; depois é necessário iniciar outro." })
        layout.addView(Button(this).apply {
            text=if(SafetyCameraService.recording) "Parar e salvar vídeo" else "Iniciar gravação"
            setOnClickListener {
                if(SafetyCameraService.recording) { stopService(Intent(this@SafetyCameraActivity,SafetyCameraService::class.java)); finish() }
                else {
                    val required=mutableListOf(Manifest.permission.CAMERA)
                    if(android.os.Build.VERSION.SDK_INT>=33) required.add(Manifest.permission.POST_NOTIFICATIONS)
                    val missing=required.filter { checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED }
                    if(missing.isNotEmpty()) requestPermissions(missing.toTypedArray(),71) else begin()
                }
            }
        })
        layout.addView(Button(this).apply { text="Fechar"; setOnClickListener { finish() } })
        layout.addView(TextView(this).apply { text="Vídeos salvos — toque para abrir ou excluir"; textSize=18f })
        File(filesDir,"safety-videos").listFiles()?.filter { it.extension=="mp4" && it.length()>0 }?.sortedByDescending { it.lastModified() }?.forEach { file ->
            layout.addView(Button(this).apply {
                text=java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale("pt","BR")).format(java.util.Date(file.lastModified()))+" • "+(file.length()/1024/1024)+" MB"
                setOnClickListener {
                    android.app.AlertDialog.Builder(this@SafetyCameraActivity).setTitle("Vídeo de segurança")
                        .setItems(arrayOf("Assistir", "Compartilhar", "Excluir")) { _, action ->
                            if(SafetyCameraService.recording) Toast.makeText(this@SafetyCameraActivity,"Pare a gravação antes de abrir os vídeos.",Toast.LENGTH_LONG).show()
                            else if(action==2) android.app.AlertDialog.Builder(this@SafetyCameraActivity).setMessage("Excluir este vídeo permanentemente?")
                                .setPositiveButton("Excluir") { _,_ -> if(file.delete()) recreate() }.setNegativeButton("Cancelar",null).show()
                            else {
                                val uri=FileProvider.getUriForFile(this@SafetyCameraActivity,packageName+".safety-videos",file)
                                val intent=if(action==0) Intent(Intent.ACTION_VIEW).setDataAndType(uri,"video/mp4")
                                    else Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM,uri)
                                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                try { startActivity(Intent.createChooser(intent,"Vídeo de segurança")) }
                                catch (_:Exception) { Toast.makeText(this@SafetyCameraActivity,"Nenhum aplicativo compatível disponível.",Toast.LENGTH_LONG).show() }
                            }
                        }.setNegativeButton("Cancelar",null).show()
                }
            })
        }
        setContentView(ScrollView(this).apply { addView(layout) })
    }
    private fun begin() {
        if(waiting) return
        if(!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) {
            Toast.makeText(this,"Ative as notificações do JD nos ajustes do Android para iniciar a gravação com aviso visível.",Toast.LENGTH_LONG).show()
            return
        }
        try {
            waiting=true
            startForegroundService(Intent(this,SafetyCameraService::class.java))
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
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if(waiting && !SafetyCameraService.recording) stopService(Intent(this,SafetyCameraService::class.java))
        super.onDestroy()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==71 && results.isNotEmpty() && results.all { it==PackageManager.PERMISSION_GRANTED }) begin()
        else if(code==71) Toast.makeText(this,"A gravação precisa de câmera e notificações autorizadas.",Toast.LENGTH_LONG).show()
    }
}
