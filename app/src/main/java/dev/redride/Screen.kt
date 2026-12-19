package dev.redride

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Bundle
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Window

/** Joyride window targeting restricted to the chosen app, without IME or raw touches. */
internal class Screen(private val ax:AccessibilityService,private val target:String) {
    private data class Entry(val node:Node,val item:Item)
    private data class Capture(val frame:Frame,val entries:List<Entry>)
    private val power=ax.getSystemService(PowerManager::class.java)!!
    private val keyguard=ax.getSystemService(KeyguardManager::class.java)!!
    fun unlocked()=power.isInteractive && !keyguard.isKeyguardLocked
    private fun focused():Window? {
        if(!unlocked() || !WindowPolicy.allowed(target,ax.packageName)) return null
        return ax.windows.firstOrNull { it.isFocused && it.displayId==0 && it.type==Window.TYPE_APPLICATION }
    }
    fun isCurrent()=runCatching { focused()?.root?.packageName?.toString()==target }.getOrDefault(false)
    @Suppress("DEPRECATION")
    private fun capture():Capture? {
        val w=focused() ?: return null
        val root=w.root ?: return null
        if(root.packageName?.toString()!=target) return null
        val editor=root.findFocus(Node.FOCUS_INPUT)
        if(editor?.isPassword==true || WindowPolicy.sensitive(editor?.inputType ?: 0)) return null
        val list=mutableListOf<Entry>()
        val visible=Rect().also { w.getBoundsInScreen(it) }
        var budget=180
        var password=false
        var remaining=2300
        fun visit(n:Node,path:String,depth:Int):String {
            if(budget--<=0 || depth>24 || password) return ""
            if(n.windowId!=w.id || n.packageName?.toString()!=target) return ""
            if(n.isPassword || WindowPolicy.sensitive(n.inputType)){ password=true; return "" }
            val rect=Rect().also { n.getBoundsInScreen(it) }
            val id=n.viewIdResourceName.orEmpty()
            val field=n.isEditable
            val label=if(field) n.hintText ?: n.contentDescription else n.text ?: n.contentDescription ?: n.hintText
            val name=label?.toString()?.clean().orEmpty()
            val labels=mutableListOf<String>()
            if(!field) {
                for(i in 0 until minOf(n.childCount,80)){
                    if(budget<=0 || password) break
                    val child=n.getChild(i) ?: continue
                    val text=visit(child,"$path.$i",depth+1)
                    if(text.isNotBlank() && labels.size<3 && text !in labels) labels.add(text)
                }
            }
            if(!n.isVisibleToUser || !rect.intersect(visible) || rect.isEmpty) return ""
            val actions=mutableListOf<String>()
            val supported=n.actionList.map { it.id }
            if(n.isEnabled) {
                if(Node.ACTION_CLICK in supported && n.isClickable && !field) actions+="tap"
                if(Node.ACTION_SET_TEXT in supported && field && (n.text.isNullOrEmpty() || n.isShowingHintText)) actions+="type"
                if(Node.ACTION_SCROLL_FORWARD in supported) actions+="forward"
                if(Node.ACTION_SCROLL_BACKWARD in supported) actions+="backward"
            }
            val spoken=(if(name.isNotBlank()) name else if(n.isScrollable) "List" else labels.joinToString(" ")).take(64)
            val fallback=id.substringAfterLast('/').clean().ifBlank { if(field) "Text field" else "Control" }
            val title=spoken.ifBlank { fallback }+when {
                n.isCheckable -> if(n.isChecked) " (on)" else " (off)"
                n.isSelected -> " (selected)"
                else -> ""
            }
            if((actions.isNotEmpty() || name.isNotBlank()) && list.size<Guide.MAX_ITEMS && remaining>=title.length) {
                list.add(Entry(n,Item(title,actions,Bounds(rect.left,rect.top,rect.right,rect.bottom),id,path)))
                remaining-=title.length
            }
            return spoken
        }
        visit(root,"0",0)
        if(password || list.isEmpty()) return null
        val after=focused() ?: return null
        if(after.id!=w.id || after.root?.packageName?.toString()!=target) return null
        return Capture(Frame(target,w.id,list.map{it.item}),list)
    }
    fun frame():Frame?=runCatching { capture()?.frame }.getOrNull()
    fun apply(token:Long,gate:TurnGate):Boolean=runCatching {
        val next=capture()
        val proposal=gate.take(token,next?.frame) ?: return false
        if(next==null || !isCurrent()) return false
        if(proposal.action=="back") return ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        val node=next.entries.getOrNull(proposal.id-1)?.node ?: return false
        if(!node.refresh() || node.packageName?.toString()!=target || node.windowId!=next.frame.window ||
            !node.isVisibleToUser || !node.isEnabled || node.isPassword || WindowPolicy.sensitive(node.inputType)) return false
        when(proposal.action) {
            "tap" -> node.isClickable && !node.isEditable && node.performAction(Node.ACTION_CLICK)
            "forward" -> node.performAction(Node.ACTION_SCROLL_FORWARD)
            "backward" -> node.performAction(Node.ACTION_SCROLL_BACKWARD)
            "type" -> node.isEditable && (node.text.isNullOrEmpty() || node.isShowingHintText) &&
                node.performAction(Node.ACTION_SET_TEXT,Bundle().apply {
                    putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,proposal.text)
                })
            else -> false
        }
    }.getOrDefault(false)
    private fun String.clean()=replace(Regex("[\\u0000-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069\\s]+")," ").trim().take(64)
}
