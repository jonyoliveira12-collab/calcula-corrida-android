package br.com.calculacorrida

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.hardware.camera2.*
import android.media.MediaRecorder
import android.os.*
import android.widget.Toast
import java.io.File

/** Explicit user session; consecutive private video segments with optional microphone audio. No boot/process restart or upload. */
class SafetyCameraService : Service() {
    companion object { @Volatile var recording=false; private set
        @Volatile var usesMicrophone=false; private set
        @Volatile internal var recordingStartedAt=0L; private set
        @Volatile internal var failureReason=""; private set
        @Volatile internal var completedSegments=0; private set
        @Volatile internal var segmentDurationForTests:Int?=null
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
    private var rotating=false
    private var generation=0L
    private var requested=false
    private var withAudio=false
    private val audioSource get()=if(Build.VERSION.SDK_INT>=30)MediaRecorder.AudioSource.CAMCORDER else MediaRecorder.AudioSource.MIC
    private val audioManager by lazy { getSystemService(android.media.AudioManager::class.java) }
    private val audioCallback=object:android.media.AudioManager.AudioRecordingCallback(){
        override fun onRecordingConfigChanged(configs:MutableList<android.media.AudioRecordingConfiguration>){checkAudioCapture(configs)}
    }
    private fun checkAudioCapture(configs:List<android.media.AudioRecordingConfiguration> = audioManager.activeRecordingConfigurations){
        if(closing||!withAudio||!started)return
        val inCall=audioManager.mode==android.media.AudioManager.MODE_IN_CALL || audioManager.mode==android.media.AudioManager.MODE_IN_COMMUNICATION
        val silenced=Build.VERSION.SDK_INT>=29 && configs.any{it.clientAudioSource==audioSource && it.isClientSilenced}
        if(inCall||silenced){phase="microphone interrupted";fail()}
    }
    override fun onBind(intent:Intent?) : IBinder? = null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="stop") { stopSelf(); return START_NOT_STICKY }
        if(intent==null){stopSelf();return START_NOT_STICKY}
        if(recorder!=null||requested) return START_NOT_STICKY
        try {
            failureReason="";completedSegments=0
            withAudio=intent.getBooleanExtra(SafetyCameraAudio.EXTRA_AUDIO,false)
            requested=true
            val manager=getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("safety_camera","Câmera de segurança",NotificationManager.IMPORTANCE_LOW))
            val stop=PendingIntent.getService(this,0,Intent(this,SafetyCameraService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
            val open=PendingIntent.getActivity(this,0,Intent(this,SafetyCameraActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
            val builder=Notification.Builder(this,"safety_camera").setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("JD • Preparando câmera").setContentText("Conferindo permissões e disponibilidade.")
                .setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null,"Parar e salvar",stop).build())
            if(Build.VERSION.SDK_INT>=31)builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            // Honor startForegroundService even when a race invalidated the UI
            // checks. No camera/microphone is opened during this short preflight.
            val preparing=builder.build()
            if(Build.VERSION.SDK_INT>=34)startForeground(741,preparing,ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            else if(Build.VERSION.SDK_INT>=29)startForeground(741,preparing,0)
            else startForeground(741,preparing)
            phase="audio permission"
            if(withAudio){
                check(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED){"Microphone permission required"}
                if(PxService.status.value.active){phase="PX microphone conflict";error("PX microphone in use")}
                if(audioManager.mode==android.media.AudioManager.MODE_IN_CALL || audioManager.mode==android.media.AudioManager.MODE_IN_COMMUNICATION){phase="microphone interrupted";error("Communication microphone in use")}
            }
            phase="camera permission"
            check(checkSelfPermission(android.Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED){"Camera permission required"}
            phase="notifications"
            check(manager.areNotificationsEnabled() && manager.getNotificationChannel("safety_camera")?.importance!=NotificationManager.IMPORTANCE_NONE){"Visible camera notification required"}
            usesMicrophone=withAudio
            val notification=builder.setContentTitle("JD • Câmera de segurança ativa")
                .setContentText(if(withAudio)"Vídeo com áudio. Toque em Parar para salvar." else "Vídeo sem áudio. Toque em Parar para salvar.").build()
            if(Build.VERSION.SDK_INT>=29) startForeground(741,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or (if(withAudio)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)) else startForeground(741,notification)
            wakeLock=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"JHONDRIVER:SafetyCamera").apply{
                setReferenceCounted(false);acquire(16*60*1000L)
            }
            if(withAudio)audioManager.registerAudioRecordingCallback(audioCallback,handler)
            openCamera()
        } catch (error: Exception) { fail(error) }
        return START_NOT_STICKY
    }
    @Suppress("MissingPermission", "DEPRECATION")
    private fun openCamera() {
        val epoch=++generation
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
        if(withAudio){
            r.setAudioSource(audioSource)
            // Do not let a background camera take priority over another app's
            // visible recording UI. Android's camera/microphone indicators remain on.
            if(Build.VERSION.SDK_INT>=30)r.setPrivacySensitive(false)
        }
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setOutputFile(file!!.absolutePath)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        if(withAudio){r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioEncodingBitRate(96_000);r.setAudioSamplingRate(44100);r.setAudioChannels(1)}
        r.setVideoSize(size.width,size.height)
        r.setVideoEncodingBitRate(2_000_000)
        r.setVideoFrameRate(24)
        r.setOrientationHint((sensor+rotation)%360)
        r.setMaxDuration((segmentDurationForTests?:15*60*1000).coerceIn(1000,15*60*1000))
        r.setMaxFileSize(500L*1024*1024)
        r.setOnInfoListener { _,what,_ -> if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED || what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) if(epoch==generation&&!closing)rotateSegment() }
        r.setOnErrorListener { _,_,_ -> if(epoch==generation&&!closing)fail() }
        phase="recorder preparation"
        r.prepare()
        phase="camera opening"
        val listener=object:CameraDevice.StateCallback() {
            override fun onOpened(device:CameraDevice) {
                if(closing||epoch!=generation) { device.close(); return }
                camera=device
                phase="capture session"
                try { device.createCaptureSession(listOf(r.surface),object:CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s:CameraCaptureSession) {
                        if(closing||epoch!=generation) { s.close(); return }
                        session=s
                        try {
                            val request=device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply { addTarget(r.surface) }.build()
                            s.setRepeatingRequest(request,null,handler)
                            phase="recorder start"
                            r.start(); recordingStartedAt=SystemClock.elapsedRealtime(); started=true; recording=true;rotating=false
                            if(withAudio)handler.postDelayed({checkAudioCapture()},500)
                            wakeLock?.acquire(16*60*1000L)
                        } catch (error:Exception) { fail(error) }
                    }
                    override fun onConfigureFailed(s:CameraCaptureSession) { if(epoch==generation&&!closing)fail() }
                    override fun onClosed(s:CameraCaptureSession) {
                        if(rotating&&!closing&&session===s){
                            session=null
                            continueRotation()
                        }
                    }
                },handler) } catch (error:Exception) { fail(error) }
            }
            override fun onDisconnected(device:CameraDevice) { device.close(); if(!closing&&(camera===device||epoch==generation))fail() }
            override fun onError(device:CameraDevice,error:Int) { device.close(); if(!closing&&(camera===device||epoch==generation))fail() }
        }
        val existing=camera
        if(existing!=null)listener.onOpened(existing)else manager.openCamera(id,listener,handler)
    }
    private fun fail(error:Throwable?=null) {
        if(closing) return
        rotating=false
        failureReason=phase+": "+(error?.javaClass?.simpleName?:"camera callback interrupted")
        android.util.Log.e("JDSafetyCamera",failureReason)
        Toast.makeText(this,if(phase=="microphone interrupted")"O microfone está em uso ou foi interrompido. A gravação com áudio foi encerrada; confira os vídeos salvos." else if(phase=="audio permission"||phase=="PX microphone conflict")"O áudio não iniciou. Autorize o microfone e saia do PX para gravar com som." else if(phase=="camera permission")"Autorize a câmera para iniciar a gravação." else if(phase=="notifications")"Ative as notificações da câmera do JD para gravar com aviso visível." else if(phase=="free storage")"Gravação encerrada: espaço insuficiente. Os vídeos anteriores foram preservados."else"A câmera foi interrompida ou está indisponível. Confira os vídeos salvos antes de iniciar novamente.",Toast.LENGTH_LONG).show()
        stopSelf()
    }
    private fun saveSegment(keepCamera:Boolean=false):Boolean {
        generation++
        runCatching { session?.stopRepeating() };runCatching { session?.close() };session=null
        val valid=started&&runCatching { recorder?.stop(); true }.getOrDefault(false)
        if(!keepCamera){val device=camera;camera=null;runCatching { device?.close() }}
        runCatching { recorder?.release() };recorder=null
        if(!valid)file?.delete()else completedSegments++
        file=null;started=false
        return valid
    }
    private fun rotateSegment(){
        if(closing||rotating||!started)return
        rotating=true;phase="saving segment"
        // Drain the old session before reconfiguring its output. Reconfiguring
        // immediately after abortCaptures races capture-error callbacks on legacy Camera2.
        val previous=session
        if(previous==null){continueRotation();return}
        try{previous.stopRepeating();previous.close()}catch(error:Exception){fail(error)}
    }
    private fun continueRotation(){
        if(closing||!rotating)return
        if(!saveSegment(keepCamera=true)){fail();return}
        // Keep the device and visible notification alive while replacing the recorder surface.
        try{openCamera()}catch(error:Exception){fail(error)}
    }
    override fun onDestroy() {
        closing=true;recording=false;recordingStartedAt=0L;handler.removeCallbacksAndMessages(null)
        val saved=saveSegment()
        runCatching{audioManager.unregisterAudioRecordingCallback(audioCallback)}
        usesMicrophone=false
        if(saved)Toast.makeText(this,"Vídeo salvo no armazenamento privado do JD.",Toast.LENGTH_LONG).show()
        runCatching{wakeLock?.let{if(it.isHeld)it.release()}};wakeLock=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
