package dev.redride

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import com.google.ai.edge.litertlm.*
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.*

internal object ModelFile {
    const val size=1_597_922_856L
    const val hash="c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e"
    const val url="https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
    fun path(ctx:Context)=File(ctx.noBackupFilesDir,"assistant.litertlm")
    fun label(ctx:Context):String=if(!path(ctx).isFile) "No model installed"
        else ctx.getSharedPreferences("local",0).getString("label",null) ?: "Imported model"

    fun write(source:InputStream,target:File,expected:Long,digest:String?,ticket:Ticket,progress:(Long,Long)->Unit) {
        val temp=File(target.parentFile,"model.partial")
        temp.delete()
        try {
            ticket.checkOpen()
            val hasher=MessageDigest.getInstance("SHA-256")
            val header=ByteArray(8)
            DataInputStream(source).readFully(header)
            if(!header.contentEquals("LITERTLM".toByteArray())) fail("Choose a .litertlm model file. GGUF needs a local server.")
            hasher.update(header)
            var count=8L
            var reported=0L
            val buf=ByteArray(256*1024)
            FileOutputStream(temp).use { out ->
                out.write(header)
                while(true) {
                    ticket.checkOpen()
                    val n=source.read(buf)
                    if(n<0) break
                    count+=n
                    if(count>8L*1024*1024*1024 || (expected>0 && count>expected)) fail("Unexpected model size.")
                    hasher.update(buf,0,n)
                    out.write(buf,0,n)
                    if(count-reported>4_000_000) { reported=count; progress(count,expected) }
                }
                out.fd.sync()
            }
            if((expected>0 && count!=expected) || count<1024*1024) fail("Model file is incomplete.")
            if(digest!=null && hasher.digest().joinToString("") { "%02x".format(it) }!=digest)
                fail("Model verification failed. The old model was kept.")
            ticket.checkOpen()
            if(!temp.renameTo(target)) fail("Could not install the new model.")
        } finally { temp.delete() }
    }
    fun install(ctx:Context,uri:Uri?,ticket:Ticket,progress:(Long,Long)->Unit):String {
        val target=path(ctx)
        fun space(bytes:Long) {
            if(bytes<=0) return
            val storage=ctx.getSystemService(StorageManager::class.java) ?: return
            val free=runCatching { storage.getAllocatableBytes(storage.getUuidForPath(ctx.noBackupFilesDir)) }.getOrNull()
            if(free!=null && free<bytes+134217728L) fail("Free up storage and try again.")
        }
        val title=if(uri==null) {
            space(size)
            val c=URL(url).openConnection() as HttpURLConnection
            ticket.attach { c.disconnect() }
            try {
                c.connectTimeout=20000
                c.readTimeout=60000
                if(c.responseCode!=200 || c.url.protocol!="https") fail("Couldn't download Qwen. Try importing the model.")
                c.inputStream.use { write(it,target,size,hash,ticket,progress) }
            } finally { ticket.detach(); c.disconnect() }
            "Qwen2.5 1.5B · Q8"
        } else {
            val resolver=ctx.contentResolver
            var filename="Imported model"
            var length=-1L
            resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use {
                if(it.moveToFirst()) {
                    filename=it.getString(0)?.take(120) ?: filename
                    if(!it.isNull(1)) length=it.getLong(1)
                }
            }
            space(length)
            val input=resolver.openInputStream(uri) ?: fail("Can't open this file.")
            input.use {
                ticket.attach { input.close() }
                try { write(it,target,length,null,ticket,progress) } finally { ticket.detach() }
            }
            filename.removeSuffix(".litertlm")
        }
        ctx.getSharedPreferences("local",0).edit().putString("label",title).apply()
        return title
    }
}

/** One worker owns the native engine, including import, replacement and idle cleanup. */
internal object Inference {
    private val worker=Executors.newSingleThreadScheduledExecutor()
    private val ui=Handler(Looper.getMainLooper())
    private var instance:Engine?=null
    private var expiry:ScheduledFuture<*>?=null
    private var active:Ticket?=null
    private fun unload() {
        expiry?.cancel(false)
        expiry=null
        val old=instance
        instance=null
        runCatching { old?.close() }
    }
    fun release(){ worker.execute { unload() } }
    private fun local(ctx:Context,system:String,input:String,limit:Int,ticket:Ticket):String {
        expiry?.cancel(false)
        val file=ModelFile.path(ctx)
        if(!file.isFile) fail("Install a .litertlm file in Models first.")
        try {
            if(instance==null) {
                val cache=File(ctx.cacheDir,"litert").apply { mkdirs() }
                val engine=Engine(EngineConfig(modelPath=file.absolutePath,backend=Backend.CPU(threadCount=4),
                    maxNumTokens=4096,cacheDir=cache.absolutePath))
                try { engine.initialize() }
                catch(err:Throwable) { runCatching { engine.close() }; throw err }
                instance=engine
            }
            ticket.checkOpen()
            val settings=ConversationConfig(
                samplerConfig=SamplerConfig(topK=5,topP=0.9,temperature=0.15,seed=42),
                maxOutputToken=limit,automaticToolCalling=false)
            val result=instance!!.createConversation(settings).use { chat ->
                ticket.attach { chat.cancelProcess() }
                try {
                    val msg=chat.sendMessage("$system\n\n$input")
                    msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
                } finally { ticket.detach() }
            }
            if(result.isBlank()) fail("The model returned no text. Try a different instruct model.")
            return result
        } catch(e:CancellationException) { throw e }
        catch(e:RideError){ throw e }
        catch(_:LinkageError) { unload(); fail("LiteRT couldn't load on this CPU. Try a local server or API.") }
        catch(_:Exception){ unload(); fail("Local inference failed. Try a shorter task or the recommended model.") }
        finally { if(instance!=null) expiry=worker.schedule({ unload() },100,TimeUnit.SECONDS) }
    }
    private fun start(task:(Ticket)->String,done:(Result<String>)->Unit):Ticket {
        if(active?.cancelled==false) fail("Another request is running.")
        val t=Ticket()
        active=t
        worker.execute {
            val answer=runCatching { t.checkOpen(); task(t) }.recoverCatching { e ->
                when(e) {
                    is RideError -> throw e
                    is IOException -> fail("Transfer interrupted. Check storage and network.")
                    is OutOfMemoryError -> { unload(); fail("Not enough memory. Use a smaller model.") }
                    else -> fail("Check the model or API configuration.")
                }
            }
            ui.post {
                if(active===t) active=null
                if(!t.cancelled) done(answer)
            }
        }
        return t
    }
    fun ask(ctx:Context,profile:Profile,system:String,input:String,limit:Int,done:(Result<String>)->Unit):Ticket {
        val app=ctx.applicationContext
        return start({ t ->
            if(profile.provider==Provider.DEVICE) local(app,system,input,limit,t)
            else { unload(); ChatApi.complete(profile,system,input,limit,t) }
        },done)
    }
    fun install(ctx:Context,uri:Uri?,progress:(Long,Long)->Unit,done:(Result<String>)->Unit):Ticket {
        val app=ctx.applicationContext
        return start({ t ->
            unload()
            val name=ModelFile.install(app,uri,t) { n,total -> ui.post { if(!t.cancelled) progress(n,total) } }
            File(app.cacheDir,"litert").deleteRecursively()
            name
        },done)
    }
    fun remove(ctx:Context,done:(Result<String>)->Unit):Ticket {
        val app=ctx.applicationContext
        return start({
            unload()
            if(!ModelFile.path(app).delete()) fail("Couldn't remove the model.")
            File(app.cacheDir,"litert").deleteRecursively()
            "Local model removed."
        },done)
    }
}
