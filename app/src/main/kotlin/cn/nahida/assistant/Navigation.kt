package cn.nahida.assistant

import android.graphics.Bitmap
import org.json.JSONObject
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.features2d.SIFT
import org.opencv.features2d.DescriptorMatcher
import org.opencv.imgproc.Imgproc
import org.opencv.imgcodecs.Imgcodecs
import java.io.Closeable
import java.nio.*
import kotlin.math.*

data class Anchor(val id:Int,val kind:String,val name:String,val country:String,val area:String,val pos:Point,val rewards:String){
    val farm get()=kind in listOf("MasteryDomain","BlessDomain","ForgeryDomain","TrounceDomain")
}
fun readAnchors(raw:String):List<Anchor> {
    val scenes=JSONObject(raw).getJSONArray("data")
    return buildList {
        for(i in 0 until scenes.length()){
            val scene=scenes.getJSONObject(i)
            if(scene.optString("mapName")!="Teyvat")continue
            val points=scene.getJSONArray("points")
            for(j in 0 until points.length()){
                val a=points.getJSONObject(j)
                val xyz=a.optJSONArray("position")?:continue
                if(xyz.length()<3)continue
                val drops=a.optJSONArray("rewards")
                add(Anchor(a.getInt("id"),a.optString("type"),a.optString("name"),a.optString("country"),
                    a.optJSONArray("areas")?.optString(0).orEmpty(),Point(xyz.getDouble(2),xyz.getDouble(0)),
                    (0 until (drops?.length()?:0)).joinToString(" · "){drops!!.optString(it)}))
            }
        }
    }
}
fun Library.nearest(p:Point)=anchors.filter{it.kind!="Other"}.minBy{p.distance(it.pos)}

// BetterGI 256-level Teyvat features. The desktop map is north-up with uniform zoom.
data class MapProjection(val scale:Double,val offset:Point) {
    fun screen(p:Point)=Point((offset.x-p.x*scale)/480,(offset.y-p.y*scale)/270)
    fun center()=Point((offset.x-240)/scale,(offset.y-135)/scale)
}
data class Pairing(val world:Point,val view:Point)
fun project(pairs:List<Pairing>):MapProjection? {
    if(pairs.size<6)return null
    var best=listOf<Pairing>()
    for(i in pairs.indices)for(j in 0 until i){
        val a=pairs[i];val b=pairs[j]
        val baseline=a.world.distance(b.world)
        if(baseline<50)continue
        val scale=a.view.distance(b.view)/baseline
        if(scale !in .025..2.5)continue
        val ox=a.view.x+a.world.x*scale;val oy=a.view.y+a.world.y*scale
        val matches=pairs.filter{hypot(it.view.x+it.world.x*scale-ox,it.view.y+it.world.y*scale-oy)<2.6}
        if(matches.size>best.size)best=matches
        if(best.size>pairs.size*.85)break
    }
    if(best.size<6 || best.size<pairs.size*.15)return null
    val wx=best.map{it.world.x}.average();val wy=best.map{it.world.y}.average()
    val vx=best.map{it.view.x}.average();val vy=best.map{it.view.y}.average()
    val variance=best.sumOf{(it.world.x-wx).pow(2)+(it.world.y-wy).pow(2)}
    if(variance<2000)return null
    val scale=best.sumOf{(wx-it.world.x)*(it.view.x-vx)+(wy-it.world.y)*(it.view.y-vy)}/variance
    if(scale !in .025..2.5)return null
    return MapProjection(scale,Point(vx+wx*scale,vy+wy*scale))
}

class WorldMap(lib:Library):Closeable {
    private val points=ByteBuffer.wrap(lib.ctx.assets.open("maps/Teyvat_0_256_SIFT.kp.bin").use{it.readBytes()}).order(ByteOrder.LITTLE_ENDIAN)
    private val descriptors=Mat()
    private val matcher=DescriptorMatcher.create(DescriptorMatcher.FLANNBASED)
    private val sift=SIFT.create(950)
    init {
        val bytes=lib.ctx.assets.open("maps/Teyvat_0_256_SIFT.mat.png").use{it.readBytes()}
        val buffer=Mat(1,bytes.size,CvType.CV_8UC1)
        buffer.put(0,0,bytes)
        val desc=Imgcodecs.imdecode(buffer,Imgcodecs.IMREAD_GRAYSCALE)
        buffer.release()
        check(desc.rows()*28==points.limit() && desc.cols()==128){"大地图描述子损坏"}
        desc.convertTo(descriptors,CvType.CV_32F)
        desc.release()
        matcher.add(listOf(descriptors));matcher.train()
    }
    fun locate(b:Bitmap):MapProjection? {
        val gray=Mat();val mask=Mat();val found=MatOfKeyPoint();val q=Mat()
        val matches=mutableListOf<MatOfDMatch>()
        try{
            Utils.bitmapToMat(b,gray)
            Imgproc.cvtColor(gray,gray,Imgproc.COLOR_RGBA2GRAY)
            Imgproc.resize(gray,gray,Size(480.0,270.0),0.0,0.0,Imgproc.INTER_AREA)
            sift.detectAndCompute(gray,mask,found,q)
            if(q.empty())return null
            matcher.knnMatch(q,matches,2)
            val keypoints=found.toArray()
            val pairs=matches.mapNotNull{ row->
                val m=row.toArray()
                if(m.size!=2 || m[0].distance>=.75*m[1].distance)return@mapNotNull null
                val at=keypoints[m[0].queryIdx].pt
                val n=m[0].trainIdx*28
                val world=Point((4096.0-points.getFloat(n))*4,(3072.0-points.getFloat(n+4))*4)
                m[0].distance to Pairing(world,Point(at.x,at.y))
            }.sortedBy{it.first}.take(70).map{it.second}
            return project(pairs)
        }finally{
            matches.forEach{it.release()};gray.release();found.release();mask.release();q.release()
        }
    }
    override fun close(){matcher.clear();sift.clear();descriptors.release()}
}
