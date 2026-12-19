package cn.nahida.assistant

import org.json.JSONObject

enum class Mode { TASK, PLAY }
enum class Provider(val label:String, val domains:Set<String>) {
    OFFICIAL("云·原神", setOf("ys.mihoyo.com")),
    NETEASE("网易云游戏", setOf("cg.163.com","cg.163.net","cg-m.163.com"));
    fun entry(mode:Mode) = when(this) {
        OFFICIAL -> if (mode == Mode.PLAY) "https://ys.mihoyo.com/cloud/m/" else "https://ys.mihoyo.com/cloud/?autobegin=1"
        NETEASE -> "https://cg.163.com/"
    }
}

// Adapted from March7th Android WebCloudHost.uaForViewportMode.
fun userAgent(mode:Mode, original:String):String {
    val major=Regex("Chrome/(\\d+)").find(original)?.groupValues?.get(1) ?: "131"
    return if (mode == Mode.PLAY)
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Mobile Safari/537.36"
    else "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
}

enum class Mission(val label:String, val note:String) {
    DOMAIN("日常刷本","从单人秘境选关或挑战起点开始"),
    DAILY("每日委托","冒险之证 · 领取历练点委托奖励"),
    ROUTE("材料采集","按 BetterGI 路线追踪并拾取材料"),
    COMBAT("自动战斗","按队伍顺序执行战斗策略")
}
data class Point(val x:Double,val y:Double) {
    fun distance(p:Point)=kotlin.math.hypot(x-p.x,y-p.y)
}
data class Step(val pos:Point,val type:String,val action:String,val move:String)
fun parseRoute(raw:String):List<Step> {
    val root=JSONObject(raw.removePrefix("\uFEFF"))
    val points=root.getJSONArray("positions")
    require(points.length() in 1..2000) { "路线点数必须在 1 至 2000 之间" }
    return List(points.length()) { i ->
        val o=points.getJSONObject(i)
        val p=Point(o.getDouble("x"),o.getDouble("y"))
        require(p.x in -50000.0..50000.0 && p.y in -50000.0..50000.0) { "路线坐标超出范围" }
        Step(p,o.optString("type","path"),o.optString("action",""),o.optString("move_mode","walk"))
    }
}

data class Op(val code:String,val ms:Long=80)
const val DEFAULT_SCRIPT = "1 e, q, attack(2.0)\n2 e, q, attack(1.2)\n3 e, q, attack(1.2)\n4 e, q, attack(2.0)"
private val validKeys = setOf("w","a","s","d","e","q","z","r","shift","space","1","2","3","4")
fun parseCombat(raw:String, party:List<String>):List<Op> {
    val ops=mutableListOf<Op>()
    val held=mutableSetOf<String>()
    val pattern=Regex("([a-z0-9]+)(?:\\(([^()]*)\\))?")
    require(party.size <= 4 && party.distinct().size == party.size) { "请按 1–4 号位填写不重复的角色名" }
    raw.removePrefix("\uFEFF").lineSequence().forEachIndexed { index,src ->
        val line=src.substringBefore("//").substringBefore("#").trim()
        if(line.isEmpty()) return@forEachIndexed
        val parts=line.split(Regex("\\s+"),limit=2)
        require(parts.size==2) { "第 ${index+1} 行应为角色名或队伍编号加动作" }
        val slot=parts[0].toIntOrNull() ?: (party.indexOf(parts[0])+1)
        require(slot in 1..4) { "请先设置 ${parts[0]} 的队伍位置" }
        ops+=Op(slot.toString(),120)
        ops+=Op("wait",260)
        for(token in parts[1].lowercase().replace('，',',').split(',').map{it.trim()}.filter{it.isNotEmpty()}) {
            val m=pattern.matchEntire(token) ?: error("不支持的指令 $token")
            val (cmd,arg)=m.destructured
            fun duration(default:Long):Long {
                if(arg.isEmpty()) return default
                val seconds=arg.toDoubleOrNull() ?: error("时长格式错误 $token")
                require(seconds in 0.0..15.0) { "动作时长应为 0–15 秒" }
                return (seconds*1000).toLong()
            }
            ops+=when(cmd){
                "attack","charge","wait" -> Op(cmd,duration(if(cmd=="attack") 150 else 600))
                "dash" -> Op("shift",duration(130))
                "jump" -> Op("space",duration(100))
                "e" -> Op("e",if(arg=="hold") 850 else if(arg=="press") 90 else duration(90))
                "keydown","keyup","keypress" -> {
                    require(arg in validKeys) { "不支持的按键 $arg" }
                    if(cmd=="keydown") require(held.add(arg))
                    if(cmd=="keyup") require(held.remove(arg))
                    Op(if(cmd=="keypress")arg else "$cmd/$arg")
                }
                in validKeys -> Op(cmd,duration(90))
                else -> error("当前预览版不支持 $token")
            }
            require(ops.size<=1500) { "策略过长" }
        }
    }
    require(held.isEmpty() && ops.isNotEmpty() && ops.sumOf { it.ms }<=300000) { "策略为空、未释放按键或超过 5 分钟" }
    return ops
}
