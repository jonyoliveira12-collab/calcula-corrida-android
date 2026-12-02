package br.com.calculacorrida

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Private, account-scoped files survive a failed upload; no credentials are stored. */
internal class PxOutbox(context:Context,val account:String) {
    private val root=File(context.noBackupFilesDir,"px-outbox").apply{mkdirs()}
    fun audio(nonce:String)=File(root,"$account-$nonce.m4a")
    @Synchronized fun save(channel:String,nonce:String,clip:String?,file:File){
        val value=JSONObject().put("channel",channel).put("nonce",nonce).put("account",account).put("created",System.currentTimeMillis())
        if(clip!=null)value.put("clip",clip)
        val target=File(root,file.nameWithoutExtension+".json");val atomic=android.util.AtomicFile(target)
        val out=atomic.startWrite();try{out.write(value.toString().toByteArray());atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
    }
    @Synchronized fun pending(channel:String):List<Pair<JSONObject,File>> = root.listFiles().orEmpty().filter{it.name.startsWith("$account-")&&it.extension=="json"}.mapNotNull{f->
        runCatching{val j=JSONObject(f.readText());if(j.optString("account")!=account||j.optString("channel")!=channel)return@runCatching null
            val a=File(root,f.nameWithoutExtension+".m4a");if(a.isFile)j to a else null}.getOrNull()
    }.sortedBy{it.first.optLong("created")}
    @Synchronized fun done(file:File){File(root,file.nameWithoutExtension+".json").delete();file.delete()}
}
