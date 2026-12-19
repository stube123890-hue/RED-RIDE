package dev.redride

import android.content.Context
import android.graphics.PixelFormat
import android.view.*
import android.view.WindowManager.LayoutParams
import android.view.WindowManager.LayoutParams.*
import android.widget.*

/** Adapted Joyride overlay. Only the small review panel can receive touches. */
internal class RidePanel(private val ctx:Context,private val stop:()->Unit):AutoCloseable {
    private val wm=ctx.getSystemService(WindowManager::class.java)!!
    private val bar=ctx.card().apply {
        pad(12,10)
        background=ctx.round(0xff141419.toInt(),19,0xff80343c.toInt())
        filterTouchesWhenObscured=true
    }
    private val origin=ctx.tag("RED RIDE").apply { setTextColor(Ink.pink); isSingleLine=true }
    private val detail=ctx.label("",15).apply { accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val actions=ctx.row()
    private val params=LayoutParams(WRAP_CONTENT,WRAP_CONTENT,TYPE_ACCESSIBILITY_OVERLAY,
        FLAG_NOT_FOCUSABLE or FLAG_SECURE,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y=ctx.dp(10)
        title="RED RIDE session"
    }
    private var above=true
    private var pointer:View?=null
    private var open=false
    fun attach() {
        val bounds=wm.currentWindowMetrics.bounds
        params.width=minOf(ctx.dp(400),bounds.width()-ctx.dp(20))
        val header=bar.place(ctx.row())
        header.grow(origin)
        val move=ctx.button("Move"){
            above=!above
            params.gravity=(if(above) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            runCatching{ wm.updateViewLayout(bar,params) }.onFailure { stop() }
        }
        header.place(move,width=-2)
        header.place(ctx.button("Stop",true,stop).apply { filterTouchesWhenObscured=true },width=-2,left=6)
        bar.place(ctx.sheet(detail),6,height=minOf(104,maxOf(48,(bounds.height()/ctx.resources.displayMetrics.density/5).toInt())))
        bar.place(actions,5)
        wm.addView(bar,params)
        open=true
    }
    private fun clearPointer(){
        pointer?.let { if(it.parent!=null) runCatching { wm.removeViewImmediate(it) } }
        pointer=null
    }
    private fun highlight(b:Bounds) {
        val v=View(ctx).apply {
            background=ctx.round(0x17ff535b,9).apply { setStroke(ctx.dp(2),Ink.red) }
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val rect=LayoutParams(b.right-b.left,b.bottom-b.top,TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCHABLE or FLAG_LAYOUT_IN_SCREEN or FLAG_SECURE,PixelFormat.TRANSLUCENT)
        rect.setFitInsetsTypes(0)
        @Suppress("RtlHardcoded")
        rect.gravity=Gravity.TOP or Gravity.LEFT
        rect.x=b.left
        rect.y=b.top
        rect.title="RED RIDE target"
        runCatching { wm.addView(v,rect); pointer=v }
    }
    fun show(title:String,message:String,primary:String?=null,tap:(()->Unit)?=null,
             refresh:(()->Unit)?=null,rect:Bounds?=null) {
        if(!open) return
        clearPointer()
        origin.text=title
        detail.text=message
        (detail.parent as? ScrollView)?.scrollTo(0,0)
        actions.removeAllViews()
        if(refresh!=null) actions.grow(ctx.button("Refresh",false,refresh).apply { filterTouchesWhenObscured=true })
        if(primary!=null && tap!=null)
            actions.grow(ctx.button(primary,true,tap).apply { filterTouchesWhenObscured=true },if(refresh!=null) 8 else 0)
        actions.visibility=if(actions.childCount==0) View.GONE else View.VISIBLE
        if(rect!=null) highlight(rect)
    }
    override fun close(){
        open=false
        clearPointer()
        if(bar.parent!=null) runCatching { wm.removeViewImmediate(bar) }
    }
}
