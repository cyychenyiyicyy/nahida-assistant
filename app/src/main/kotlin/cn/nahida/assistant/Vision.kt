package cn.nahida.assistant

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.tasks.await
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.io.Closeable
import kotlin.math.*

data class Hit(val text:String,val at:Point)
private fun Bitmap.gray():Mat {
    val m=Mat()
    Utils.bitmapToMat(this,m)
    Imgproc.cvtColor(m,m,Imgproc.COLOR_RGBA2GRAY)
    return m
}

class Sight(private val lib:Library):Closeable {
    private val templates=mutableMapOf<String,Mat>()
    private val ocr=TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    suspend fun read(frame:Bitmap):List<Hit> {
        val result=ocr.process(InputImage.fromBitmap(frame,0)).await()
        return result.textBlocks.flatMap { it.lines }.mapNotNull{line->
            line.boundingBox?.let {box->Hit(line.text.replace(" ",""),Point(box.exactCenterX().toDouble()/frame.width,box.exactCenterY().toDouble()/frame.height))}
        }
    }
    fun find(frame:Bitmap,name:String,x:Double,y:Double,right:Double,bottom:Double,
             threshold:Double=.79,mobile:Boolean=false):Point? {
        val template=templates.getOrPut(name){
            val img=lib.ctx.assets.open("$name.png").use{requireNotNull(BitmapFactory.decodeStream(it))}
            img.gray().also{img.recycle()}
        }
        val left=(x*frame.width).toInt()
        val top=(y*frame.height).toInt()
        val area=Bitmap.createBitmap(frame,left,top,(right*frame.width).toInt()-left,(bottom*frame.height).toInt()-top)
        val gray=area.gray()
        if(area!==frame)area.recycle()
        val resized=Mat()
        val result=Mat()
        var best=threshold
        var hit:Point?=null
        try {
            val scale=frame.height/(if(mobile)1904.0 else 1080.0)
            val factors=if(mobile) doubleArrayOf(1.0,1.12,.89,1.24) else doubleArrayOf(1.0,.95,1.05)
            for(factor in factors) {
                Imgproc.resize(template,resized,Size(),scale*factor,scale*factor,Imgproc.INTER_AREA)
                if(resized.width()>gray.width()||resized.height()>gray.height())continue
                Imgproc.matchTemplate(gray,resized,result,Imgproc.TM_CCOEFF_NORMED)
                val value=Core.minMaxLoc(result)
                if(value.maxVal>best){
                    best=value.maxVal
                    hit=Point((left+value.maxLoc.x+resized.width()/2.0)/frame.width,(top+value.maxLoc.y+resized.height()/2.0)/frame.height)
                }
            }
        } finally {gray.release();resized.release();result.release()}
        return hit
    }
    fun field(b:Bitmap)=find(b,"paimon_menu",.0,.0,.19,.21,.72)!=null || find(b,"Paimon",.0,.0,.19,.21,.78)!=null
    fun domain(b:Bitmap)=find(b,"in_domain",.0,.0,.3,.26,.77)!=null
    fun interact(b:Bitmap)=find(b,"F",.46,.26,.77,.86,.78)!=null
    suspend fun assist(b:Bitmap,talk:Boolean,pick:Boolean):Point? {
        // BetterGI Pocket AutoSkip uses history as a scene gate, then locates an option bubble.
        if(find(b,"talk_history",.0,.0,.38,.17,.73,true)!=null) {
            if(!talk)return null
            val bubble=find(b,"chat_icon",.48,.12,.95,.86,.79,true)
            return bubble?.copy(x=min(.92,bubble.x+.06)) ?: Point(.5,.89)
        }
        if(!pick||find(b,"main_paimon",.0,.0,.18,.19,.74,true)==null) return null
        val rows=read(b).filter{it.at.x in .605.. .82 && it.at.y in .38.. .69}
        if(rows.any{Regex("对话|烹饪|调查|进入|开启|传送|合成|挑战|交互|钓鱼|使用|离开|购买|支付|领取|确认|兑换|交付|坐下|阅读").containsMatchIn(it.text)})return null
        // Match a known material from the offline route index rather than tapping an empty HUD.
        return rows.firstOrNull { it.text.length>=2 && materials.contains(it.text) }?.at
    }
    fun isMaterial(text:String)=text in materials
    private val materials by lazy {
        lib.routes.map{it.material}.toSet()+
            setOf("薄荷","甜甜花","树莓","日落果","松果","苹果","禽肉","兽肉","蘑菇","琉璃袋","水晶块","白铁块","铁块","魔晶块","清心","甜甜花","落落莓","风车菊","胡萝卜","鸟蛋","莲蓬","海草","晶核")
    }
    override fun close() {templates.values.forEach{it.release()};ocr.close()}
}

// BetterGI 1080p minimap center (168,125), inner 156 pixels → 52 px on the 1:5 color atlas.
class Locator(private val lib:Library):Closeable {
    private var atlas:Mat?=null
    private var layer:Layer?=null
    private fun switch(to:Layer):Mat {
        if(layer==to)return atlas!!
        atlas?.release()
        val bitmap=lib.tile(to)
        return bitmap.gray().also{bitmap.recycle();atlas=it;layer=to}
    }
    fun position(b:Bitmap,near:Point):Point? {
        val crop=Bitmap.createBitmap(b,b.width*90/1920,b.height*47/1080,b.width*156/1920,b.height*156/1080)
        val gray=crop.gray()
        crop.recycle()
        val sample=Mat()
        val mask=Mat.zeros(52,52,CvType.CV_8UC1)
        val output=Mat()
        var best=.64
        var hit:Point?=null
        try{
            Imgproc.resize(gray,sample,Size(52.0,52.0),0.0,0.0,Imgproc.INTER_AREA)
            Imgproc.circle(mask,org.opencv.core.Point(26.0,26.0),25,Scalar(255.0),-1)
            Imgproc.circle(mask,org.opencv.core.Point(26.0,26.0),6,Scalar(0.0),-1)
            val candidates=lib.layers.filter{it.covers(near)}.sortedBy{if(it==layer)0 else 1}.take(6)
            for(l in candidates){
                val map=switch(l)
                val r=(l.scale*55/5).roundToInt()+26
                val x=l.x(near).roundToInt();val y=l.y(near).roundToInt()
                val left=max(0,x-r);val top=max(0,y-r)
                val area=map.submat(top,min(map.rows(),y+r),left,min(map.cols(),x+r))
                try {
                    Imgproc.matchTemplate(area,sample,output,Imgproc.TM_CCOEFF_NORMED,mask)
                    Core.patchNaNs(output,0.0)
                    val match=Core.minMaxLoc(output)
                    if(match.maxVal in best..1.0001){
                        best=match.maxVal
                        hit=Point(l.left-(left+match.maxLoc.x+26)*5/l.scale,l.top-(top+match.maxLoc.y+26)*5/l.scale)
                        if(best>.8)break
                    }
                }finally{area.release()}
            }
            return hit
        }finally{gray.release();mask.release();sample.release();output.release()}
    }
    override fun close(){atlas?.release()}
}
