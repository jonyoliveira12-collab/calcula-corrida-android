package br.com.calculacorrida

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object SupportContact {
    fun intent(topic:String)=Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/5541995976826?text="+Uri.encode("Olá! Preciso de suporte no JHONDRIVER. Assunto: $topic")))
    fun open(context:Context,topic:String) {
        for(app in listOf("com.whatsapp","com.whatsapp.w4b")) {
            try{context.startActivity(intent(topic).setPackage(app));return}catch(_:android.content.ActivityNotFoundException){}
        }
        try{context.startActivity(intent(topic))}catch(_:Exception){Toast.makeText(context,"Não foi possível abrir o WhatsApp. Confira sua conexão e os aplicativos disponíveis.",Toast.LENGTH_LONG).show()}
    }
}
