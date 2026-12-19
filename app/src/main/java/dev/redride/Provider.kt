package dev.redride

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.CancellationException

internal class RideError(message:String):Exception(message)
internal fun fail(reason:String):Nothing=throw RideError(reason)
internal enum class Provider(val label:String,val base:String,val example:String) {
    DEVICE("On device","",""),
    DEEPSEEK("DeepSeek","https://api.deepseek.com","deepseek-flash"),
    GEMINI("Gemini","https://generativelanguage.googleapis.com/v1beta/openai","gemini-helium"),
    ROUTER("OpenRouter","https://openrouter.ai/api/v1","openrouter/free"),
    LOCAL("Local server","http://127.0.0.1:8080/v1","local-model"),
    CUSTOM("Custom API","","");
    val keyed get()=this!=DEVICE && this!=LOCAL
    val editable get()=this==LOCAL || this==CUSTOM
}
internal object Endpoints {
    fun url(provider:Provider,value:String):String {
        if(provider==Provider.DEVICE) return ""
        val base=(if(provider.editable) value.trim() else provider.base).trimEnd('/')
        val uri=try { URI(base) } catch(_:Exception){ fail("Check the server address.") }
        val host=uri.host ?: fail("Enter the full server address.")
        if(uri.rawUserInfo!=null || uri.rawFragment!=null || uri.rawQuery!=null ||
            uri.port !in -1..65535 || uri.port==0 || uri.normalize()!=uri ||
            uri.rawPath.split('/').any {it==".." || it=="."} ||
            !uri.rawPath.matches(Regex("[a-zA-Z0-9._~/-]*")) || uri.rawAuthority.endsWith(":"))
            fail("Use a plain base URL without credentials, query or fragment.")
        if(provider==Provider.LOCAL) {
            if(host!="127.0.0.1" || uri.scheme!="http" || uri.port<1)
                fail("Use http://127.0.0.1 with your server port and API path.")
        } else if(uri.scheme!="https") fail("Remote providers require HTTPS.")
        return if(base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }
}
// No data-class toString containing the API key.
internal class Profile(val provider:Provider,val endpoint:String,val model:String,val key:String) {
    val destination:String get()=if(provider==Provider.DEVICE) "On device" else URI(endpoint).authority
    init {
        if(provider!=Provider.DEVICE) {
            if(model.isBlank() || model.length>160 || model.any { it.isWhitespace() || it.isISOControl() })
                fail("Enter the exact model ID from your provider.")
            if(Endpoints.url(provider,endpoint)!=endpoint) fail("Check the API endpoint.")
            if(provider.keyed && (key.isEmpty() || key.length>4096 || key.any { it.code !in 33..126 }))
                fail("Enter a valid API key for this server.")
        } else if(endpoint.isNotEmpty()) fail("Invalid offline configuration.")
        if(!provider.keyed && key.isNotEmpty()) fail("Local mode does not use API keys.")
    }
}

internal class Ticket {
    @Volatile var cancelled=false
        private set
    private var action:(()->Unit)?=null
    @Synchronized fun attach(stop:()->Unit) { checkOpen(); action=stop }
    @Synchronized fun detach() { action=null }
    fun checkOpen() { if(cancelled) throw CancellationException() }
    fun cancel() {
        synchronized(this) {
            if(cancelled) return
            cancelled=true
            if(action==null) return
        }
        Thread({
            synchronized(this) {
                val stop=action
                action=null
                if(stop!=null) runCatching { stop() }
            }
        },"ride-stop").start()
    }
}

internal object ChatApi {
    fun payload(profile:Profile,system:String,input:String,limit:Int):String {
        fun turn(role:String,text:String)=JSONObject().put("role",role).put("content",text)
        return JSONObject().put("model",profile.model)
            .put("messages",JSONArray().put(turn("system",system)).put(turn("user",input)))
            .put("max_tokens",limit).put("stream",false).apply {
                if(profile.provider==Provider.DEEPSEEK) put("thinking",JSONObject().put("type","disabled"))
                if(profile.provider==Provider.GEMINI && profile.model=="gemini-helium") put("reasoning_effort","minimal")
            }.toString()
    }
    fun readAnswer(body:String):String {
        val obj=try { JSONObject(body).getJSONArray("choices").getJSONObject(0) }
            catch(_:Exception){ fail("Expected Chat Completions. Check the URL and model.") }
        if(obj.optString("finish_reason")=="length") fail("Output truncated. Try a shorter task or another model.")
        val content=obj.optJSONObject("message")?.opt("content") as? String
        if(content.isNullOrBlank()) fail("No text in the model response.")
        return content.trim()
    }
    private fun status(code:Int):Nothing=fail(when(code) {
        in 300..399 -> "Redirect refused. Enter the final API address."
        400,404,422 -> "API $code. Check the model ID and Chat Completions URL."
        401,403 -> "API $code. Check your key and model access."
        402 -> "API 402. Check your provider balance."
        429 -> "API 429. Check your quota or try again later."
        else -> "Provider returned HTTP $code."
    })
    fun complete(profile:Profile,system:String,input:String,limit:Int,ticket:Ticket):String {
        ticket.checkOpen()
        val c=URI(profile.endpoint).toURL().openConnection() as HttpURLConnection
        try {
            ticket.attach { c.disconnect() }
            c.apply {
                requestMethod="POST"
                instanceFollowRedirects=false
                useCaches=false
                connectTimeout=15000
                readTimeout=75000
                doOutput=true
                setRequestProperty("Content-Type","application/json; charset=utf-8")
                setRequestProperty("Accept","application/json")
                if(profile.key.isNotEmpty()) setRequestProperty("Authorization","Bearer ${profile.key}")
            }
            val data=payload(profile,system,input,limit).toByteArray()
            c.setFixedLengthStreamingMode(data.size)
            ticket.checkOpen()
            c.outputStream.use { it.write(data) }
            val code=c.responseCode
            if(code !in 200..299) status(code)
            val bytes=ByteArrayOutputStream()
            c.inputStream.use { stream ->
                val buf=ByteArray(8192)
                while(true) {
                    ticket.checkOpen()
                    val n=stream.read(buf)
                    if(n<0) break
                    if(bytes.size()+n>524288) fail("The response was too large.")
                    bytes.write(buf,0,n)
                }
            }
            return readAnswer(bytes.toString("UTF-8"))
        } catch(_:SocketTimeoutException) { fail("The model timed out. Check the server.") }
        catch(_:IOException) {
            fail(if(profile.provider==Provider.LOCAL) "Start your local server and check the port."
                else "Can't reach the provider. Check your network and HTTPS address.")
        } finally { ticket.detach(); c.disconnect() }
    }
}
