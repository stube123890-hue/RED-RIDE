package dev.redride

import android.accessibilityservice.AccessibilityService
import android.content.*
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class RideControls:AccessibilityService() {
    companion object {
        internal var instance:RideControls?=null
            private set
        internal val running get()=instance?.session!=null
    }
    private var session:Ride?=null
    private var registered=false
    private val screenOff=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){ stopRide() }
    }
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance=this
        if(!registered) {
            registerReceiver(screenOff,IntentFilter(Intent.ACTION_SCREEN_OFF),RECEIVER_NOT_EXPORTED)
            registered=true
        }
        StartWidget.refresh(this)
    }
    override fun onAccessibilityEvent(event:AccessibilityEvent?){ session?.windowChanged() }
    override fun onInterrupt()=stopRide()
    override fun onConfigurationChanged(newConfig:Configuration) {
        super.onConfigurationChanged(newConfig)
        stopRide()
    }
    private fun disconnect() {
        stopRide()
        if(registered) { runCatching { unregisterReceiver(screenOff) }; registered=false }
        if(instance===this) instance=null
    }
    override fun onUnbind(intent:Intent):Boolean { disconnect(); return super.onUnbind(intent) }
    override fun onDestroy(){ disconnect(); super.onDestroy() }
    internal fun start(target:String,label:String,goal:String,profile:Profile,readOnly:Boolean) {
        if(instance!==this || running || !WindowPolicy.allowed(target,packageName)) fail("Can't start controls.")
        try {
            val next=Ride(target,label,goal,profile,readOnly)
            session=next
            next.open()
            StartWidget.refresh(this)
        } catch(_:Exception){ stopRide(); fail("Android couldn't show the review panel.") }
    }
    internal fun stopRide() {
        val current=session ?: return
        session=null
        current.close()
        StartWidget.refresh(this)
    }

    private inner class Ride(target:String,private val label:String,private val goal:String,
                             private val profile:Profile,private val readOnly:Boolean) {
        private val ui=Handler(Looper.getMainLooper())
        private val panel=RidePanel(this@RideControls){stopRide()}
        private val screen=Screen(this@RideControls,target)
        private val gate=TurnGate()
        private val steps=mutableListOf<String>()
        private var lockedToApp=false
        private var pending:Ticket?=null
        private val title get()=if(readOnly) "READ ONLY" else "RED  /  ${steps.size+1} OF ${Guide.MAX_STEPS}"
        private val watch=Runnable { if(lockedToApp && !screen.isCurrent()) stopRide() }
        private val deadline=Runnable { if(pending!=null) retry("Model timed out. No action was taken.") }
        fun open() {
            panel.attach()
            panel.show("RED RIDE","Ready in $label. Read visible labels with ${profile.destination}?","Read screen",::read)
            ui.postDelayed({ stopRide() },Guide.TIMEOUT)
        }
        fun windowChanged(){
            if(lockedToApp && !ui.hasCallbacks(watch)) ui.postDelayed(watch,420)
        }
        private fun clearRequest() {
            gate.reset()
            ui.removeCallbacks(deadline)
            pending?.cancel()
            pending=null
        }
        private fun retry(message:String) {
            clearRequest()
            panel.show("PAUSED",message,"Try again",::read)
        }
        private fun read() {
            if(session!==this || pending!=null) return
            if(!screen.unlocked()) return stopRide()
            if(!screen.isCurrent()) {
                if(lockedToApp) return stopRide()
                return retry("Open $label, then tap Try again.")
            }
            lockedToApp=true
            if(steps.size>=Guide.MAX_STEPS) {
                panel.show("LIMIT REACHED","12 steps completed. Start a new ride to continue.","Finish",::stopRide)
                return
            }
            val frame=screen.frame() ?: return retry("No readable controls or a private screen. Navigate manually, then retry.")
            val token=gate.begin(frame)
            panel.show(title,"Reading ${frame.items.size} labels · ${profile.provider.label}\n$goal")
            try {
                val system=if(readOnly) Guide.reading else Guide.instructions(frame)
                val input=if(readOnly) Guide.question(goal,frame) else Guide.prompt(goal,steps,frame)
                pending=Inference.ask(this@RideControls,profile,system,input,
                    if(profile.provider==Provider.DEVICE) 160 else 1024){ result ->
                    if(session!==this) return@ask
                    pending=null
                    ui.removeCallbacks(deadline)
                    if(!screen.isCurrent()){ stopRide(); return@ask }
                    if(readOnly) {
                        gate.reset()
                        result.onSuccess { panel.show("READ ONLY",it.take(800),"Finish",::stopRide) }
                            .onFailure { retry(it.message ?: "Model error.") }
                        return@ask
                    }
                    val proposal=try { Guide.parse(result.getOrThrow(),frame) }
                    catch(e:Exception){ retry(e.message ?: "Model error."); return@ask }
                    if(!gate.offer(token,proposal,screen.frame())) {
                        retry("The screen changed. Refresh for a new step.")
                        return@ask
                    }
                    val desc=proposal.summary(frame)
                    when(proposal.action) {
                        "done" -> panel.show("MODEL REPLY",desc,"Finish",::stopRide)
                        "ask" -> panel.show("YOUR TURN",desc,"Read again",::read)
                        else -> panel.show(title,desc,"Apply",{
                            if(session===this) approve(token,proposal,desc)
                        },::read,frame.items.getOrNull(proposal.id-1)?.bounds)
                    }
                }
                ui.postDelayed(deadline,120000L)
            } catch(e:Exception){ retry(e.message ?: "Provider unavailable.") }
        }
        private fun approve(token:Long,proposal:Proposal,display:String) {
            if(readOnly || !screen.isCurrent()) return stopRide()
            if(!screen.apply(token,gate)) return retry("Screen changed or action refused. Check the result before retrying.")
            steps+=if(proposal.action=="type") "Filled one field" else display
            panel.show("STEP ${steps.size}","Checking the next screen…")
            ui.postDelayed({ if(session===this) read() },850L)
        }
        fun close() {
            clearRequest()
            ui.removeCallbacksAndMessages(null)
            panel.close()
            Inference.release()
        }
    }
}
