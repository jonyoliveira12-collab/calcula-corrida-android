package br.com.calculacorrida

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.graphics.Color
import android.view.MotionEvent
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import org.json.JSONObject

class PxActivity:AppCompatActivity(){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var root:LinearLayout
    private lateinit var status:TextView
    private lateinit var talk:PxTalkButton
    private lateinit var channelName:TextView
    private lateinit var talkLabel:TextView
    private lateinit var voiceSignal:PxVoiceIndicator
    private lateinit var connectionBadge:TextView
    private lateinit var holdModeButton:Button
    private lateinit var tapModeButton:Button
    private lateinit var muteButton:Button
    private lateinit var cards:LinearLayout
    private lateinit var contacts:LinearLayout
    private lateinit var privateTab:Button
    private lateinit var groupTab:Button
    private lateinit var friendsTab:Button
    private lateinit var radioPanel:LinearLayout
    private lateinit var conversationActions:LinearLayout
    private lateinit var friendClient:FriendsGateway
    private var friendSnapshot=JSONObject()
    private var allFriends=listOf<JSONObject>()
    private var friendQuery=""
    private var authAtStart:String?=null
    private var renderedChannel=""
    private var soundPreview:PxSounds?=null
    private lateinit var client:PxGateway
    private var channels=listOf<JSONObject>()
    private var friends=listOf<JSONObject>()
    private var busy=false
    private var channelFilter="private"
    private var pending:JSONObject?=null
    private var inbox=mapOf<String,Long>()
    private fun history()=PxHistoryDependencies.create(this)
    private var bluetoothAsked=false
    private val colors get()=AppAppearance.palette(this)
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun column()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun text(value:String,size:Float=15f,bold:Boolean=false)=TextView(this).apply{text=value;textSize=size;setTextColor(colors.text);if(bold)typeface=Typeface.DEFAULT_BOLD;setPadding(0,dp(6),0,dp(6))}
    private fun surface(fill:Int=colors.panel,radius:Int=18)=GradientDrawable().apply{setColor(fill);cornerRadius=dp(radius).toFloat();setStroke(dp(1),this@PxActivity.colors.border)}
    private fun button(label:String,action:()->Unit)=Button(this).apply{text=label;isAllCaps=false;textSize=13f;minHeight=dp(46);minimumHeight=dp(46);setPadding(dp(12),dp(3),dp(12),dp(3));setTextColor(colors.text);backgroundTintList=null;background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33efbe41),surface(colors.input,13),null);setOnClickListener{action()}}
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    override fun onCreate(saved:Bundle?){AppAppearance.apply(this);super.onCreate(saved);AppAppearance.styleWindow(this);volumeControlStream=AudioManager.STREAM_MUSIC
        if(!SessionManager(this).isLoggedIn()){startActivity(Intent(this,LoginActivity::class.java));finish();return}
        client=PxDependencies.gateway(this)
        friendClient=FriendsDependencies.gateway(this,null)
        authAtStart=SessionManager(this).getEmail()
        val page=column().apply{setBackgroundColor(colors.background)}
        root=column().apply{setPadding(dp(20),dp(14),dp(20),dp(20))}
        val heading=row();heading.addView(text("Rádio PX",28f,true),LinearLayout.LayoutParams(0,-2,1f));connectionBadge=text("● Desligado",12f,true).apply{setTextColor(colors.muted)};heading.addView(connectionBadge);heading.addView(button("⋯"){viewOptions()},LinearLayout.LayoutParams(dp(48),dp(44)).apply{leftMargin=dp(8)});root.addView(heading)
        val tabs=row();privateTab=button("Privado"){channelFilter="private";drawChannels()};tabs.addView(privateTab,LinearLayout.LayoutParams(0,dp(44),1f).apply{rightMargin=dp(5)});groupTab=button("Grupos"){channelFilter="group";drawChannels()};tabs.addView(groupTab,LinearLayout.LayoutParams(0,dp(44),1f).apply{leftMargin=dp(5)});friendsTab=button("Amigos"){PxService.release();channelFilter="friends";drawChannels();work{reload()}};tabs.addView(friendsTab,LinearLayout.LayoutParams(0,dp(44),1f).apply{leftMargin=dp(6)});root.addView(tabs,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
        val radio=column().apply{gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(20),dp(14),dp(20),dp(14));background=PxConsoleBackground(this@PxActivity)}
        radioPanel=radio
        radio.addView(text("EM CONTATO",10f,true).apply{letterSpacing=.22f;setPadding(0,dp(2),0,dp(2));setTextColor(colors.muted);gravity=Gravity.CENTER})
        channelName=text("Escolha seu canal",28f,true).apply{setPadding(0,dp(2),0,dp(2));gravity=Gravity.CENTER};radio.addView(channelName)
        status=text("Converse com seus amigos em tempo real",13f).apply{setPadding(0,dp(2),0,dp(2));setTextColor(colors.muted);gravity=Gravity.CENTER};radio.addView(status)
        talk=PxTalkButton(this).apply{isEnabled=false;setOnTouchListener{v,e->when(e.actionMasked){MotionEvent.ACTION_DOWN->{v.isPressed=true;v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(!PxService.status.value.tapToTalk)PxService.press();true};MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{v.isPressed=false;if(e.actionMasked==MotionEvent.ACTION_CANCEL)PxService.release()else{if(PxService.status.value.tapToTalk)PxService.toggle()else PxService.release();v.performClick()};true};else->true}}};radio.addView(talk,LinearLayout.LayoutParams(dp(144),dp(144)).apply{topMargin=dp(6)})
        talkLabel=text("Segure para falar",16f,true).apply{setPadding(0,dp(2),0,dp(2));setTextColor(colors.gold);gravity=Gravity.CENTER};radio.addView(talkLabel)
        voiceSignal=PxVoiceIndicator(this);radio.addView(voiceSignal,LinearLayout.LayoutParams(-1,dp(24)).apply{topMargin=dp(4)})
        val mode=row();listOf("Segurar para falar" to false,"Tocar para iniciar/parar" to true).forEach{(label,tap)->val control=button(label){PxService.setTapMode(this,tap)};if(tap)tapModeButton=control else holdModeButton=control;mode.addView(control,LinearLayout.LayoutParams(0,dp(46),1f))};radio.addView(mode)
        val volumeTitle=text("Volume do PX • "+(PxVolume.get(this)*100).toInt()+"%",13f,true);radio.addView(volumeTitle)
        radio.addView(SeekBar(this).apply{progressTintList=android.content.res.ColorStateList.valueOf(colors.gold);thumbTintList=android.content.res.ColorStateList.valueOf(colors.gold);max=100;progress=(PxVolume.get(this@PxActivity)*100).toInt();contentDescription="Volume do PX";setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){}
            override fun onProgressChanged(s:SeekBar?,value:Int,user:Boolean){if(user){PxVolume.set(this@PxActivity,value);volumeTitle.text="Volume do PX • $value%"}}
        })})
        val controls=row();muteButton=button("Silenciar"){if(PxService.status.value.active)startService(Intent(this,PxService::class.java).setAction(if(PxService.status.value.audioInterrupted)PxService.RESUME_AUDIO else PxService.MUTE))};controls.addView(muteButton,LinearLayout.LayoutParams(0,dp(46),1f).apply{rightMargin=dp(6)});controls.addView(button("Sair do canal"){if(PxService.status.value.active)startService(Intent(this,PxService::class.java).setAction(PxService.STOP))},LinearLayout.LayoutParams(0,dp(46),1f).apply{leftMargin=dp(6)});radio.addView(controls,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(14)});root.addView(radio,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(14)})
        contacts=row();root.addView(HorizontalScrollView(this).apply{addView(contacts);isHorizontalScrollBarEnabled=false},LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(14)})
        val actions=row();conversationActions=actions;actions.addView(button("+ Conversa privada"){chooseFriend{peer->work{val result=client.call("private",JSONObject().put("peer",peer.getString("id")));reload();channels.find{it.optString("id")==result.optString("channel")}?.let{channel->runOnUiThread{enter(channel)}}}}},LinearLayout.LayoutParams(0,dp(48),1f).apply{rightMargin=dp(6)})
        actions.addView(button("+ Criar grupo"){val input=EditText(this).apply{hint="Nome do grupo";filters=arrayOf(android.text.InputFilter.LengthFilter(40))};AlertDialog.Builder(this).setTitle("Novo grupo PX").setView(input).setPositiveButton("Criar"){_,_->val name=input.text.toString().trim();if(name.isNotEmpty())work{client.call("group",JSONObject().put("name",name));reload()}}.setNegativeButton("Cancelar",null).show()},LinearLayout.LayoutParams(0,dp(48),1f).apply{leftMargin=dp(6)});root.addView(actions,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(16);bottomMargin=dp(10)})
        cards=column();root.addView(cards)
        val scroll=ScrollView(this).apply{addView(root,android.widget.FrameLayout.LayoutParams(-1,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL));isFillViewport=true;isVerticalScrollBarEnabled=false};scroll.addOnLayoutChangeListener{_,l,_,r,_,_,_,_,_->val target=minOf(r-l,dp(740));if(target>0&&root.layoutParams.width!=target)root.layoutParams=root.layoutParams.apply{width=target}};page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val bar=LinearLayout(this);DriverNavigation.fill(this,bar,"PX");page.addView(bar,LinearLayout.LayoutParams(-1,dp(72)));setContentView(page)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(page){view,insets->val bars=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());view.setPadding(bars.left,bars.top,bars.right,bars.bottom);insets}
        scope.launch{PxService.status.collect{value->
            channelName.text=if(value.active)value.name else "Escolha seu canal";status.text=if(value.active)value.status else "Entre em uma conversa para começar"
            connectionBadge.text=if(value.connected)"● Conectado"else if(value.active)"● Conectando"else "● Desligado";connectionBadge.setTextColor(if(value.connected)colors.green else colors.muted)
            listOf(holdModeButton to !value.tapToTalk,tapModeButton to value.tapToTalk).forEach{(control,selected)->control.isSelected=selected;control.background=surface(if(selected)colors.gold else colors.input,13);control.setTextColor(if(selected)Color.rgb(28,24,16)else colors.text)}
            voiceSignal.active=value.talking||value.speaker.isNotBlank();talk.isEnabled=value.connected&&!value.audioInterrupted;talk.transmitting=value.talking;talk.requesting=value.requesting;talk.text=if(value.talking){if(value.tapToTalk)"Transmitindo • toque para parar"else"Transmitindo • solte para parar"}else if(value.tapToTalk)"Toque para falar"else "Segure para falar";talk.contentDescription=talk.text
            talkLabel.text=when{value.audioInterrupted->"Microfone liberado para outro aplicativo";value.talking->if(value.tapToTalk)"Falando • toque para parar"else"Falando • solte para parar";value.requesting->"Preparando sua fala…";!value.connected->"Entre em um canal";else->if(value.tapToTalk)"Toque para falar"else"Segure para falar"};talkLabel.setTextColor(if(value.talking)colors.green else colors.gold);muteButton.text=if(value.audioInterrupted)"Retomar áudio"else if(value.muted)"Voltar a ouvir"else "Silenciar";muteButton.isEnabled=value.connected
            val renderKey=value.channel+value.connected;if(renderedChannel!=renderKey){renderedChannel=renderKey;drawChannels()}
        }}
        work{reload()}
    }
    private fun viewOptions(){val labels=arrayOf("Som do rádio PX","Bolinha fora do aplicativo","Atualizar canais e amigos","Desligar PX");AlertDialog.Builder(this).setTitle("Opções do PX").setItems(labels){_,which->when(which){0->chooseSound();1->startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")));2->work{reload()};3->if(PxService.status.value.active)startService(Intent(this,PxService::class.java).setAction(PxService.STOP))}}.setNegativeButton("Fechar",null).show()}
    private fun chooseSound(){val keys=listOf("traditional","digital","off");val prefs=getSharedPreferences("px_audio",MODE_PRIVATE);val selected=keys.indexOf(prefs.getString("sound","traditional")?:"traditional").coerceAtLeast(0);AlertDialog.Builder(this).setTitle("Som do rádio PX").setSingleChoiceItems(arrayOf("PX tradicional • clique e chiado","Rádio digital • toque duplo","Silencioso"),selected){dialog,index->prefs.edit().putString("sound",keys[index]).apply();soundPreview?.close();soundPreview=if(index==2)null else PxSounds(this).also{it.previewWhenReady()};dialog.dismiss()}.setNegativeButton("Cancelar",null).show()}
    private fun work(block:()->Unit){if(busy){Toast.makeText(this,"Aguarde a operação atual.",Toast.LENGTH_SHORT).show();return};busy=true;scope.launch{try{withContext(Dispatchers.IO){block()}}catch(error:Exception){Toast.makeText(this@PxActivity,error.message?:"Não foi possível conectar.",Toast.LENGTH_LONG).show()}finally{busy=false;if(!isFinishing)drawChannels()}}}
    private fun reload(){
        val data=client.call("list").optJSONArray("channels")
        channels=if(data==null)emptyList()else(0 until data.length()).map{data.getJSONObject(it)}
        friendSnapshot=friendClient.call("snapshot")
        val list=friendSnapshot.optJSONArray("friends")
        allFriends=if(list==null)emptyList()else(0 until list.length()).map{list.getJSONObject(it)}
        friends=allFriends.filter{it.optString("state")=="accepted"}
        runCatching{val rows=history().call("inbox",JSONObject()).optJSONArray("channels");inbox=if(rows==null)emptyMap()else(0 until rows.length()).associate{val item=rows.getJSONObject(it);item.getString("channel") to item.optLong("tip")}}
    }
    private fun chooseFriend(action:(JSONObject)->Unit){if(friends.isEmpty()){Toast.makeText(this,"Adicione um amigo na aba Amigos e aguarde o aceite.",Toast.LENGTH_LONG).show();return};AlertDialog.Builder(this).setTitle("Escolha um amigo").setItems(friends.map{it.optString("name","Motorista")}.toTypedArray()){_,i->action(friends[i])}.setNegativeButton("Cancelar",null).show()}
    private fun change(action:String,channel:JSONObject,peer:String?=null){work{client.call(action,JSONObject().put("channel",channel.getString("id")).apply{if(peer!=null)put("peer",peer)});reload()}}
    private fun drawChannels(){
        listOf(privateTab to "private",groupTab to "group",friendsTab to "friends").forEach{(tab,kind)->val selected=channelFilter==kind;tab.background=surface(if(selected)colors.gold else colors.input,22);tab.setTextColor(if(selected)Color.rgb(28,24,16)else colors.text)}
        contacts.removeAllViews();(contacts.parent as? View)?.visibility=View.GONE
        val managing=channelFilter=="friends"
        radioPanel.visibility=if(managing)View.GONE else View.VISIBLE
        conversationActions.visibility=if(managing)View.GONE else View.VISIBLE
        if(managing){drawFriends();return}
        cards.removeAllViews();cards.addView(text(if(channelFilter=="group")"Grupos PX"else "Conversas privadas",19f,true));if(channels.none{it.optString("kind")==channelFilter})cards.addView(text("Sua próxima conversa começa aqui. Adicione um amigo ou crie um grupo privado.",14f))
        for(channel in channels.filter{it.optString("kind")==channelFilter}){val panel=column().apply{setPadding(dp(14),dp(10),dp(14),dp(10));background=GradientDrawable().apply{setColor(this@PxActivity.colors.panel);cornerRadius=dp(14).toFloat();setStroke(dp(1),this@PxActivity.colors.border)}};panel.addView(text(channel.optString("name","Conversa PX"),19f,true));panel.addView(text(if(channel.optString("kind")=="group")"Grupo privado • só entra quem aceitar o convite"else"Conversa privada entre amigos",13f))
            if(channel.optBoolean("accepted")){val current=PxService.status.value.connected&&PxService.status.value.channel==channel.optString("id");panel.addView(button(if(current)"Canal atual"else "Entrar no canal"){enter(channel)}.apply{isEnabled=!current});if(channel.optBoolean("owner")&&channel.optString("kind")=="group"){panel.addView(button("Convidar amigo"){chooseFriend{change("invite",channel,it.getString("id"))}});panel.addView(button("Remover participante"){val members=channel.optJSONArray("members");val others=if(members==null)emptyList()else(0 until members.length()).map{members.getJSONObject(it)}.filter{it.optString("id")!=PxClient.identity(SessionManager(this).getAccessToken())?.substringBefore(":")};AlertDialog.Builder(this).setTitle("Remover do grupo").setItems(others.map{it.optString("name")}.toTypedArray()){_,i->change("remove",channel,others[i].getString("id"))}.setNegativeButton("Cancelar",null).show()});panel.addView(button("Encerrar grupo"){AlertDialog.Builder(this).setMessage("Encerrar este grupo e desconectar os participantes?").setPositiveButton("Encerrar"){_,_->change("close",channel)}.setNegativeButton("Cancelar",null).show()})}else if(channel.optString("kind")=="group")panel.addView(button("Sair do grupo"){change("exit",channel)})}
            else{panel.addView(text("Convite recebido. O áudio só fica disponível depois de aceitar e entrar.",14f));panel.addView(button("Aceitar convite"){change("accept",channel)});panel.addView(button("Recusar convite"){change("exit",channel)})}
            if(channel.optBoolean("accepted")) {
                val id=channel.getString("id");val account=PxClient.identity(SessionManager(this).getAccessToken())?.substringBefore(":").orEmpty()
                val unread=(inbox[id]?:0)>getSharedPreferences("px_seen_$account",0).getLong(id,0)
                panel.addView(button(if(unread)"● Novos áudios salvos"else"Áudios salvos"){startActivity(Intent(this,PxHistoryActivity::class.java).putExtra("channel",id).putExtra("name",channel.optString("name")))})
                if(channel.optBoolean("owner")||channel.optString("kind")=="private")panel.addView(button("Histórico de voz • configurar"){configureHistory(channel)})
            }
            cards.addView(panel,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
        }
    }
    private fun configureHistory(channel:JSONObject){work{
        val gateway=history();val data=JSONObject().put("channel",channel.getString("id"));val mode=gateway.call("mode",data)
        runOnUiThread{AlertDialog.Builder(this).setTitle("Histórico de voz do canal")
            .setMessage("Com histórico, a fala é enviada ao soltar o botão e fica disponível por 7 dias, inclusive para quem estava offline. Todos precisam atualizar o aplicativo. O modo ao vivo não salva conversas.")
            .setPositiveButton(if(mode.optBoolean("enabled"))"Usar somente ao vivo"else"Ativar histórico"){_,_->work{gateway.call("set_mode",JSONObject(data.toString()).put("enabled",!mode.optBoolean("enabled")));reload()}}
            .setNegativeButton("Cancelar",null).show()}
    }}

    private fun addFriend() {
        val input=EditText(this).apply{hint="Código do amigo";setSingleLine(true);filters=arrayOf(android.text.InputFilter.LengthFilter(20));setPadding(dp(20),dp(14),dp(20),dp(14))}
        val dialog=AlertDialog.Builder(this).setTitle("Adicionar amigo ao PX")
            .setMessage("Digite o código do motorista. Ele precisa aceitar o convite para conversar com você.")
            .setView(input).setPositiveButton("Enviar convite",null).setNegativeButton("Cancelar",null).create()
        dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val code=input.text.toString().trim()
            if(code.isBlank()){input.error="Informe o código do amigo";return@setOnClickListener}
            work{friendClient.call("request",JSONObject().put("code",code));reload();runOnUiThread{dialog.dismiss();Toast.makeText(this,"Convite enviado. Aguarde o aceite.",Toast.LENGTH_LONG).show()}}
        }}
        dialog.show()
    }
    private fun friendship(action:String,peer:JSONObject,accept:Boolean?=null) {
        work{friendClient.call(action,JSONObject().put("peer",peer.getString("id")).apply{if(accept!=null)put("accept",accept)});reload()}
    }
    private fun privateConversation(peer:JSONObject) {
        if(PxService.status.value.active){Toast.makeText(this,"Saia do canal atual antes de iniciar outra conversa.",Toast.LENGTH_LONG).show();return}
        work{val result=client.call("private",JSONObject().put("peer",peer.getString("id")));reload()
            runOnUiThread{channelFilter="private";drawChannels();channels.find{it.optString("id")==result.optString("channel")}?.let{enter(it)}}}
    }
    private fun drawFriends() {
        cards.removeAllViews()
        val intro=column().apply{setPadding(dp(18),dp(18),dp(18),dp(18));background=DriverPremium.surface(this@PxActivity)}
        val heading=row()
        heading.addView(FriendsGlyph(this,"people",colors.gold),LinearLayout.LayoutParams(dp(42),dp(42)).apply{rightMargin=dp(12)})
        heading.addView(text("Seus amigos no PX",22f,true),LinearLayout.LayoutParams(0,-2,1f));intro.addView(heading)
        intro.addView(text("${friends.size} amigos • ${allFriends.count{it.optString("state")=="pending"}} convites",13f).apply{setTextColor(colors.muted)})
        intro.addView(button("+ Adicionar amigo"){addFriend()})
        val code=friendSnapshot.optJSONObject("me")?.optString("code").orEmpty()
        if(code.isNotBlank())intro.addView(button("Meu código • copiar"){(getSystemService(CLIPBOARD_SERVICE)as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Código PX",code));Toast.makeText(this,"Código copiado",Toast.LENGTH_SHORT).show()})
        cards.addView(intro,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(14)})
        val search=EditText(this).apply{hint="Buscar amigo pelo nome";setSingleLine(true);setTextColor(colors.text);setHintTextColor(colors.muted);setText(friendQuery);setPadding(dp(14),dp(12),dp(14),dp(12));background=surface(colors.input,14)}
        cards.addView(search,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(14);bottomMargin=dp(12)})
        val results=column();cards.addView(results)
        fun render(){
            results.removeAllViews()
            val visible=allFriends.filter{it.optString("name").contains(friendQuery,true)}
                .sortedWith(compareBy<JSONObject>{if(it.optString("state")=="pending"&&it.optBoolean("incoming"))0 else 1}.thenBy{it.optString("name").lowercase()})
            if(visible.isEmpty())results.addView(text(if(allFriends.isEmpty())"Sua lista começa aqui. Adicione um amigo pelo código." else "Nenhum amigo encontrado.",14f).apply{setTextColor(colors.muted);setPadding(dp(10),dp(20),dp(10),dp(20))})
            for(peer in visible){
                val item=column().apply{setPadding(dp(16),dp(14),dp(16),dp(14));background=DriverPremium.surface(this@PxActivity)}
                val line=row()
                line.addView(text(peer.optString("name","Amigo").take(1).uppercase(),22f,true).apply{gravity=Gravity.CENTER;background=surface(colors.input,18);setTextColor(colors.gold)},LinearLayout.LayoutParams(dp(48),dp(48)).apply{rightMargin=dp(12)})
                val names=column();names.addView(text(peer.optString("name","Amigo"),18f,true))
                val state=peer.optString("state")
                names.addView(text(when(state){"pending"->if(peer.optBoolean("incoming"))"Convite recebido" else "Aguardando aceite";"blocked"->"Bloqueado";else->if(peer.optBoolean("online"))"● Online" else "○ Offline"},12f).apply{setTextColor(if(state=="accepted"&&peer.optBoolean("online"))colors.green else colors.muted)})
                line.addView(names,LinearLayout.LayoutParams(0,-2,1f));item.addView(line)
                when(state){
                    "accepted"->item.addView(button("Conversar no PX"){privateConversation(peer)})
                    "pending"->if(peer.optBoolean("incoming")){
                        val actions=row();actions.addView(button("Aceitar"){friendship("respond",peer,true)},LinearLayout.LayoutParams(0,-2,1f));actions.addView(button("Recusar"){friendship("respond",peer,false)},LinearLayout.LayoutParams(0,-2,1f));item.addView(actions)
                    }else item.addView(button("Cancelar convite"){friendship("remove",peer)})
                    "blocked"->item.addView(button("Desbloquear"){friendship("unblock",peer)})
                }
                results.addView(item,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
            }
        }
        search.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){friendQuery=s.toString();render()}
            override fun afterTextChanged(s:android.text.Editable?){}
        });render()
    }
    private fun enter(channel:JSONObject){if(PxService.status.value.active){Toast.makeText(this,"Saia do canal atual antes de entrar em outro.",Toast.LENGTH_LONG).show();return};pending=channel
        val permissions=mutableListOf<String>();if(ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.RECORD_AUDIO);if(Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(this,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        if(Build.VERSION.SDK_INT>=31&&!bluetoothAsked&&ContextCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){bluetoothAsked=true;permissions.add(Manifest.permission.BLUETOOTH_CONNECT)}
        if(permissions.isNotEmpty()){ActivityCompat.requestPermissions(this,permissions.toTypedArray(),901);return};pending=null
        ContextCompat.startForegroundService(this,Intent(this,PxService::class.java).setAction(PxService.JOIN).putExtra("channel",channel.getString("id")).putExtra("name",channel.optString("name")))
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,results:IntArray){super.onRequestPermissionsResult(requestCode,permissions,results);if(requestCode==901){val channel=pending;pending=null;if(ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED&&(Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(this,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)&&channel!=null)enter(channel)else Toast.makeText(this,"Permita microfone e notificações para entrar no rádio.",Toast.LENGTH_LONG).show()}}
    override fun onResume(){super.onResume();if(::client.isInitialized&&!busy)work{reload()};if(::client.isInitialized&&SessionManager(this).getEmail()!=authAtStart){finish();return};PxService.setUiVisible(true)}
    override fun onPause(){PxService.release();PxService.setUiVisible(false);super.onPause()}
    override fun onDestroy(){soundPreview?.close();soundPreview=null;scope.cancel();super.onDestroy()}
}
