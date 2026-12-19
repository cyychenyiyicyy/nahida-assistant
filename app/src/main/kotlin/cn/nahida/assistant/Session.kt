package cn.nahida.assistant

import kotlin.math.*

fun Plan.forMission(solo:Mission?)=if(solo==null)this else copy(queue=listOf(solo))
val Mission.counted get()=this in setOf(Mission.DOMAIN,Mission.BOSS,Mission.COMBAT,Mission.EAT,Mission.WOOD)

fun initialMode(target:Mode,confirmed:Boolean)=
    if(target==Mode.TASK && !confirmed)Mode.LOGIN else target

// Layout at desktop resolution and scale the host, as in March7th WebCloudHost.
data class DisplayBox(val w:Int,val h:Int,val scale:Float,val left:Int,val top:Int)
fun displayBox(width:Int,height:Int,desktop:Boolean):DisplayBox {
    val w=width.coerceAtLeast(1)
    val h=height.coerceAtLeast(1)
    if(!desktop) return DisplayBox(w,h,1f,0,0)
    val fit=min(w.toDouble(),h*16.0/9).roundToInt().coerceAtLeast(1)
    val layout=max(1920,fit)
    return DisplayBox(layout,(layout*9.0/16).roundToInt(),fit.toFloat()/layout,
        (w-fit)/2,((h-fit*9.0/16)/2).roundToInt().coerceAtLeast(0))
}

data class Crop(val left:Int,val top:Int,val right:Int,val bottom:Int)
fun streamCrop(x:Int,y:Int,w:Int,h:Int,box:List<Double>):Crop?{
    if(w<1||h<1||box.size!=4||box.any{!it.isFinite()})return null
    val (l,t,r,b)=box
    // A few CSS pixels of rounding are normal at fractional display scales.
    if(r<=0||b<=0||l<-.02||t<-.02||l+r>1.02||t+b>1.02)return null
    fun px(v:Double)=x+(w*v.coerceIn(0.0,1.0)).roundToInt()
    fun py(v:Double)=y+(h*v.coerceIn(0.0,1.0)).roundToInt()
    return Crop(px(l),py(t),px(l+r),py(t+b)).takeIf{it.right>it.left && it.bottom>it.top}
}
