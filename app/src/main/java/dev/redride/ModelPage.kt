package dev.redride

import android.app.Activity
import android.app.AlertDialog
import android.net.Uri
import android.view.View
import android.widget.*

internal class ModelPage(private val ctx:Activity,private val profiles:Profiles,private val picker:()->Unit,
                         private val exit:()->Unit) {
    private val root=ctx.column().apply { pad(20,16) }
    val page=ctx.sheet(root)
    private var p=profiles.selected
    private var request:Ticket?=null
    private lateinit var status:TextView
    private lateinit var stop:Button
    private lateinit var panel:LinearLayout
    private var url:EditText?=null
    private var model:EditText?=null
    private var key:EditText?=null
    private val fields=mutableListOf<View>()
    init { draw() }
    fun cancel(){
        page.keepScreenOn=false
        request?.cancel()
        request=null
        key?.text?.clear()
    }
    fun back(){
        if(request!=null){ cancel(); draw("Cancelled.") } else exit()
    }
    private fun busy(ticket:Ticket?,label:String,success:Boolean=false) {
        request=ticket
        page.keepScreenOn=ticket!=null
        fields.forEach { it.isEnabled=ticket==null; it.alpha=if(ticket==null) 1f else .48f }
        stop.visibility=if(ticket==null) View.GONE else View.VISIBLE
        status.text=label
        status.setTextColor(if(success) Ink.green else if(ticket==null) Ink.pink else Ink.muted)
        status.visibility=if(label.isBlank()) View.GONE else View.VISIBLE
        if(label.isNotBlank()) status.post {
            status.requestRectangleOnScreen(android.graphics.Rect(0,0,status.width,status.height+ctx.dp(64)))
        }
    }
    private fun report(message:String)=busy(null,message)
    private fun prepare():Profile {
        if(p==Provider.DEVICE && !ModelFile.path(ctx).isFile) fail("Install or import a model to continue.")
        return profiles.profile(p,url?.text?.toString() ?: p.base,model?.text?.toString() ?: "",key?.text?.toString() ?: "")
    }
    private fun save(){
        try {
            profiles.save(prepare())
            if(p!=Provider.DEVICE) Inference.release()
            exit()
        } catch(e:Exception){ report(e.message ?: "Check your settings.") }
    }
    private fun test(){
        try {
            val profile=prepare()
            val frame=Frame("demo",1,listOf(Item("Cancel",listOf("tap")),Item("Search",listOf("tap"))))
            val call=Inference.ask(ctx,profile,Guide.system,Guide.prompt("Tap Search",emptyList(),frame),
                if(p==Provider.DEVICE) 160 else 1024) { result ->
                result.onSuccess { raw ->
                    val passed=runCatching { Guide.parse(raw,frame)==Proposal("tap",2) }.getOrDefault(false)
                    busy(null,if(passed) "Ready. The model picked Search in the sample task."
                        else "Connected, but the model missed the sample step. Try a different instruct model.",passed)
                }.onFailure { report(it.message ?: "Test failed.") }
            }
            busy(call,if(p==Provider.DEVICE) "Loading the model and checking a sample step…" else "Testing a sample on ${profile.destination}…")
        } catch(e:Exception){ report(e.message ?: "Test failed.") }
    }
    fun install(uri:Uri?){
        if(request!=null) return
        try {
            val transfer=Inference.install(ctx,uri,{ bytes,total ->
                status.text=if(total>0) "Installing · ${bytes*100/total}%   /   ${bytes/1_000_000} MB"
                    else "Installing · ${bytes/1_000_000} MB"
            }) { result ->
                request=null
                result.onSuccess { draw("Model installed. Test it, then tap Use model.",true) }
                    .onFailure { report(it.message ?: "Can't open this model.") }
            }
            busy(transfer,"Preparing the model file…")
        } catch(e:Exception){ report(e.message ?: "Please retry.") }
    }
    private fun confirm(title:String,text:String,verb:String,next:()->Unit) {
        AlertDialog.Builder(ctx).setTitle(title).setMessage(text).setNegativeButton("Cancel",null)
            .setPositiveButton(verb){ _,_ -> next() }.show()
    }
    private fun device(){
        panel.place(ctx.tag("OFFLINE   /   LITERT-LM"))
        panel.place(ctx.label(ModelFile.label(ctx),19,Ink.white,true),9)
        panel.place(ctx.label("Runs on this phone’s CPU. No key or account needed. Import only trusted .litertlm files.",14,Ink.muted),8)
        panel.place(ctx.button("Download Qwen · 1.60 GB"){
            confirm("Install Qwen2.5 1.5B?","Downloads the Q8 model from Hugging Face. Use Wi-Fi, leave about 4 GB free for weights and cache, and keep this page open. A verified download replaces the current local model.","Download"){ install(null) }
        }.also { fields.add(it) },14)
        val actions=panel.place(ctx.row(),8)
        actions.grow(ctx.button("Import file",false,picker).also{fields.add(it)})
        if(ModelFile.path(ctx).isFile) actions.grow(ctx.button("Remove"){
            confirm("Remove this model?","Deletes the app’s private model copy and cache.","Remove"){
                try {
                    busy(Inference.remove(ctx){ result ->
                        request=null
                        draw(result.getOrNull() ?: "Could not remove the model.",result.isSuccess)
                    },"Removing…")
                } catch(e:Exception){ report(e.message ?: "Unable to remove.") }
            }
        }.also{fields.add(it)},8)
    }
    private fun server(){
        fun add(title:String,placeholder:String,content:String="",secret:Boolean=false):EditText {
            panel.place(ctx.tag(title),if(panel.childCount==0) 0 else 14)
            return panel.place(ctx.field(placeholder,secret=secret,limit=if(secret) 4096 else 256).apply {
                setText(content)
                contentDescription=title
            },7).also{ fields.add(it) }
        }
        if(p.editable) url=add("BASE URL","https://provider.example/v1",profiles.url(p))
        else {
            panel.place(ctx.tag("PROVIDER"))
            panel.place(ctx.label(p.base,14,Ink.muted),6)
        }
        model=add("MODEL ID","Enter the exact model ID",profiles.model(p))
        if(p.keyed) {
            key=add("API KEY",if(profiles.saved(p)) "Saved · leave blank to reuse" else "Enter provider key",secret=true)
            panel.place(ctx.label("Android Keystore protects your saved key. It is tied to this provider and address.",13,Ink.muted),10)
            if(profiles.saved(p)) panel.place(ctx.button("Forget saved key"){
                profiles.clear(p)
                draw("Saved key removed.",true)
            }.also{fields.add(it)},12)
        } else panel.place(ctx.label("Start a Chat Completions server on this phone. GGUF works through a server such as llama.cpp. Set its actual model ID above.",14,Ink.muted),10)
    }
    private fun draw(message:String="",ok:Boolean=false){
        key?.text?.clear()
        key=null; url=null; model=null
        root.removeAllViews()
        fields.clear()
        val head=root.place(ctx.row())
        head.place(ctx.button("‹  Back"){back()},width=-2)
        head.grow(ctx.label("Models",23,Ink.white,true),15)
        root.place(ctx.label("Choose where your request goes.",15,Ink.muted),14)
        for(group in Provider.entries.chunked(2)) {
            val row=root.place(ctx.row(),9)
            for((index,provider) in group.withIndex()) {
                val option=ctx.button(provider.label,p==provider){
                    if(p!=provider && request==null){ p=provider; draw() }
                }
                option.isSelected=p==provider
                fields.add(row.grow(option,if(index>0) 9 else 0))
            }
        }
        panel=root.place(ctx.card(),16)
        if(p==Provider.DEVICE) device() else server()
        val actions=root.place(ctx.row(),16)
        fields.add(actions.grow(ctx.button("Test",false,::test)))
        fields.add(actions.grow(ctx.button("Use model",true,::save),10))
        status=root.place(ctx.label("",14),14)
        stop=root.place(ctx.button("Cancel",false,::back),12)
        root.place(ctx.label("Test uses two made-up labels. It works without phone controls.",13,Ink.muted),14)
        busy(null,message,ok)
    }
}
