package cn.nahida.assistant

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlin.math.*

class Runner(private val app:CloudActivity,private val lib:Library,private val sight:Sight,private val plan:Plan) {
    private suspend fun <T> frame(block:suspend (Bitmap)->T):T {
        val b=app.capture()
        return try{block(b)} finally{b.recycle()}
    }
    private suspend fun press(key:String,ms:Long=90,at:Point=Point(.5,.5)) {
        app.send("down",key,at)
        delay(ms)
        app.send("up",key,at)
    }
    private suspend fun click(p:Point){press("mouse",80,p);delay(720)}
    suspend fun execute(){
        for((index,m) in plan.queue.withIndex()){
            currentCoroutineContext().ensureActive()
            app.status("${index+1}/${plan.queue.size} · ${m.label}")
            withTimeoutOrNull(30*60*1000L) {
                when(m){
                    Mission.DAILY->daily()
                    Mission.COMBAT->{
                        repeat(plan.repeat){i->
                            check(frame{ sight.field(it)||sight.domain(it) }){"未识别到原神战斗界面"}
                            app.status("战斗策略 ${i+1}/${plan.repeat}")
                            perform(plan.strategy())
                        }
                        app.status("策略已执行，未核验战斗胜负")
                    }
                    Mission.ROUTE->collect()
                    Mission.DOMAIN->domains()
                }
                true
            } ?: error("任务超过 30 分钟，已停止")
            delay(900)
        }
    }
    // Mirrors ClaimEncounterPointsRewardsTask: F1 → commission tab → exact reward button.
    private suspend fun daily(){
        if(frame{sight.field(it)}){press("f1");delay(1350)}
        var opened=false
        repeat(6){
            val (btn,lines)=frame{ b-> sight.find(b,"btn_claim_encounter_points_rewards",.63,.41,1.0,1.0,.76) to sight.read(b) }
            if(btn!=null){
                click(btn);delay(900)
                val award=frame{sight.read(it)}.any{it.text.contains("获得")||it.text.contains("已领取")||it.text.contains("4/4")}
                app.status(if(award)"委托 · 已识别领奖结果" else "已点击领取，结果待核对")
                backToField()
                return
            }
            val tab=lines.firstOrNull { it.text in listOf("委托","每日委托") && it.at.x<.38 }
            when {
                !opened&&tab!=null -> {click(tab.at);opened=true}
                lines.any{it.text.contains("历练点")||it.text.contains("每日委托奖励")} && opened -> {
                    app.status("未识别到可领取的历练点奖励")
                    backToField();return
                }
                else ->delay(550)
            }
        }
        error("请进入冒险之证的委托页面，检查游戏语言为简体中文")
    }
    private suspend fun backToField(){
        repeat(3){
            if(frame{sight.field(it)})return
            press("escape");delay(900)
        }
        check(frame{sight.field(it)}){"未能回到大世界，队列已停"}
    }
    private suspend fun perform(ops:List<Op>,endOnWin:Boolean=false){
        var last=SystemClock.uptimeMillis()
        val held=mutableSetOf<String>()
        for((code,ms) in ops){
            if(endOnWin&&held.isEmpty()&&SystemClock.uptimeMillis()-last>3500){
                if(frame{sight.read(it)}.any{it.text.contains("挑战达成")||it.text.contains("挑战成功")||it.text.contains("挑战失败")||it.text.contains("石化古树")})return
                last=SystemClock.uptimeMillis()
            }
            when {
                code.startsWith("keydown/") -> {val k=code.substringAfter('/');app.send("down",k);held.add(k)}
                code.startsWith("keyup/") -> {val k=code.substringAfter('/');app.send("up",k);held.remove(k)}
                code=="ready" -> {
                    for(i in 0 until 12){
                        if(frame{b->(1..4).any{sight.find(b,"index_$it",.84,.12,1.0,.72,.75)!=null}})break
                        delay(150)
                    }
                }
                code=="check" -> if(endOnWin && held.isEmpty() && frame{sight.read(it)}.any{it.text.contains("挑战达成")||it.text.contains("挑战失败")})return
                code.startsWith("move/") -> {
                    val (_,dx,dy)=code.split('/')
                    app.look(dx.toInt(),dy.toInt())
                }
                code=="wait"->delay(ms)
                code=="charge"->press("mouse",ms)
                code=="attack"->{
                    var remaining=ms
                    do {press("mouse",60);delay(90);remaining-=150}while(remaining>0)
                }
                else->press(code,ms)
            }
            delay(50)
        }
    }
    private suspend fun domains(){
        val ops=plan.strategy()
        var rounds=0
        var win=false
        var fighting=false
        var entered=false
        var spent=false
        var walked=0
        var idle=0
        var attempts=0
        while(rounds<plan.repeat){
            require(++attempts<=plan.repeat*70){"秘境未能完成，请检查画面"}
            val state=frame{b->Triple(sight.read(b),sight.domain(b),sight.interact(b))}
            val (lines,inDomain,canF)=state
            fun has(s:String)=lines.any{it.text.contains(s)}
            fun option(vararg names:String)=lines.firstOrNull{it.at.y>.45&&it.text in names}?.at
            val enter=option("单人挑战","开始挑战","开始游戏")
            val again=option("继续挑战","再次挑战")
            val exit=option("离开秘境","退出秘境")
            val resin=option("使用原粹树脂","使用20原粹树脂","使用原粹树脂×20")
            when {
                has("原粹树脂不足")||has("补充原粹树脂")||has("是否消耗")||has("购买")||has("挑战失败")->error("树脂不足、失败或需确认，已停止")
                spent&&(again!=null||exit!=null)->{
                    rounds++
                    app.status("已识别秘境结算 $rounds/${plan.repeat}")
                    if(rounds==plan.repeat){
                        if(exit!=null){click(exit);delay(4500)}
                        return
                    }
                    click(again?:error("未找到继续挑战"))
                    entered=true;win=false;spent=false;fighting=false;walked=0;delay(4600)
                }
                win&&!spent&&resin!=null -> {click(resin);spent=true;delay(2200)}
                !win&&(has("挑战达成")||has("挑战成功")||has("石化古树")) -> {
                    win=true;fighting=false;walked=0;app.status("挑战结束，寻找石化古树");delay(1600)
                }
                win && !spent && canF && (has("石化古树")||has("领取奖励")) -> {press("f");delay(1200)}
                win && !spent && inDomain && walked<12 -> {press("w",550);walked++}
                !win&&!fighting&&canF&&(has("启动")||has("开始挑战")||has("开启挑战")) -> {
                    press("f");fighting=true;entered=true;app.status("秘境战斗中");delay(1100)
                }
                !win&&!fighting&&enter!=null && !canF -> {click(enter);entered=true;delay(2000)}
                !win&&(has("剩余挑战时间")||has("击败所有")||has("击败敌人")||fighting&&inDomain)->{
                    fighting=true;perform(ops,true)
                }
                !win&&!fighting&&inDomain&&walked<10 -> {entered=true;press("w",480);walked++}
                else -> {
                    if(++idle>9)error(if(entered)"未能确认秘境状态，请手动靠近挑战机关或古树" else "请在单人秘境选关或挑战机关前启动")
                    delay(720);continue
                }
            }
            idle=0;delay(320)
        }
    }

    private suspend fun collect(){
        val steps=parseRoute(lib.route(plan.routeId))
        val locator=Locator(lib)
        locator.use{
            var pos=steps.first().pos
            suspend fun locate():Point {
                repeat(3){
                    val p=frame{ b->if(sight.field(b))locator.position(b,pos) else null }
                    if(p!=null && pos.distance(p)<48)return p
                    delay(400)
                }
                error("定位失败，请到路线起点并固定小地图方向")
            }
            pos=locate()
            var heading:Double?=null
            var pickups=0
            for((index,s) in steps.withIndex()){
                app.status("路线 ${index+1}/${steps.size} · 拾取 $pickups 次")
                if(index==0&&s.type=="teleport"){
                    require(pos.distance(s.pos)<42){"请先到起点附近"}
                    continue
                }
                var tries=0
                var stuck=0
                val tolerance=if(s.type=="target")3.4 else 5.5
                if(s.move=="fly"){press("space");delay(240);press("space")}
                while(pos.distance(s.pos)>tolerance) {
                    check(++tries<=48&&stuck<4){"第 ${index+1} 点移动受阻"}
                    // Estimate the camera basis from actual map displacement, then correct by octant.
                    val angle=atan2(s.pos.y-pos.y,s.pos.x-pos.x)
                    val sector=heading?.let{((angle-it)/(PI/4)).roundToInt().mod(8)}?:0
                    val keys=listOf("w","wa","a","sa","s","sd","d","wd")[sector]
                    for(k in keys)app.send("down",k.toString())
                    if(s.move=="jump")press("space")
                    if(s.move=="dash")press("shift")
                    delay(if(heading==null)620 else (pos.distance(s.pos)*57).toLong().coerceIn(180,1050))
                    for(k in keys)app.send("up",k.toString())
                    delay(350)
                    val next=locate()
                    if(pos.distance(next)<1.6)stuck++ else{
                        heading=atan2(next.y-pos.y,next.x-pos.x)-sector*PI/4
                        stuck=0
                    }
                    pos=next
                    if(frame{sight.interact(it)}){press("f");pickups++}
                }
                when(s.action){
                    "use_gadget" -> press("z")
                    "stop_flying" -> press("mouse")
                    "nahida_collect" -> press("e",1200)
                    "mining" -> repeat(4){press("mouse");delay(430)}
                    "fight" -> perform(plan.strategy())
                }
                if(s.type=="target"||s.action.isNotBlank()){
                    repeat(4){if(frame{sight.interact(it)}){press("f");pickups++;delay(240)}}
                }
            }
            app.status("路线结束 · 发送 $pickups 次拾取，数量请核对背包")
        }
    }
}
