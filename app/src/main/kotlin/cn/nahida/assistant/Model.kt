package cn.nahida.assistant

import org.json.JSONObject

enum class Mode { TASK, PLAY, LOGIN }
enum class Provider(val label:String, val domains:Set<String>) {
    OFFICIAL("云·原神", setOf("ys.mihoyo.com")),
    NETEASE("网易云游戏", setOf("cg.163.com","cg.163.net","cg-m.163.com"));
    fun entry(mode:Mode) = when(this) {
        OFFICIAL -> if (mode != Mode.TASK) "https://ys.mihoyo.com/cloud/m/" else "https://ys.mihoyo.com/cloud/?autobegin=1"
        NETEASE -> "https://cg.163.com/#/search?key=%E5%8E%9F%E7%A5%9E"
    }
}

// Adapted from March7th Android WebCloudHost.uaForViewportMode.
fun userAgent(mode:Mode, original:String):String {
    val major=Regex("Chrome/(\\d+)").find(original)?.groupValues?.get(1) ?: "131"
    return if (mode != Mode.TASK)
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Mobile Safari/537.36"
    else "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
}

enum class Mission(val label:String, val note:String) {
    DOMAIN("日常刷本","按名称或掉落物选择秘境，自动传送"),
    DAILY("每日委托","冒险之证 · 领取历练点委托奖励"),
    ROUTE("材料采集","按 BetterGI 路线追踪并拾取材料"),
    COMBAT("自动战斗","按队伍顺序执行战斗策略"),
    GUILD("凯瑟琳与派遣","传送到协会，领取委托奖励并尝试再次派遣"),
    PASS("领取纪行","检查并领取纪行任务和等级奖励"),
    MAIL("领取邮件","从派蒙菜单打开邮箱并领取附件"),
    CRAFT("合成浓缩树脂","前往合成台，每次尝试合成一枚"),
    BOSS("首领战斗","从首领战斗区域开始，识别结束后停止"),
    COOK("自动烹饪","从已选食谱界面开始，使用自动烹饪"),
    LOOT("自动拾取","大世界跟随拾取，手动停止"),
    FISH("钓鱼辅助","手动抛竿后识别提竿提示，自动控制张力"),
    WOOD("采伐木材","在树林中使用已装备的王树瑞佑"),
    MUSIC("自动演奏","六键白色谱面 · 默认 A S D J K L 键位"),
    EAT("低血量恢复","识别红血和营养袋后使用恢复食物"),
    STORY("自动剧情","桌面模式下持续识别对话，手动停止"),
    TELEPORT("快速传送","按区域搜索锚点，从大世界开图传送"),
    TREASURE("开启宝箱","靠近宝箱，识别交互提示后开启并拾取掉落"),
    LEYLINE("地脉之花","在地脉溢口前开始，激活并战斗，树脂领奖需手动完成"),
    POT("进出尘歌壶","打开背包，放置道具，识别进入或离开提示"),
    TRUST("洞天奖励","从阿圆身旁或信任等阶页领取好感和洞天宝钱"),
    FORGE("领取锻造","在铁匠的锻造队列页领取已完成物品"),
    CARDS("七圣召唤","己方行动阶段按顺序释放技能。选牌、投骰和换人需手动完成"),
    SALVAGE("圣遗物筛选","进入分解页并按星级调整快速选择，最后由你确认")
}
data class Point(val x:Double,val y:Double) {
    fun distance(p:Point)=kotlin.math.hypot(x-p.x,y-p.y)
}
data class Step(val pos:Point,val type:String,val action:String,val move:String,val params:String="")
fun parseRoute(raw:String):List<Step> {
    val root=JSONObject(raw.removePrefix("\uFEFF"))
    val points=root.getJSONArray("positions")
    require(points.length() in 1..2000) { "路线点数必须在 1 至 2000 之间" }
    return List(points.length()) { i ->
        val o=points.getJSONObject(i)
        val p=Point(o.getDouble("x"),o.getDouble("y"))
        require(p.x in -50000.0..50000.0 && p.y in -50000.0..50000.0) { "路线坐标超出范围" }
        Step(p,o.optString("type","path"),o.optString("action",""),o.optString("move_mode","walk"),o.optString("action_params",""))
    }
}

data class Op(val code:String,val ms:Long=80)
const val DEFAULT_SCRIPT = "1 e, q, attack(2.0)\n2 e, q, attack(1.2)\n3 e, q, attack(1.2)\n4 e, q, attack(2.0)"
private val validKeys = setOf("f","x","t","ctrl","w","a","s","d","e","q","z","r","shift","space","1","2","3","4")
private fun keyName(key:String)=when(val name=key.removePrefix("vk_")){
    "lcontrol","control","rcontrol"->"ctrl"
    "lshift","rshift"->"shift"
    "mbutton"->"middle"
    "lbutton"->"mouse"
    "rbutton"->"right"
    else->name
}
fun Step.commands()=parseCombat(params,emptyList(),true)

fun parseCombat(raw:String, party:List<String>,path:Boolean=false):List<Op> {
    require(raw.length<=60000){"策略文本过长"}
    val ops=mutableListOf<Op>()
    val held=mutableSetOf<String>()
    val pattern=Regex("([a-z0-9]+)(?:\\(([^()]*)\\))?")
    require(party.size <= 4 && party.distinct().size == party.size) { "请按 1–4 号位填写不重复的角色名" }
    val roster=raw.lineSequence().map{it.substringBefore("//").substringBefore("#").trim()}.filter{it.isNotEmpty()}
        .map{it.substringBefore(' ').substringBefore('\t')}.toSet()
    val filterParty=!path && roster.size>4 && party.isNotEmpty()
    if(filterParty)require(party.all { it in roster }){"此策略没有覆盖已填写的全部角色"}
    raw.removePrefix("\uFEFF").replace('；',';').replace(';','\n').replace('（','(').replace('）',')').lineSequence().forEachIndexed { index,src ->
        val line=src.substringBefore("//").substringBefore("#").trim()
        if(line.isEmpty()) return@forEachIndexed
        val split=line.indexOfFirst{it.isWhitespace()}
        val named=split>0 && line.take(split).none{it in "(,，)"}
        val actor=if(named)line.take(split) else "当前角色"
        val commands=if(named)line.drop(split).trim() else line
        if(filterParty && actor !in party && actor!="当前角色")return@forEachIndexed
        if(actor!="当前角色"){
            val slot=actor.toIntOrNull() ?: (party.indexOf(actor)+1)
            if(path && slot==0 && actor.toIntOrNull()==null){
                require(actor.length in 1..16 && actor.all{it.isLetter()}){"未知角色名"}
                ops+=Op("actor/"+actor,120)
            }else{
                require(slot in 1..4) { "请先设置 $actor 的队伍位置" }
                ops+=Op(slot.toString(),120)
            }
            ops+=Op("wait",260)
        }
        for(token in commands.lowercase().replace('，',',').split(Regex(",(?![^()]*[)])")).map{it.trim()}.filter{it.isNotEmpty()}) {
            val m=pattern.matchEntire(token) ?: error("不支持的指令 $token")
            val (word,arg)=m.destructured
            val cmd=when(word){"skill"->"e";"burst"->"q";"j"->"jump";else->word}
            fun duration(default:Long):Long {
                if(arg.isEmpty()) return default
                val seconds=arg.toDoubleOrNull() ?: error("时长格式错误 $token")
                require(seconds in 0.0..15.0) { "动作时长应为 0–15 秒" }
                return (seconds*1000).toLong()
            }
            ops+=when(cmd){
                "attack","charge","wait" -> Op(cmd,duration(if(cmd=="attack") 150 else 600))
                "click","mousedown","mouseup" -> {
                    val button=when(arg){ "","left"->"mouse";"middle"->"middle";"right"->"right";else->error("未知鼠标按键") }
                    if(cmd=="mousedown")require(held.add(button))
                    if(cmd=="mouseup")require(held.remove(button))
                    Op(when(cmd){"mousedown"->"keydown/$button";"mouseup"->"keyup/$button";else->button})
                }
                "walk" -> {
                    val pair=arg.split(',').map{it.trim()}
                    require(pair.size==2&&pair.first() in listOf("w","a","s","d"))
                    val sec=pair.last().toDouble()
                    require(sec in 0.0..10.0)
                    Op(pair.first(),(sec*1000).toLong())
                }
                "moveby" -> {
                    val pair=arg.split(',').map{it.trim().toInt()}
                    require(pair.size==2&&pair.all{it in -5000..5000})
                    Op("move/${pair[0]}/${pair[1]}")
                }
                "ready","check" -> Op(cmd)
                "dash" -> Op("shift",duration(130))
                "jump" -> Op("space",duration(100))
                "e" -> {
                    val flags=arg.split(',').map{it.trim()}
                    if(flags.all{it in setOf("hold","press","wait","fast")}){
                        Op(when{"wait" in flags->"skillWait";"fast" in flags->"skillFast";else->"e"},if("hold" in flags)850 else 90)
                    }else Op("e",duration(90))
                }
                "keydown","keyup","keypress" -> {
                    val key=keyName(arg)
                    require(key in validKeys||key in listOf("mouse","middle","right")) { "不支持的按键 $arg" }
                    if(cmd=="keydown") require(held.add(key))
                    if(cmd=="keyup") require(held.remove(key))
                    Op(if(cmd=="keypress")key else "$cmd/$key")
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

// In Teyvat X increases westwards and Y northwards.
fun movementKeys(sector:Int)=listOf("w","wd","d","sd","s","sa","a","wa")[sector.mod(8)]
