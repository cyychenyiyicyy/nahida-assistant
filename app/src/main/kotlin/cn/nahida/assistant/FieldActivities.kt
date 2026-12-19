package cn.nahida.assistant

import android.graphics.Bitmap
import android.graphics.Color
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.abs

// BetterGI AutoMusicGameTask, reference lane centers at 1920×1080.
val lanes = listOf("a" to 417,"s" to 628,"d" to 844,"j" to 1061,"k" to 1277,"l" to 1493)
fun activeNotes(frame:Bitmap)=lanes.filter{(_,x)->
    Color.blue(frame.getPixel(frame.width*x/1920,frame.height*921/1080))<220
}.map{it.first}.toSet()

fun lowHp(frame:Bitmap):Boolean {
    for(y in 963..996 step 3) {
        var count=0
        for(x in 815..900 step 3) {
            val pixel=frame.getPixel(x*frame.width/1920,y*frame.height/1080)
            if(Color.red(pixel)>177 && Color.green(pixel)<112 && Color.blue(pixel)<108)count++
        }
        if(count>=7)return true
    }
    return false
}

// AutoFishingImageRecognition: identify aligned yellow components of the tension gauge.
fun fishingPull(b:Bitmap):Boolean? {
    val top=Bitmap.createBitmap(b,b.width/4,0,b.width/2,b.height/3)
    val mat=Mat();val hierarchy=Mat()
    val shapes=mutableListOf<MatOfPoint>()
    try{
        Utils.bitmapToMat(top,mat)
        Imgproc.cvtColor(mat,mat,Imgproc.COLOR_RGBA2RGB)
        Imgproc.cvtColor(mat,mat,Imgproc.COLOR_RGB2HSV_FULL)
        Core.inRange(mat,Scalar(38.0,40.0,240.0),Scalar(47.0,108.0,255.0),mat)
        Imgproc.findContours(mat,shapes,hierarchy,Imgproc.RETR_EXTERNAL,Imgproc.CHAIN_APPROX_SIMPLE)
        val boxes=shapes.map{Imgproc.boundingRect(it)}.filter{it.width>=3 && it.height in 6..48}
        val widest=boxes.maxByOrNull{it.width}?:return null
        val bars=boxes.filter{abs(it.height-widest.height)<widest.height/3.0 && abs(it.y+it.height/2-widest.y-widest.height/2)<widest.height/4.0}.sortedBy{it.x}
        if(bars.size !in 2..3||widest.width<15)return null
        if(bars.size==2)return bars.first().width<bars.last().width
        return bars.first().width>bars.last().width
    } finally {top.recycle();shapes.forEach{it.release()};mat.release();hierarchy.release()}
}
