package cn.nahida.assistant

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.math.*

private data class Preview(val image:Bitmap?,val route:List<Step>,val nearest:String,val issue:String?)

@Composable fun RouteDialog(lib:Library,route:Route,close:()->Unit,choose:()->Unit) {
    var view by remember(route){mutableStateOf<Preview?>(null)}
    var failed by remember(route){mutableStateOf(false)}
    LaunchedEffect(route){
        try{ view=withContext(Dispatchers.IO){
            val path=parseRoute(lib.route(route.id))
            val first=path.first().pos
            val map=lib.layers.firstOrNull{it.covers(first)}
            val img=map?.let{
                val src=lib.tile(it)
                val d=path.take(60).maxOf { s->s.pos.distance(first) }
                val side=(2*d*it.scale/5+160).toInt().coerceIn(220,1200)
                val bitmap=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(bitmap).drawBitmap(src,side/2f-it.x(first).toFloat(),side/2f-it.y(first).toFloat(),null)
                src.recycle();bitmap
            }
            val pts=JSONObject(lib.text("tp.json")).getJSONArray("data").getJSONObject(0).getJSONArray("points")
            val nearest=(0 until pts.length()).map{pts.getJSONObject(it)}.filter{it.has("position")}.minByOrNull{
                val a=it.getJSONArray("position")
                Point(a.getDouble(0),a.getDouble(2)).distance(first)
            }
            val name=nearest?.let{it.optString("country")+" · "+it.optJSONArray("areas")?.optString(0).orEmpty()+" "+it.optString("name")}.orEmpty()
            val issue=runCatching{validateRoute(path)}.exceptionOrNull()?.message
            Preview(img,path,name,issue)
        } }catch(e:Exception){ failed=true }
    }
    AlertDialog(onDismissRequest=close,title={Text(route.title.substringAfterLast('/'),fontSize=18.sp)},text={
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            val data=view
            if(failed) Text("无法读取此路线") else if(data==null) CircularProgressIndicator()
            else {
                val map=lib.layers.firstOrNull{it.covers(route.start)}
                val tile=data.image
                if(tile!=null&&map!=null) {
                    val image=remember(tile){tile.asImageBitmap()}
                    Canvas(Modifier.fillMaxWidth().aspectRatio(1.3f)){
                        val scale=size.minDimension/tile.width
                        val offset=IntOffset(((size.width-size.minDimension)/2).roundToInt(),0)
                        drawImage(image,dstOffset=offset,dstSize=IntSize(size.minDimension.toInt(),size.minDimension.toInt()))
                        val pts=data.route.map{center+Offset(((route.start.x-it.pos.x)*map.scale/5*scale).toFloat(),((route.start.y-it.pos.y)*map.scale/5*scale).toFloat())}
                        clipRect {
                        pts.zipWithNext().forEach{(a,b)->drawLine(Color.White,a,b,6f);drawLine(Color(0xff174e43),a,b,3f)}
                        pts.forEach{drawCircle(Color(0xffffe08d),4f,it)}
                        drawCircle(Color.White,12f,center);drawCircle(Color(0xff187856),8f,center) }
                    }
                }
                Text("附近传送点  ${data.nearest}\n起点  ${route.start.x.toInt()}, ${route.start.y.toInt()}   ·   ${route.size} 个点")
                Text(data.issue?:"请先传送到起点附近，并将小地图设置为固定方向。绿点为起点。",color=if(data.issue==null)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
        }
    },confirmButton={TextButton(choose,enabled=view!=null&&view?.issue==null){Text("选用路线")}},dismissButton={TextButton(close){Text("关闭")}})
}
