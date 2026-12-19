package dev.redride

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import kotlin.math.roundToInt
import kotlin.math.sin

internal object Ink {
    val base=0xff0c0c10.toInt()
    val panel=0xff19191f.toInt()
    val soft=0xff24242d.toInt()
    val edge=0xff34343e.toInt()
    val muted=0xffb0afb9.toInt()
    val red=0xffff535b.toInt()
    val pink=0xffff858c.toInt()
    val white=0xfff9f8fb.toInt()
    val green=0xff89e0bc.toInt()
    val medium=Typeface.create("sans-serif-medium",Typeface.NORMAL)
}
internal fun Context.dp(v:Int)=(resources.displayMetrics.density*v).roundToInt()
internal fun Context.round(color:Int,radius:Int=16,stroke:Int=0)=GradientDrawable().apply {
    setColor(color)
    cornerRadius=dp(radius).toFloat()
    if(stroke!=0) setStroke(dp(1),stroke)
}
internal fun View.pad(x:Int,y:Int=x)=setPadding(context.dp(x),context.dp(y),context.dp(x),context.dp(y))
internal fun Context.column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
internal fun Context.row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
internal fun Context.card()=column().apply { pad(16); background=round(Ink.panel,21,Ink.edge) }
internal fun Context.label(value:String,size:Int=15,color:Int=Ink.white,strong:Boolean=false)=TextView(this).apply {
    text=value
    textSize=size.toFloat()
    setTextColor(color)
    if(strong) typeface=Ink.medium
    includeFontPadding=false
    setLineSpacing(dp(2).toFloat(),1f)
}
internal fun Context.tag(text:String)=label(text,11,Ink.muted,true).apply { letterSpacing=.13f }
internal fun Context.button(title:String,primary:Boolean=false,action:()->Unit)=Button(this).apply {
    text=title
    isAllCaps=false
    typeface=Ink.medium
    textSize=15f
    letterSpacing=0f
    setTextColor(Ink.white)
    minimumWidth=0
    minWidth=0
    minHeight=dp(48)
    minimumHeight=dp(48)
    pad(12,9)
    background=RippleDrawable(ColorStateList.valueOf(0x35ffffff),round(if(primary) 0xffcd2334.toInt() else Ink.soft,15),null)
    setOnClickListener { action() }
}
internal fun Context.field(placeholder:String,multiline:Boolean=false,secret:Boolean=false,limit:Int=512)=EditText(this).apply {
    isSingleLine=!multiline
    hint=placeholder
    filters=arrayOf(InputFilter.LengthFilter(limit))
    inputType=InputType.TYPE_CLASS_TEXT or when {
        secret -> InputType.TYPE_TEXT_VARIATION_PASSWORD
        multiline -> InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        else -> InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    isSaveEnabled=false
    imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or if(multiline) 0 else EditorInfo.IME_ACTION_DONE
    setTextColor(Ink.white)
    setHintTextColor(0xff9998a6.toInt())
    textSize=if(multiline) 21f else 15f
    typeface=Typeface.DEFAULT
    if(multiline) {
        minLines=3
        maxLines=6
        gravity=Gravity.TOP or Gravity.START
        background=null
        pad(0,8)
    } else { background=round(Ink.base,14,Ink.edge); pad(13,13) }
}
internal fun <V:View> LinearLayout.place(view:V,top:Int=0,width:Int=-1,height:Int=-2,weight:Float=0f,left:Int=0):V {
    fun px(x:Int)=if(x<=0) x else context.dp(x)
    addView(view,LinearLayout.LayoutParams(px(width),px(height),weight).apply {
        topMargin=context.dp(top)
        marginStart=context.dp(left)
    })
    return view
}
internal fun <V:View> LinearLayout.grow(view:V,left:Int=0):V=place(view,width=0,weight=1f,left=left)
internal fun Context.sheet(view:View)=ScrollView(this).apply {
    isVerticalScrollBarEnabled=false
    overScrollMode=View.OVER_SCROLL_IF_CONTENT_SCROLLS
    addView(view,ViewGroup.LayoutParams(-1,-2))
}

internal class Signal(ctx:Context):View(ctx) {
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; strokeCap=Paint.Cap.ROUND }
    private val line=Path()
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        if(w>0 && h>0) pen.shader=LinearGradient(0f,0f,w.toFloat(),h.toFloat(),
            intArrayOf(0x00ff535b,Ink.red,0xffffa6a9.toInt(),Ink.red),floatArrayOf(0f,.35f,.7f,1f),Shader.TileMode.CLAMP)
    }
    override fun onDraw(canvas:Canvas) {
        for(k in 0..11) {
            line.reset()
            for(i in 0..80) {
                val t=i/80f
                val amp=sin(t*Math.PI)*(.22+.016*k)
                val y=height*(.5+amp*sin(t*10+k*.19)+(k-5.5)*.013)
                if(i==0) line.moveTo(0f,y.toFloat()) else line.lineTo(t*width,y.toFloat())
            }
            pen.alpha=70+15*k
            pen.strokeWidth=resources.displayMetrics.density*if(k==11) 1.9f else .85f
            canvas.drawPath(line,pen)
        }
    }
}
