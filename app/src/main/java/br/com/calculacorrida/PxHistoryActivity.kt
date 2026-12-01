package br.com.calculacorrida

import android.app.AlertDialog
import android.content.Intent
import android.media.*
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File

/** A channel member can recover messages without joining the live microphone service. */
class PxHistoryActivity:AppCompatActivity(){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var content:LinearLayout
    private lateinit var gateway:PxHistoryGateway
    private var channel=""
    private var before=Long.MAX_VALUE
    private var loaded=false
    private var busy=false
    private var player:MediaPlayer?=null
    private var playJob:Job?=null
    private var playGeneration=0L
    private val audio by lazy{getSystemService(AUDIO_SERVICE)as AudioManager}
    private val focus by lazy{AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener({change->if(change<=0)stopAudio()},android.os.Handler(android.os.Looper.getMainLooper())).build()}
    private var mediaFile:File?=null
    private val colors get()=AppAppearance.palette(this)
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun text(value:String,size:Float=15f)=TextView(this).apply{text=value;textSize=size;setTextColor(colors.text);setPadding(dp(8),dp(6),dp(8),dp(6))}
    private fun button(value:String,run:()->Unit)=Button(this).apply{text=value;isAllCaps=false;setTextColor(colors.text);minHeight=dp(46);backgroundTintList=null;background=android.graphics.drawable.GradientDrawable().apply{setColor(this@PxHistoryActivity.colors.input);cornerRadius=dp(12).toFloat();setStroke(dp(1),this@PxHistoryActivity.colors.border)};setOnClickListener{run()}}
    override fun onCreate(saved:Bundle?){AppAppearance.apply(this);super.onCreate(saved);AppAppearance.styleWindow(this)
        if(!SessionManager(this).isLoggedIn()){finish();return}
        channel=intent.getStringExtra("channel").orEmpty();if(!Regex("[a-fA-F0-9-]{36}").matches(channel)){finish();return}
        gateway=PxHistoryDependencies.create(this);volumeControlStream=AudioManager.STREAM_MUSIC
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(colors.background);setPadding(dp(14),dp(20),dp(14),dp(16))}
        root.addView(text("Áudios salvos • "+intent.getStringExtra("name").orEmpty(),22f));root.addView(text("Mensagens dos últimos 7 dias. Áudios antigos do modo ao vivo não podem ser recuperados."))
        root.addView(button("Atualizar mensagens"){content.removeAllViews();before=Long.MAX_VALUE;loaded=false;load()})
        val volume=SeekBar(this).apply{progressTintList=android.content.res.ColorStateList.valueOf(colors.gold);thumbTintList=android.content.res.ColorStateList.valueOf(colors.gold);max=100;progress=(PxVolume.get(this@PxHistoryActivity)*100).toInt();contentDescription="Volume do PX";setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){};override fun onProgressChanged(s:SeekBar?,p:Int,user:Boolean){if(user){PxVolume.set(this@PxHistoryActivity,p);player?.setVolume(p/100f,p/100f)}}})}
        root.addView(text("Volume do PX"));root.addView(volume)
        content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};root.addView(ScrollView(this).apply{addView(content)},LinearLayout.LayoutParams(-1,0,1f))
        root.addView(button("Carregar mais"){load()});root.addView(button("Parar áudio"){stopAudio()});root.addView(button("Voltar"){finish()});setContentView(root)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root){v,i->val b=i.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());v.setPadding(dp(14)+b.left,dp(12)+b.top,dp(14)+b.right,dp(12)+b.bottom);i}
        load()
    }
    private fun load(){if(busy)return;busy=true;scope.launch{try{
        val result=withContext(Dispatchers.IO){gateway.call("history",JSONObject().put("channel",channel).put("before",before).put("limit",50))};val clips=result.optJSONArray("clips")
        if(!loaded){
            val identity=PxClient.identity(SessionManager(this@PxHistoryActivity).getAccessToken())?.substringBefore(":")
            if(identity!=null){val outbox=PxOutbox(this@PxHistoryActivity,identity);val pending=withContext(Dispatchers.IO){outbox.pending(channel)}
                if(pending.isNotEmpty())content.addView(text("${pending.size} áudio(s) pendente(s) no aparelho. Entre no canal para tentar o envio novamente."))
                for((_,file)in pending)content.addView(button("Remover gravação pendente"){AlertDialog.Builder(this@PxHistoryActivity).setMessage("Remover somente esta gravação ainda não enviada deste aparelho?").setNegativeButton("Cancelar",null).setPositiveButton("Remover"){_,_->outbox.done(file);content.removeAllViews();before=Long.MAX_VALUE;loaded=false;load()}.show()})
            }
            val account=PxClient.identity(SessionManager(this@PxHistoryActivity).getAccessToken())?.substringBefore(":").orEmpty();getSharedPreferences("px_seen_$account",0).edit().putLong(channel,result.optLong("tip")).apply();loaded=true}
        if(clips==null||clips.length()==0)content.addView(text(if(before==Long.MAX_VALUE)"Nenhum áudio salvo neste canal."else"Não há mais mensagens neste período."))
        if(clips!=null)for(i in clips.length()-1 downTo 0){val clip=clips.getJSONObject(i);before=minOf(before,clip.optLong("sequence"));val box=LinearLayout(this@PxHistoryActivity).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(10),dp(12),dp(10));background=android.graphics.drawable.GradientDrawable().apply{setColor(this@PxHistoryActivity.colors.panel);cornerRadius=dp(14).toFloat();setStroke(dp(1),this@PxHistoryActivity.colors.border)}}
            box.addView(text(clip.optString("name","Motorista")+" • "+(clip.optLong("duration_ms")/1000)+" s",17f));box.addView(text(runCatching{java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale("pt","BR")).format(java.util.Date(java.time.Instant.parse(clip.getString("created_at")).toEpochMilli()))}.getOrDefault("Data indisponível")))
            box.addView(button("Ouvir áudio"){play(clip)});content.addView(box)
        }
    }catch(e:Exception){if(e is CancellationException)throw e;Toast.makeText(this@PxHistoryActivity,e.message?:"Não foi possível carregar. Tente novamente.",Toast.LENGTH_LONG).show()}finally{busy=false}}}
    private fun play(clip:JSONObject){stopAudio();val generation=playGeneration;playJob=scope.launch{try{val bytes=withContext(Dispatchers.IO){gateway.media(channel,clip.getString("id"))};val hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)};check(hash==clip.getString("sha256")){"Áudio incompleto. Tente novamente."}
        ensureActive();if(generation!=playGeneration||isFinishing)return@launch
        check(audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED){"Outro aplicativo está usando o áudio. Tente novamente."}
        val file=File.createTempFile("px-history-",".m4a",cacheDir);mediaFile=file;withContext(Dispatchers.IO){file.writeBytes(bytes)}
        ensureActive();if(generation!=playGeneration){file.delete();return@launch}
        player=MediaPlayer().apply{setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());setDataSource(file.absolutePath);setVolume(PxVolume.get(this@PxHistoryActivity),PxVolume.get(this@PxHistoryActivity));setOnPreparedListener{if(generation==playGeneration)it.start()};setOnCompletionListener{if(generation==playGeneration)stopAudio()};setOnErrorListener{_,_,_->if(generation==playGeneration)stopAudio();Toast.makeText(this@PxHistoryActivity,"Não foi possível reproduzir este áudio.",Toast.LENGTH_LONG).show();true};prepareAsync()}
    }catch(e:Exception){if(e is CancellationException)throw e;Toast.makeText(this@PxHistoryActivity,e.message?:"Áudio indisponível.",Toast.LENGTH_LONG).show()}}}
    private fun stopAudio(){playGeneration++;playJob?.cancel();playJob=null;audio.abandonAudioFocusRequest(focus);player?.release();player=null;mediaFile?.delete();mediaFile=null}
    override fun onPause(){stopAudio();super.onPause()}
    override fun onDestroy(){stopAudio();scope.cancel();super.onDestroy()}
}
