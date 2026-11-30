package br.com.calculacorrida

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.hardware.camera2.*
import android.media.MediaRecorder
import android.os.*
import android.widget.Toast
import java.io.File

/** No audio source, network upload, boot receiver or automatic restart. */
class SafetyCameraService : Service() {
    companion object { @Volatile var recording=false; private set
        @Volatile internal var recordingStartedAt=0L; private set
        @Volatile internal var failureReason=""; private set
    }
    private var wakeLock:PowerManager.WakeLock?=null
    private var phase="starting"
    private val handler=Handler(Looper.getMainLooper())
    private var camera:CameraDevice?=null
    private var session:CameraCaptureSession?=null
    private var recorder:MediaRecorder?=null
    private var file:File?=null
    private var started=false
    private var closing=false
    override fun onBind(intent:Intent?) : IBinder? = null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="stop") { stopSelf(); return START_NOT_STICKY }
        if(recorder!=null) return START_NOT_STICKY
        try {
            failureReason=""
            val manager=getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("safety_camera","Câmera de segurança",NotificationManager.IMPORTANCE_LOW))
            val stop=PendingIntent.getService(this,0,Intent(this,SafetyCameraService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
            val open=PendingIntent.getActivity(this,0,Intent(this,SafetyCameraActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
            val builder=Notification.Builder(this,"safety_camera").setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("JD • Câmera de segurança ativa").setContentText("Vídeo sem áudio. Toque em Parar para salvar.")
                .setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null,"Parar e salvar",stop).build())
            if(Build.VERSION.SDK_INT>=31)builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            val notification=builder.build()
            if(Build.VERSION.SDK_INT>=29) startForeground(741,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA) else startForeground(741,notification)
            wakeLock=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"JHONDRIVER:SafetyCamera").apply{
                setReferenceCounted(false);acquire(16*60*1000L)
            }
            openCamera()
        } catch (error: Exception) { fail(error) }
        return START_NOT_STICKY
    }
    @Suppress("MissingPermission", "DEPRECATION")
    private fun openCamera() {
        phase="free storage"
        check(android.os.StatFs(filesDir.absolutePath).availableBytes > 550L*1024*1024) { "Insufficient storage" }
        phase="front camera selection"
        val manager=getSystemService(CameraManager::class.java)
        val id=manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING)==CameraCharacteristics.LENS_FACING_FRONT }
            ?: throw IllegalStateException("No front camera")
        val sizes=manager.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(MediaRecorder::class.java).orEmpty()
        val size=sizes.filter { it.width<=1280 && it.height<=720 }.maxByOrNull { it.width*it.height } ?: throw IllegalStateException("No supported video size")
        val rotation=when(getSystemService(android.view.WindowManager::class.java).defaultDisplay.rotation) { android.view.Surface.ROTATION_90->90; android.view.Surface.ROTATION_180->180; android.view.Surface.ROTATION_270->270; else->0 }
        val sensor=manager.getCameraCharacteristics(id).get(CameraCharacteristics.SENSOR_ORIENTATION)?:0
        file=File(filesDir,"safety-videos").apply { mkdirs() }.let { File(it,"JD-${System.currentTimeMillis()}.mp4") }
        val r=if(Build.VERSION.SDK_INT>=31) MediaRecorder(this) else MediaRecorder()
        recorder=r
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setOutputFile(file!!.absolutePath)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setVideoSize(size.width,size.height)
        r.setVideoEncodingBitRate(2_000_000)
        r.setVideoFrameRate(24)
        r.setOrientationHint((sensor+rotation)%360)
        r.setMaxDuration(15*60*1000)
        r.setMaxFileSize(500L*1024*1024)
        r.setOnInfoListener { _,what,_ -> if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED || what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) stopSelf() }
        r.setOnErrorListener { _,_,_ -> fail() }
        phase="recorder preparation"
        r.prepare()
        phase="camera opening"
        manager.openCamera(id,object:CameraDevice.StateCallback() {
            override fun onOpened(device:CameraDevice) {
                if(closing) { device.close(); return }
                camera=device
                phase="capture session"
                try { device.createCaptureSession(listOf(r.surface),object:CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s:CameraCaptureSession) {
                        if(closing) { s.close(); return }
                        session=s
                        try {
                            val request=device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply { addTarget(r.surface) }.build()
                            s.setRepeatingRequest(request,null,handler)
                            phase="recorder start"
                            r.start(); recordingStartedAt=SystemClock.elapsedRealtime(); started=true; recording=true
                        } catch (error:Exception) { fail(error) }
                    }
                    override fun onConfigureFailed(s:CameraCaptureSession) { fail() }
                },handler) } catch (error:Exception) { fail(error) }
            }
            override fun onDisconnected(device:CameraDevice) { device.close(); fail() }
            override fun onError(device:CameraDevice,error:Int) { device.close(); fail() }
        },handler)
    }
    private fun fail(error:Throwable?=null) {
        if(closing) return
        failureReason=phase+": "+(error?.javaClass?.simpleName?:"camera callback interrupted")
        android.util.Log.e("JDSafetyCamera",failureReason)
        Toast.makeText(this,"A câmera foi interrompida ou está indisponível. Confira os vídeos salvos antes de iniciar novamente.",Toast.LENGTH_LONG).show()
        stopSelf()
    }
    override fun onDestroy() {
        closing=true; recording=false; recordingStartedAt=0L
        runCatching { session?.stopRepeating() }; runCatching { session?.close() }
        var valid=false
        if(started) valid=runCatching { recorder?.stop(); true }.getOrDefault(false)
        runCatching { camera?.close() }; runCatching { recorder?.release() }
        val saved=file
        if(!valid) saved?.delete()
        else Toast.makeText(this,"Vídeo salvo no armazenamento privado do JD.",Toast.LENGTH_LONG).show()
        runCatching{wakeLock?.let{if(it.isHeld)it.release()}};wakeLock=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
