package cn.nahida.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipInputStream

data class Route(val id:Int,val title:String,val size:Int,val start:Point,val nation:String,val material:String) { val kind get()=title.substringBefore('/') }
data class Layer(val id:String,val left:Double,val top:Double,val scale:Double,val floor:Int,val w:Int,val h:Int) {
    fun x(p:Point)=(left-p.x)*scale/5
    fun y(p:Point)=(top-p.y)*scale/5
    fun covers(p:Point)=x(p) in 26.0..w-26.0 && y(p) in 26.0..h-26.0
}
data class Plan(val queue:List<Mission>,val repeat:Int,val party:String,val script:String,val routeId:Int,val section:Int=0,val domainId:Int=0,val guild:String="蒙德",val recommend:Boolean=true,val allLegs:Boolean=false)

class Library(val ctx:Context) {
    val prefs=ctx.getSharedPreferences("garden",Context.MODE_PRIVATE)
    fun text(name:String)=ctx.assets.open(name).bufferedReader().use{it.readText()}.removePrefix("\uFEFF")
    val routes by lazy {
        val a=JSONArray(text("routes.json"))
        List(a.length()){i->val r=a.getJSONArray(i);Route(i,r.getString(0),r.getInt(1),Point(r.getDouble(2),r.getDouble(3)),r.getString(4),r.getString(5))}
    }
    val anchors by lazy { readAnchors(text("tp.json")) }
    val elements by lazy {
        val a=JSONArray(text("combat_avatar.json"))
        (0 until a.length()).map{a.getJSONObject(it)}.associate{it.getString("name") to it.optString("elementalType").lowercase()}
    }
    private val characters by lazy {
        val a=JSONArray(text("combat_avatar.json"))
        (0 until a.length()).map{a.getJSONObject(it)}
    }
    private val aliases by lazy {
        buildMap<String,String>{
            characters.forEach{row->
                val name=row.getString("name")
                val list=row.optJSONArray("alias")
                for(i in 0 until (list?.length()?:0))put(list!!.getString(i),name)
                put(name,name)
            }
        }
    }
    fun canonical(actor:String)=aliases[actor]?:actor
    fun cooldown(actor:String?)=characters.firstOrNull{it.optString("name")==actor}?.optDouble("skillCD",0.0)?:0.0
    val avatars by lazy {
        val a=JSONArray(text("combat_avatar.json"))
        (0 until a.length()).map{a.getJSONObject(it).getString("name")}.filter{it!="未知角色"}
    }
    val combat by lazy {
        val j=JSONObject(text("combat.json"))
        j.keys().asSequence().associateWith { j.getString(it) }
    }
    fun route(id:Int):String {
        if(id<0) return ctx.openFileInput("route.json").bufferedReader().use { it.readText() }
        ZipInputStream(ctx.assets.open("routes.zip").buffered()).use { z ->
            while(true) {
                val entry=z.nextEntry ?: error("找不到路线")
                if(entry.name==id.toString()) return z.readBytes().toString(Charsets.UTF_8)
            }
        }
    }
    fun importFile(uri:Uri):String {
        val data=ctx.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer=ByteArray(1024*1024+1)
            var total=0
            while(total<buffer.size) {
                val n=stream.read(buffer,total,buffer.size-total)
                if(n<0) break
                total+=n
            }
            require(total in 1..1024*1024) { "文件应为 1 B 至 1 MiB" }
            String(buffer,0,total,Charsets.UTF_8).removePrefix("\uFEFF")
        } ?: error("无法打开文件")
        return data
    }
    val layers by lazy {
        ctx.assets.list("maps").orEmpty().filter{it.endsWith(".json")}.flatMap { name ->
            val a=JSONArray(text("maps/$name"))
            List(a.length()) { i ->
                val o=a.getJSONObject(i)
                val id=o.getString("LayerId")
                val opt=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                ctx.assets.open("maps/${id}_color.webp").use{ BitmapFactory.decodeStream(it,null,opt) }
                Layer(id,o.getDouble("Left"),o.getDouble("Top"),o.getDouble("Scale"),o.optInt("Floor",0),opt.outWidth,opt.outHeight)
            }
        }.sortedByDescending{it.w*it.h}
    }
    fun tile(layer:Layer):Bitmap=ctx.assets.open("maps/${layer.id}_color.webp").use { requireNotNull(BitmapFactory.decodeStream(it)) }
    fun plan()=Plan(prefs.getString("queue","").orEmpty().split(',').mapNotNull { name -> Mission.entries.find{it.name==name} },
        prefs.getInt("repeat",1).coerceIn(1,20),prefs.getString("party","").orEmpty(),
        prefs.getString("script",DEFAULT_SCRIPT).orEmpty(),prefs.getInt("route",-2),prefs.getInt("section",0),prefs.getInt("domain",0),prefs.getString("guild","蒙德")!!,prefs.getBoolean("recommend",true),prefs.getBoolean("allLegs",false))
    fun save(p:Plan)=prefs.edit().putString("queue",p.queue.joinToString(","){it.name}).putInt("repeat",p.repeat)
        .putString("script",p.script).putString("party",p.party).putInt("route",p.routeId).putInt("section",p.section)
        .putInt("domain",p.domainId).putString("guild",p.guild).putBoolean("recommend",p.recommend)
        .putBoolean("allLegs",p.allLegs).apply()
    fun goal(m:Mission)=prefs.getInt("goal."+m.name,prefs.getInt("repeat",1)).coerceIn(1,20)
    fun setGoal(m:Mission,n:Int)=prefs.edit().putInt("goal."+m.name,n.coerceIn(1,20)).apply()
    fun session(solo:Mission?):Plan=plan().forMission(solo)
    fun accountKey(provider:Provider)="mobile.confirmed."+provider.name
    fun loginConfirmed(provider:Provider)=prefs.getBoolean(accountKey(provider),false)
    fun log(message:String){
        val time=java.text.SimpleDateFormat("MM-dd HH:mm:ss",java.util.Locale.CHINA).format(java.util.Date())
        prefs.edit().putString("history",("$time  $message\n"+prefs.getString("history","")).take(10000)).apply()
    }
    fun launch(mode:Mode,provider:Provider,solo:Mission?=null) {
        ctx.startActivity(Intent(ctx,CloudActivity::class.java).putExtra("mode",mode.name).putExtra("provider",provider.name).putExtra("solo",solo?.name))
    }
}
fun Plan.strategy()=parseCombat(script,party.split(Regex("[,，\\s]+")).filter{it.isNotBlank()})
fun sections(steps:List<Step>):List<List<Step>> {
    val starts=steps.indices.filter{ it==0 || steps[it].type=="teleport" } + steps.size
    return starts.zipWithNext{a,b->steps.subList(a,b)}
}
fun Library.selectedRoutes(p:Plan):List<List<Step>> {
    val legs=sections(parseRoute(route(p.routeId)))
    if(p.allLegs)return legs
    return listOf(legs.getOrNull(p.section)?:error("找不到该路段，请重新选择路线"))
}
fun validateRoute(steps:List<Step>) {
    require(steps.any{it.type!="teleport"}){"该路段只有传送点"}
    steps.forEachIndexed { i,s ->
        require(s.type in setOf("teleport","path","target","orientation") && (i==0 || s.type!="teleport")){"第 ${i+1} 点需要手动传送，请选单段路线"}
        require(s.action in setOf("","log_output","stop_flying","use_gadget","nahida_collect","pick_around","mining","fight","anemo_collect","hydro_collect","electro_collect","pyro_collect","force_tp","up_down_grab_leaf","combat_script")){"暂不支持动作 ${s.action}"}
        if(s.action=="combat_script")s.commands()
        require(s.move in setOf("","walk","run","dash","jump","climb","swim","fly")){"暂不支持移动 ${s.move}"}
    }
}
fun Library.checkPlan(p:Plan) {
    if(p.queue.any{it in setOf(Mission.COMBAT,Mission.DOMAIN,Mission.BOSS,Mission.ROUTE,Mission.LEYLINE)})require(p.members().size<=4 && p.members().distinct().size==p.members().size){"请核对四个角色的位置"}
    require(p.queue.dropLast(1).none{it==Mission.STORY||it==Mission.LOOT}){"持续辅助请放在最后一项"}
    require(p.queue.isNotEmpty()){"先选择一个任务"}
    if(Mission.TELEPORT in p.queue)require(anchors.any{it.id==prefs.getInt("anchor",-1)}){"请先选择传送点"}
    if(Mission.CARDS in p.queue)require(!prefs.getString("cards","231").isNullOrEmpty()){"请填写技能顺序"}
    if(Mission.ROUTE in p.queue) {
        require(p.routeId>=-1){"先到脚本页选择采集路线"}
        selectedRoutes(p).forEach { steps->
            validateRoute(steps)
            if(p.members().isNotEmpty())steps.filter{it.action=="combat_script"}.flatMap{it.commands()}.filter{it.code.startsWith("actor/")}.forEach{
                val actor=canonical(it.code.substringAfter('/'))
                require(p.members().any{canonical(it)==actor}){"此路线需要角色 $actor"}
            }
            steps.filter{it.action.endsWith("_collect")}.forEach{
                if(p.members().isNotEmpty())require(elementSlot(p.members(),it.action)>0){"当前队伍没有适合 "+it.action+" 的角色"}
            }
            if(!p.recommend&&steps.any{it.action=="fight"})p.strategy()
        }
    }
    if(!p.recommend&&p.queue.any{it==Mission.COMBAT || it==Mission.DOMAIN || it==Mission.BOSS||it==Mission.LEYLINE})p.strategy()
}

fun Library.elementSlot(team:List<String>,action:String):Int{
    val need=action.substringBefore('_')
    return team.indexOfFirst{if(need=="nahida")it=="纳西妲" else elements[it]==need}+1
}
