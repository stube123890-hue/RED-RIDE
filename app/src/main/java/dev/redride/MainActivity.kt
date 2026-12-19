package dev.redride

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.*
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.view.*
import android.view.accessibility.AccessibilityManager
import android.widget.*
import android.window.OnBackInvokedDispatcher

class MainActivity:Activity() {
    private lateinit var profiles:Profiles
    private lateinit var task:EditText
    private lateinit var dictate:Dictation
    private lateinit var speak:Button
    private lateinit var action:Button
    private lateinit var ask:Button
    private lateinit var switch:Button
    private lateinit var modelLabel:TextView
    private lateinit var subtitle:TextView
    private lateinit var output:TextView
    private lateinit var report:LinearLayout
    private lateinit var resultTag:TextView
    private lateinit var access:Button
    private lateinit var hint:TextView
    private var models:ModelPage?=null
    private var draft=""
    private var request:Ticket?=null
    private val handler=Handler(Looper.getMainLooper())
    private val wait=ControlsWait()
    private val deadline=Runnable {
        if(request!=null){ cancelAsk(); show("Request timed out. Try a shorter task.","PAUSED") }
    }
    private val number=901
    private val audioPermission=902

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        profiles=Profiles(this)
        dictate=Dictation(this){ words,error ->
            if(words!=null){ task.setText(words); task.setSelection(task.length()) }
            if(error!=null) show(error,"DICTATION")
            update()
        }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT){
            when {
                models!=null -> models?.back()
                request!=null -> cancelAsk()
                dictate.active -> { dictate.close(); update() }
                RideControls.running -> { RideControls.instance?.stopRide(); update() }
                else -> moveTaskToBack(true)
            }
        }
        StartWidget.refresh(this)
        home()
    }
    private fun content(page:View){
        val frame=FrameLayout(this)
        frame.setBackgroundColor(Ink.base)
        frame.addView(page,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER_HORIZONTAL))
        frame.addOnLayoutChangeListener { _,left,_,right,_,_,_,_,_ ->
            val width=minOf(right-left-frame.paddingLeft-frame.paddingRight,dp(560))
            if(width>0 && page.layoutParams.width!=width) page.layoutParams=FrameLayout.LayoutParams(width,-1,Gravity.CENTER_HORIZONTAL)
        }
        frame.setOnApplyWindowInsetsListener { v,insets ->
            val b=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            v.setPadding(b.left,b.top,b.right,b.bottom)
            WindowInsets.CONSUMED
        }
        setContentView(frame)
        frame.requestApplyInsets()
    }
    private fun home(){
        models?.cancel()
        models=null
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val main=column().apply { pad(19,16) }
        val header=main.place(row())
        header.place(ImageView(this).apply { setImageResource(R.drawable.cursor) },width=38,height=38)
        header.grow(label("RED RIDE",22).apply {
            typeface=Typeface.create("sans-serif-black",Typeface.ITALIC)
            letterSpacing=.025f
        },11)
        header.place(button("More",false,::options).apply { textSize=14f },width=-2)
        main.place(label("What’s the task?",30,Ink.white,true).apply { letterSpacing=-.035f },25)
        val compose=main.place(card(),15)
        task=compose.place(field("Try “Find the timer in Clock”",multiline=true,limit=500).apply {
            setText(draft)
            setSelection(length())
            contentDescription="Your task"
        })
        val controls=compose.place(row(),10)
        controls.place(Signal(this),width=86,height=41)
        controls.grow(Space(this))
        speak=controls.place(button("Speak",false,::dictateTask),width=-2)
        val modelBar=main.place(card(),12).place(row())
        val info=modelBar.grow(column())
        modelLabel=info.place(label("",16,Ink.white,true))
        subtitle=info.place(label("",13,Ink.muted).apply { maxLines=2; ellipsize=android.text.TextUtils.TruncateAt.END },5)
        switch=modelBar.place(button("Models",false,::settings),width=-2,left=8)
        val actions=main.place(row(),14)
        ask=actions.grow(button("Ask only",false,::askOnly))
        action=actions.grow(button("Start ride",true,::startRide),10)
        hint=main.place(label("",14,Ink.muted),13)
        report=main.place(card(),14)
        resultTag=report.place(tag("ANSWER"))
        output=report.place(label("",16).apply { setTextIsSelectable(true) },9)
        report.visibility=View.GONE
        access=main.place(button("Phone controls",false,::accessSetup).apply { textSize=14f },15)
        content(sheet(main))
        update()
    }
    private fun configured()=profiles.selected!=Provider.DEVICE || ModelFile.path(this).isFile
    private fun update(){
        if(!::task.isInitialized || models!=null) return
        val ready=configured()
        val p=profiles.selected
        modelLabel.text=p.label
        subtitle.text=when {
            !ready -> "Choose a model or API"
            p==Provider.DEVICE -> ModelFile.label(this)
            else -> profiles.model(p)
        }
        val busy=request!=null
        val live=RideControls.running
        ask.text=if(busy) "Cancel" else "Ask only"
        action.text=when {
            live -> "Stop ride"
            !ready -> "Set up"
            else -> "Start ride"
        }
        speak.text=if(dictate.active) "Cancel voice" else "Speak"
        access.text=if(RideControls.instance==null) "Enable phone controls" else "Phone controls  ·  Connected"
        hint.text=when {
            dictate.active -> "Listening on this phone…"
            live -> "A ride is open. Use the floating panel or stop it here."
            !ready -> "Choose Models to use a local model or provider key. No ChatGPT sign-in."
            else -> "Ask only sends your question. Start ride lets you choose one app and approve each step."
        }
        listOf<View>(ask,switch,access,speak,task,action).forEach {
            val enabled=when(it) {
                ask -> !live && !dictate.active
                action -> !busy && !dictate.active
                speak -> !busy && !live
                else -> !busy && !live && !dictate.active
            }
            it.isEnabled=enabled
            it.alpha=if(enabled) 1f else .48f
        }
    }
    private fun show(text:String,heading:String="ANSWER"){
        resultTag.text=heading
        resultTag.setTextColor(if(heading=="ANSWER") Ink.green else Ink.pink)
        report.visibility=View.VISIBLE
        output.text=text
        report.post { report.requestRectangleOnScreen(android.graphics.Rect(0,0,report.width,minOf(dp(165),report.height))) }
    }
    private fun settings() {
        if(request!=null || RideControls.running) return
        draft=task.text.toString()
        dictate.close()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val page=ModelPage(this,profiles,{
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),number)
        },::home)
        models=page
        content(page.page)
    }
    @Deprecated("Android document picker callback")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==number && resultCode==RESULT_OK) {
            val uri=data?.data ?: return
            if(models==null) settings()
            models?.install(uri)
        }
    }
    private fun dictateTask(){
        when {
            dictate.active -> dictate.close()
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this) -> show("This phone has no on-device speech service. Type your task or use keyboard dictation.","DICTATION")
            checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),audioPermission)
            else -> dictate.start()
        }
        update()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,results)
        if(requestCode==audioPermission) {
            if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED) dictateTask()
            else show("Microphone access is optional. Type instead.","DICTATION")
        }
    }
    private fun prepare():Pair<String,Profile>? {
        if(!configured()){ settings(); return null }
        val goal=task.text.toString().trim()
        if(goal.isBlank()){
            task.error="Type a task or tap Speak."
            task.requestFocus()
            return null
        }
        window.insetsController?.hide(WindowInsets.Type.ime())
        return try { goal to profiles.profile() }
        catch(e:RideError){ show(e.message.orEmpty(),"CHECK MODELS"); null }
    }
    private fun cancelAsk(){
        request?.cancel()
        request=null
        handler.removeCallbacks(deadline)
        report.visibility=View.GONE
        update()
    }
    private fun askOnly(){
        if(request!=null){ cancelAsk(); return }
        val (goal,profile)=prepare() ?: return
        try {
            request=Inference.ask(this,profile,
                "Answer concisely. This is a text-only question. You cannot see or control the phone.",goal,
                if(profile.provider==Provider.DEVICE) 384 else 1536){ response ->
                request=null
                handler.removeCallbacks(deadline)
                update()
                response.onSuccess { show(it) }.onFailure { show(it.message.orEmpty(),"CHECK MODEL") }
            }
            show("Waiting for ${profile.destination}…","ASK ONLY")
            handler.postDelayed(deadline,150000L)
            update()
        } catch(e:Exception){ show(e.message.orEmpty(),"CHECK MODEL") }
    }
    private fun accessSetup(){
        AlertDialog.Builder(this).setTitle("RED RIDE Controls")
            .setMessage("Optional for phone tasks. Android grants broad accessibility access. During a ride, RED RIDE reads visible labels in your selected app and performs only steps you approve. API mode sends the task and labels to your chosen server.\n\nSkip sensitive apps. Turn off RED RIDE Controls in Accessibility at any time.")
            .setPositiveButton("Accessibility"){ _,_ ->
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { show("Open Settings → Accessibility → RED RIDE Controls.","CONTROLS") }
            }.setNegativeButton("Cancel",null).show()
    }
    private fun enabled():Boolean {
        val service=ComponentName(this,RideControls::class.java)
        return getSystemService(AccessibilityManager::class.java)!!
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val info=it.resolveInfo.serviceInfo
                ComponentName(info.packageName,info.name)==service
            }
    }
    private fun startRide(){
        if(RideControls.running){ RideControls.instance?.stopRide(); update(); return }
        val (goal,profile)=prepare() ?: return
        if(wait.deadline!=0L) return
        wait.begin(SystemClock.uptimeMillis())
        fun connect(){
            when(wait.advance(SystemClock.uptimeMillis(),RideControls.instance!=null,enabled())){
                ControlsWait.Result.ENABLE -> accessSetup()
                ControlsWait.Result.WAIT -> handler.postDelayed({ connect() },200L)
                ControlsWait.Result.READY -> chooseApp(goal,profile)
                ControlsWait.Result.TIMEOUT -> show("Controls did not reconnect. Check Accessibility.","CONTROLS")
                ControlsWait.Result.IDLE -> Unit
            }
        }
        connect()
    }
    private data class Target(val name:String,val pkg:String,val component:ComponentName)
    private fun chooseApp(goal:String,profile:Profile){
        val intent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps=packageManager.queryIntentActivities(intent,PackageManager.ResolveInfoFlags.of(0))
            .mapNotNull { info ->
                val item=info.activityInfo ?: return@mapNotNull null
                if(!item.exported || !WindowPolicy.allowed(item.packageName,packageName)) return@mapNotNull null
                Target(info.loadLabel(packageManager).toString(),item.packageName,ComponentName(item.packageName,item.name))
            }.distinctBy { it.pkg }.sortedBy { it.name.lowercase() }
        if(apps.isEmpty()){ show("No compatible apps found.","CONTROLS"); return }
        AlertDialog.Builder(this).setTitle("Choose one app")
            .setItems(apps.map{it.name}.toTypedArray()){ _,index -> confirm(apps[index],goal,profile) }
            .setNegativeButton("Cancel",null).show()
    }
    private fun confirm(app:Target,goal:String,profile:Profile){
        val where=if(profile.provider==Provider.DEVICE) "The model runs on this phone."
            else "Your task, visible labels and recent steps go to ${profile.destination}."
        val reading=CheckBox(this).apply {
            setText(R.string.read_only)
            isChecked=goal.endsWith("?") || goal.endsWith("？")
            pad(8,6)
        }
        AlertDialog.Builder(this).setTitle("Open ${app.name}?").setView(reading)
            .setMessage("${app.pkg}\n\n$where Tap Read screen to start. Apply performs one step and reads the next screen. Avoid personal, financial or login data.\n\nStops after 12 steps, 10 minutes or leaving the app.")
            .setPositiveButton("Open app"){ _,_ ->
                val service=RideControls.instance
                if(service==null){ accessSetup(); return@setPositiveButton }
                try {
                    service.start(app.pkg,app.name,goal,profile,reading.isChecked)
                    startActivity(Intent.makeMainActivity(app.component)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                    update()
                } catch(_:Exception){
                    service.stopRide()
                    show("Can't open this app. Check controls and try again.","CONTROLS")
                }
            }.setNegativeButton("Cancel",null).show()
    }
    private fun options(){
        AlertDialog.Builder(this).setTitle("RED RIDE")
            .setItems(arrayOf("Add Quick Settings tile","Add home widget","Privacy & limits","About & licenses")){ _,which ->
                when(which){
                    0 -> runCatching {
                        getSystemService(StatusBarManager::class.java)!!.requestAddTileService(
                            ComponentName(this,StartTile::class.java),getString(R.string.app_name),
                            Icon.createWithResource(this,R.drawable.mark),mainExecutor){ code ->
                            val text=when(code) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Tile added"
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Tile already added"
                                else -> "You can also add the tile in Quick Settings."
                            }
                            Toast.makeText(this,text,Toast.LENGTH_SHORT).show()
                        }
                    }.onFailure { show("Edit Quick Settings to add RED RIDE.","SHORTCUTS") }
                    1 -> {
                        val manager=AppWidgetManager.getInstance(this)
                        if(!manager.isRequestPinAppWidgetSupported ||
                            !manager.requestPinAppWidget(ComponentName(this,StartWidget::class.java),null,null))
                            show("Long press your home screen and choose Widgets.","SHORTCUTS")
                    }
                    2 -> info("Privacy & limits","Ask only sends the entered text. Phone controls use accessibility labels without recording video. App lists stay on this phone. Models make mistakes. Review every step and avoid sensitive screens.\n\nOn device runs locally. A local server can forward requests elsewhere. API providers can retain requests or bill for usage. Saved keys are tied to the endpoint. Forget them in Models.\n\nSpeak uses on-device dictation when available.")
                    3 -> info("RED RIDE  1.0.0","Independent Android adaptation of Joyride v0.1.24 by Thomas Dimson and contributors. Inference uses Google LiteRT-LM. No affiliation with OpenAI or fun.inc.\n\n"+
                        assets.open("licenses/joyride.txt").bufferedReader().use { it.readText() }+
                        "\n\nThird-party notices are included in APK assets and the source archive.")
                }
            }.show()
    }
    private fun info(title:String,message:String){
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("Close",null).show()
    }
    override fun onResume(){
        super.onResume()
        update()
        handler.postDelayed(refresh,450)
    }
    private val refresh=object:Runnable {
        override fun run(){
            update()
            if(RideControls.running) handler.postDelayed(this,650L)
        }
    }
    override fun onPause(){
        handler.removeCallbacks(refresh)
        wait.deadline=0L
        if(dictate.active) dictate.close()
        super.onPause()
    }
    override fun onDestroy(){
        models?.cancel()
        request?.cancel()
        dictate.close()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
