package br.com.calculacorrida

import android.content.Context
import android.media.*
import android.os.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Radio messages: explicit capture only; encrypted-in-transit private storage, ordered playback. */
internal class PxRecordedVoice(private val context:Context,private val scope:CoroutineScope,private val channel:String,private val event:(String,String)->Unit):PxVoice {
    private val gateway=PxHistoryDependencies.create(context)
    private val account=PxClient.identity(SessionManager(context).getAccessToken())!!.substringBefore(":")
    private val outbox=PxOutbox(context,account)
    private var recorder:MediaRecorder?=null
    private var file:File?=null
    private var nonce=""
    private var reserve:Deferred<JSONObject>?=null
    private var recordingAt=0L
    private var gain=PxVolume.get(context)
    private var muted=false
    private var closed=false
    private var worker:Job?=null
    private var player:MediaPlayer?=null
    private val audio=context.getSystemService(Context.AUDIO_SERVICE)as AudioManager
    private val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener({change->event(if(change==AudioManager.AUDIOFOCUS_GAIN)"focus-gained"else"focus-lost","")},Handler(Looper.getMainLooper())).build()
    private val callback=object:AudioManager.AudioRecordingCallback(){override fun onRecordingConfigChanged(configs:MutableList<AudioRecordingConfiguration>){if(Build.VERSION.SDK_INT>=29&&recorder!=null&&configs.any{it.isClientSilenced})event("capture-interrupted","")}}
    override val mayPublish get()=!closed
    override fun resumeAudio(){event(if(audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED)"focus-gained"else"focus-lost","")}
    override suspend fun connect(url:String,token:String){
        audio.registerAudioRecordingCallback(callback,Handler(Looper.getMainLooper()));resumeAudio()
        var cursor=withContext(Dispatchers.IO){gateway.call("history",JSONObject().put("channel",channel).put("limit",1)).optLong("tip")}
        worker=scope.launch{while(isActive&&!closed){try {
            for((entry,data)in withContext(Dispatchers.IO){outbox.pending(channel)}) {
                if(recorder!=null)break
                withContext(Dispatchers.IO){try{val clip=entry.optString("clip").takeIf{it.isNotBlank()}?:gateway.call("reserve",JSONObject().put("channel",channel).put("nonce",entry.getString("nonce"))).getString("id");outbox.save(channel,entry.getString("nonce"),clip,data);gateway.upload(channel,clip,data.readBytes());outbox.done(data)}catch(e:Exception){if(e !is PxAccessException&&e.message.orEmpty().contains("expirad",true))outbox.save(channel,UUID.randomUUID().toString(),null,data);throw e}}
                event("message-status","Áudio enviado e salvo")
            }
            val result=withContext(Dispatchers.IO){gateway.call("poll",JSONObject().put("channel",channel).put("after",cursor))}
            if(!result.optBoolean("enabled")){event("disconnected","");return@launch}
            val clips=result.optJSONArray("clips")
            if(clips!=null)for(i in 0 until clips.length()){
                val clip=clips.getJSONObject(i);if(recorder!=null||muted)break
                if(clip.optString("owner")!=account){play(clip);if(!isActive||closed)break}
                cursor=clip.getLong("sequence")
            }
        }catch(e:Exception){if(e is CancellationException)throw e;if(e is PxAccessException){event("access-denied",e.message.orEmpty());return@launch};event("message-status",if(outbox.pending(channel).isNotEmpty())"Áudio pendente • tentando enviar novamente"else"Reconectando as mensagens…")};delay(1800)}}
    }
    override suspend fun microphone(enabled:Boolean):Boolean {
        if(!enabled){finishCapture();return true}
        if(closed||recorder!=null)return false
        if(audio.activeRecordingConfigurations.isNotEmpty())error("Microfone em uso por outro aplicativo.")
        if(outbox.pending(channel).size>=50)error("Há muitos áudios pendentes. Aguarde o envio antes de gravar outro.")
        runCatching{player?.pause()};nonce=UUID.randomUUID().toString();val target=outbox.audio(nonce);file=target
        val capture=if(Build.VERSION.SDK_INT>=31)MediaRecorder(context)else MediaRecorder()
        try{capture.setAudioSource(MediaRecorder.AudioSource.MIC);capture.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);capture.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);capture.setAudioSamplingRate(44100);capture.setAudioEncodingBitRate(64000);capture.setMaxDuration(60000);capture.setMaxFileSize(1000000);capture.setOutputFile(target.absolutePath)
            capture.setOnInfoListener{_,what,_->if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED||what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)PxService.release()}
            capture.prepare();capture.start();recorder=capture;recordingAt=SystemClock.elapsedRealtime()
            val id=nonce;reserve=scope.async(Dispatchers.IO){gateway.call("reserve",JSONObject().put("channel",channel).put("nonce",id))}
            event("message-status","Gravando • será enviado ao terminar");return true
        }catch(e:Exception){capture.release();target.delete();file=null;throw e}
    }
    private fun finishCapture(){
        val capture=recorder?:return;recorder=null
        val valid=SystemClock.elapsedRealtime()-recordingAt>=300&&runCatching{capture.stop();true}.getOrDefault(false)
        capture.release();val data=file?:return;file=null;val pending=reserve;reserve=null;val id=nonce
        if(valid&&data.length() in 64..1048576){outbox.save(channel,id,null,data)
            event("message-status","Áudio salvo no aparelho • enviando…")
        }else{data.delete();scope.launch{runCatching{pending?.await()?.getString("id")?.let{withContext(Dispatchers.IO){gateway.call("cancel",JSONObject().put("channel",channel).put("clip",it))}}}}}
        if(!muted)runCatching{player?.start()}
    }
    private suspend fun play(clip:JSONObject){
        val bytes=withContext(Dispatchers.IO){gateway.media(channel,clip.getString("id"))}
        val sha=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)};check(sha==clip.getString("sha256")){"Áudio incompleto. Tente novamente."}
        val data=File.createTempFile("px-play-",".m4a",context.cacheDir);withContext(Dispatchers.IO){data.writeBytes(bytes)}
        val p=MediaPlayer();player=p;val end=CompletableDeferred<Unit>();val prepared=CompletableDeferred<Unit>()
        try{p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());p.setDataSource(data.absolutePath);p.setVolume(if(muted)0f else gain,if(muted)0f else gain);p.setOnPreparedListener{prepared.complete(Unit);if(!closed&&recorder==null&&!muted)it.start()};p.setOnCompletionListener{end.complete(Unit)};p.setOnErrorListener{_,_,_->end.completeExceptionally(IllegalStateException("Falha ao reproduzir áudio."));true};p.prepareAsync();event("speaker",clip.optString("name","Motorista"));withTimeout(10000){prepared.await()};end.await()
        }finally{event("speaker","");if(player===p)player=null;p.release();data.delete()}
    }
    override fun setVolume(level:Float){gain=level.coerceIn(0f,1f);volumes(muted)}
    override fun volumes(muted:Boolean){this.muted=muted;player?.setVolume(if(muted)0f else gain,if(muted)0f else gain);if(muted)runCatching{player?.pause()}else if(recorder==null)runCatching{player?.start()}}
    override fun close(){if(closed)return;finishCapture();closed=true;worker?.cancel();worker=null;audio.abandonAudioFocusRequest(focus);runCatching{audio.unregisterAudioRecordingCallback(callback)}}
}
