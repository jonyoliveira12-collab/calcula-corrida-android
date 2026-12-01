package br.com.calculacorrida

import android.content.Context
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal interface PxHistoryGateway {
    fun call(action:String,data:JSONObject):JSONObject
    fun upload(channel:String,clip:String,bytes:ByteArray):JSONObject
    fun media(channel:String,clip:String):ByteArray
}
internal object PxHistoryDependencies { @Volatile var create:(Context)->PxHistoryGateway={PxHistoryClient(it)} }
internal class PxHistoryClient(context:Context):PxHistoryGateway {
    private val session=SessionManager(context.applicationContext)
    private val account=PxClient.identity(session.getAccessToken()) ?: error("Entre novamente para ouvir os áudios.")
    private fun request(action:String,data:JSONObject?,bytes:ByteArray?=null,channel:String?=null,clip:String?=null):ByteArray {
        repeat(2){attempt->
            if(PxClient.identity(session.getAccessToken())!=account)throw PxAccessException("Sua sessão mudou.")
            val token=session.getAccessToken()?:throw PxAccessException("Entre novamente.")
            val request=Request.Builder().url("https://hyoaomusfpeccdchgoik.supabase.co/functions/v1/jd-px-voice")
                .header("apikey","sb_publishable_pLJTLctnmN2Z1DVNIoqyBA_DmQZv-EX").header("Authorization","Bearer $token")
            if(bytes!=null)request.header("X-PX-Voice-Action","upload").header("X-PX-Channel",channel!!).header("X-PX-Clip",clip!!).post(bytes.toRequestBody("audio/mp4".toMediaType()))
            else request.post(JSONObject(data.toString()).put("action",action).toString().toRequestBody("application/json".toMediaType()))
            http.newCall(request.build()).execute().use{r->
                if(r.code==401&&attempt==0){if(session.refreshAccessToken()==null)throw PxAccessException("Entre novamente.")}
                else {
                    if((r.body?.contentLength()?:0)>1048576)error("Áudio muito grande.")
                    val value=r.body?.byteStream()?.use{input->val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=input.read(b);if(n<0)break;if(out.size()+n>1048576)error("Áudio muito grande.");out.write(b,0,n)};out.toByteArray()}?:ByteArray(0)
                    if(!r.isSuccessful){val message=runCatching{JSONObject(String(value)).optString("error")}.getOrNull()?.takeIf{it.isNotBlank()}?:"Não foi possível acessar o áudio. Tente novamente.";if(r.code==401||r.code==403)throw PxAccessException(message);error(message)}
                    if(PxClient.identity(session.getAccessToken())!=account)throw PxAccessException("Sua sessão mudou.")
                    return value
                }
            }
        };error("Entre novamente.")
    }
    override fun call(action:String,data:JSONObject)=JSONObject(String(request(action,data)))
    override fun upload(channel:String,clip:String,bytes:ByteArray)=JSONObject(String(request("upload",null,bytes,channel,clip)))
    override fun media(channel:String,clip:String)=request("media",JSONObject().put("channel",channel).put("clip",clip))
    companion object{private val http=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).callTimeout(20,TimeUnit.SECONDS).build()}
}
