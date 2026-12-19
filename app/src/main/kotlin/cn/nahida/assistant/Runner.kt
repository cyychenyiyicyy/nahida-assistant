package cn.nahida.assistant

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlin.math.*

class Runner(private val app:CloudActivity,private val lib:Library,private val sight:Sight,private val plan:Plan) {
    private var team=plan.members()
    private var current:Rotation?=null
    private suspend fun party():List<String>{
        if(team.isEmpty()){
            val labels=words().filter{it.at.x>.74 && it.at.y in .12.. .76}.sortedBy{it.at.y}
            val names=labels.mapNotNull{label->lib.avatars.firstOrNull{it.length>1&&it==label.text}}.distinct()
            if(names.size==4)team=names
        }
        return team
    }
    private suspend fun rotation():Rotation{
        current?.let{return it}
        val choice=if(plan.recommend)recommend(lib.combat,party()) else Rotation("自定义策略",plan.strategy(),plan.script)
        app.status("战斗 · "+choice.name)
        current=choice
        return choice
    }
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
                            perform(rotation().ops)
                        }
                        app.status("策略已执行，未核验战斗胜负")
                    }
                    Mission.ROUTE->{
                        val legs=lib.selectedRoutes(plan)
                        for((leg,steps) in legs.withIndex()){
                            app.status("采集路段 ${leg+1}/${legs.size}")
                            collect(steps)
                        }
                    }
                    Mission.FISH->fishing()
                    Mission.WOOD->wood()
                    Mission.MUSIC->music()
                    Mission.EAT->eat()
                    Mission.GUILD->guild()
                    Mission.MAIL->mail()
                    Mission.PASS->pass()
                    Mission.CRAFT->craft()
                    Mission.COOK->cook()
                    Mission.BOSS->boss()
                    Mission.LOOT,Mission.STORY->trigger(m)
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
        if(plan.domainId!=0){
            val target=lib.anchors.first{it.id==plan.domainId&&it.farm}
            teleport(target)
            val entry=frame{b->sight.interact(b) && sight.read(b).any{it.text.contains(target.name)||it.text.contains("秘境")}}
            check(entry){"未识别到秘境入口，已停止"}
            press("f");delay(2100)
        }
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
                        if(exit!=null){click(exit);waitField()}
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
                !win&&!fighting&&option("单人挑战")!=null -> {click(option("单人挑战")!!);entered=true;delay(1500)}
                !win&&!fighting&&enter!=null && !canF -> {click(enter);entered=true;delay(2000)}
                !win&&(has("剩余挑战时间")||has("击败所有")||has("击败敌人")||fighting&&inDomain)->{
                    fighting=true;perform(rotation().ops,true)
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

    private suspend fun pickupPrompt(b:Bitmap)=sight.interact(b)&&sight.read(b).any{it.at.x in .5.. .82&&sight.isMaterial(it.text)}
    private suspend fun collect(steps:List<Step>,gather:Boolean=true){
        teleport(lib.nearest(steps.first().pos))
        val locator=Locator(lib)
        locator.use{
            var pos=steps.first().pos
            suspend fun locate():Point {
                repeat(3){
                    val p=frame{ b->if(sight.field(b))locator.position(b,pos) else null }
                    if(p!=null && pos.distance(p)<48)return p
                    delay(400)
                }
                error("传送后定位失败，请检查小地图方向和区域")
            }
            pos=locate()
            var heading:Double?=null
            var pickups=0
            for((index,s) in steps.withIndex()){
                app.status("路线 ${index+1}/${steps.size} · 拾取 $pickups 次")
                if(index==0&&s.type=="teleport"){
                    require(pos.distance(s.pos)<42){"传送落点与脚本起点不符"}
                    continue
                }
                var tries=0
                var stuck=0
                val tolerance=if(!gather&&index==steps.lastIndex)2.4 else if(s.type=="target")3.4 else 5.5
                if(s.move=="fly"&&pos.distance(s.pos)>tolerance){press("space");delay(240);press("space")}
                while(pos.distance(s.pos)>tolerance) {
                    check(++tries<=48&&stuck<4){"第 ${index+1} 点移动受阻"}
                    // Estimate the camera basis from actual map displacement, then correct by octant.
                    val angle=atan2(s.pos.y-pos.y,s.pos.x-pos.x)
                    val sector=heading?.let{((angle-it)/(PI/4)).roundToInt().mod(8)}?:0
                    val keys=movementKeys(sector)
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
                    if(gather&&frame{pickupPrompt(it)}){press("f");pickups++}
                }
                when(s.action){
                    "use_gadget" -> press("z")
                    "stop_flying" -> press("mouse")
                    "up_down_grab_leaf" -> press("t")
                    "force_tp" -> {teleport(lib.nearest(s.pos));heading=null;pos=locate()}
                    "nahida_collect","hydro_collect","electro_collect","pyro_collect","anemo_collect" -> {
                        val slot=lib.elementSlot(party(),s.action)
                        check(slot>0){"未匹配到采集角色，请在脚本页设置队伍"}
                        press(slot.toString());delay(400)
                        if(s.action=="nahida_collect"){
                            app.send("down","e")
                            delay(450)
                            repeat(12){app.look(65,0);delay(55)}
                            app.send("up","e")
                            heading=null
                        }else press("e",180)
                        delay(550)
                    }
                    "mining" -> repeat(4){press("mouse");delay(430)}
                    "fight" -> perform(rotation().ops)
                }
                if(gather&&(s.type=="target"||s.action.isNotBlank())){
                    repeat(4){if(frame{pickupPrompt(it)}){press("f");pickups++;delay(240)}}
                }
            }
            if(gather)app.status("路线结束 · 发送 $pickups 次拾取，数量请核对背包")
        }
    }
    private suspend fun waitField(){
        delay(1600)
        repeat(40){if(frame{sight.field(it)})return;delay(650)}
        error("未识别到传送后的大世界")
    }
    private suspend fun teleport(target:Anchor){
        app.status("前往 ${target.country} · ${target.name}")
        if(frame{sight.field(it)}){press("m");delay(1250)}
        fun isMap(b:Bitmap)=sight.find(b,"MapSettingsButton",.0,.8,.14,1.0,.72)!=null||
            sight.find(b,"MapCloseButton",.84,.0,1.0,.16,.8)!=null
        check(frame{isMap(it)}){"未检测到大地图，请从大世界启动"}
        WorldMap(lib).use { map->
            var switched=false
            var previous=Double.MAX_VALUE
            var blocked=0
            for(attempt in 1..40){
                val projection=frame{b->if(isMap(b))map.locate(b) else null}
                if(!switched && (projection==null || projection.center().distance(target.pos)>1400) && target.country.isNotBlank()){
                    switched=true
                    click(Point(.907,.945))
                    val label=frame{sight.read(it)}.firstOrNull{it.at.x>.64 && it.text.replace("蒙徳","蒙德").replace("挪德卡菜","挪德卡莱")==target.country}
                    if(label!=null)click(label.at) else press("escape")
                    delay(850)
                    continue
                }
                checkNotNull(projection){"大地图特征不足，请切到地面并调整缩放"}
                val p=projection.screen(target.pos)
                if(p.x in .16.. .81 && p.y in .17.. .81) {
                    click(p)
                    repeat(3){
                        val (go,words)=frame{b->sight.find(b,"GoTeleport",.69,.81,1.0,1.0,.76) to sight.read(b)}
                        check(words.none{it.text.contains("尚未解锁")||it.text.contains("未激活")}){"请先解锁 ${target.name}"}
                        val confirm=words.firstOrNull{it.text in setOf("传送","传送至") && it.at.x>.73&&it.at.y>.84}
                        if(go!=null||confirm!=null){
                            click(confirm?.at?:go!!)
                            waitField()
                            return
                        }
                        val option=words.firstOrNull{it.text==target.name && it.at.x>.2 && it.at.y in .16.. .83}
                        if(option!=null)click(option.at) else delay(450)
                    }
                    error("未确认目标锚点，已暂停传送")
                }
                val distance=projection.center().distance(target.pos)
                if(distance>=previous-8)blocked++ else blocked=0
                check(blocked<3){"大地图拖动无响应"}
                previous=distance
                val dx=(.5-p.x).coerceIn(-.56,.56)
                val dy=(.5-p.y).coerceIn(-.5,.5)
                val origin=Point(.5-dx/2,.5-dy/2)
                app.send("down","mouse",origin);delay(100)
                for(i in 1..18){
                    app.look((dx*1920/18).roundToInt(),(dy*1080/18).roundToInt(),origin.x+dx*i/18,origin.y+dy*i/18)
                    delay(32)
                }
                delay(135);app.send("up","mouse",Point(origin.x+dx,origin.y+dy));delay(590)
            }
            error("未能在拖动范围内定位传送点")
        }
    }
    private suspend fun words()=frame{sight.read(it)}
    private suspend fun pickText(vararg labels:String, right:Boolean=false, bottom:Boolean=false):Boolean{
        val options=words()
        if(options.any{it.text.contains("购买")||it.text.contains("原石不足")||it.text.contains("支付")})return false
        val found=options.firstOrNull{line->line.text in labels&&(!right||line.at.x>.55)&&(!bottom||line.at.y>.52)}?:return false
        click(found.at);return true
    }
    private suspend fun guild(){
        val route=parseRoute(lib.text("冒险家协会_${plan.guild}.json"))
        collect(route,false)
        suspend fun talk(label:String):Boolean {
            repeat(10){
                val (prompt,lines)=frame{b->sight.interact(b) to sight.read(b)}
                val entry=lines.firstOrNull{it.at.x>.49&&it.text.contains(label)}
                when {
                    entry!=null->{click(entry.at);return true}
                    prompt&&lines.any{it.text.contains("凯瑟琳")}->press("f")
                    lines.any{it.text.contains("凯瑟琳")||it.text.contains("向着星辰")}->press("space")
                    else->delay(240)
                }
                delay(480)
            }
            return false
        }
        if(talk("每日委托")){
            app.status("协会 · 已选择每日委托奖励")
            for(i in 1..9){
                if(frame{sight.field(it)})break
                val lines=words()
                val bye=lines.firstOrNull{it.at.x>.5&&it.text.contains("再见")}
                if(bye!=null)click(bye.at) else if(lines.any{it.text.contains("每日委托")})pickText("确认","确定",bottom=true)
                else press("space")
                delay(550)
            }
        }
        check(talk("探索派遣")){"未找到凯瑟琳的探索派遣选项"}
        delay(1100)
        if(pickText("全部领取","一键领取","领取",bottom=true)){
            delay(650)
            val sent=pickText("再次派遣","一键派遣","重新派遣","全部派遣",bottom=true)
            app.status(if(sent)"已选择再次派遣，请核对" else "已领取，未识别到再次派遣")
        }else app.status("未发现已完成的派遣")
        press("escape");delay(800)
        pickText("再见","再见。","再见！",right=true)
        backToField()
    }
    private suspend fun mail(){
        check(frame{sight.field(it)}){"请从大世界开始领取邮件"}
        press("escape");delay(1200)
        val mail=frame{sight.find(it,"esc_mail_reward",.0,.05,.25,.86,.76)}
        if(mail!=null){
            click(mail)
            val collect=frame{sight.find(it,"collect",.0,.7,1.0,1.0,.78)}
            if(collect!=null)click(collect) else pickText("全部领取","一键领取",bottom=true)
            delay(600)
        } else app.status("未识别到邮件附件提示")
        backToField()
    }
    private suspend fun pass(){
        check(frame{sight.field(it)}){"请从大世界开始领取纪行"}
        press("f4");delay(1550)
        check(words().any{it.text.contains("纪行")||it.text.contains("本周任务")}){"未识别到纪行页"}
        for(tab in listOf(.5,.447)){
            click(Point(tab,.042))
            val claim=words().firstOrNull{it.at.y>.78 && it.at.x>.66 && it.text in setOf("一键领取","领取","全部领取")}
            if(claim!=null){click(claim.at);delay(850);if(words().any{it.text.contains("获得")})press("escape")}
        }
        backToField()
    }
    private suspend fun craft(){
        val country=plan.guild.takeIf{it in setOf("蒙德","枫丹","璃月","稻妻")}?:"蒙德"
        collect(parseRoute(lib.text("合成台_$country.json")),false)
        check(frame{sight.interact(it)}&&words().any{it.text.contains("合成")}){"未找到合成台"}
        press("f");delay(1500)
        check(pickText("浓缩树脂")){"没有找到浓缩树脂配方"}
        val lines=words()
        check(lines.any{it.text.contains("浓缩树脂")} && lines.none{it.text.contains("不足")}){"未能确认树脂配方或材料不足"}
        check(pickText("合成",right=true,bottom=true)){"未找到合成按钮"}
        check(words().any{it.text.contains("浓缩树脂")}&&pickText("确认","确定","合成",bottom=true)){"未能确认合成，请核对"}
        delay(1500);backToField()
    }
    private suspend fun cook(){
        check(words().any{it.text.contains("烹饪")}){"请先选择已熟练的食谱"}
        check(pickText("自动烹饪",bottom=true)){"食谱未解锁自动烹饪"}
        delay(750)
        if(words().any{it.text.contains("烹饪")})pickText("确定","确认","烹饪",bottom=true)
        app.status("已执行自动烹饪，请核对食物数量")
    }
    private suspend fun boss(){
        val name=words().firstOrNull{it.at.y in .025.. .17 && it.at.x in .31.. .69&&it.text.length>=3}?.text?:error("未识别到首领名称")
        repeat(plan.repeat){
            if(words().none{it.text==name}){app.status("首领名称消失，停止战斗");return}
            perform(rotation().ops)
        }
    }
    private suspend fun trigger(m:Mission){
        while(currentCoroutineContext().isActive){
            val point=frame{b->
                if(m==Mission.LOOT){
                    if(sight.field(b)&&sight.interact(b)&&sight.read(b).any{line->line.at.x in .51.. .82&&sight.isMaterial(line.text)})Point(0.0,0.0) else null
                }else if(sight.find(b,"chat_history",.0,.0,.4,.18,.74)!=null){
                    sight.find(b,"icon_option",.48,.15,.97,.89,.78)?:Point(.5,.9)
                }else null
            }
            if(point!=null)if(m==Mission.LOOT)press("f") else click(point)
            delay(350)
        }
    }
    private suspend fun wood(){
        repeat(plan.repeat){i->
            check(frame{b->sight.field(b)&&sight.find(b,"TheBoonOfTheElderTree",.72,.52,1.0,1.0,.77)!=null}){"需要装备王树瑞佑并进入树林"}
            press("z");app.status("王树瑞佑 ${i+1}/${plan.repeat}")
            if(i+1<plan.repeat)delay(16000)
        }
    }
    private suspend fun eat(){
        repeat(plan.repeat){
            check(frame{sight.field(it)&&lowHp(it)&&sight.find(it,"Recovery",.915,.66,.973,.785,.80)!=null}){"未同时识别到低生命值和便携营养袋恢复图标，停止"}
            press("z");delay(2300)
        }
    }
    private suspend fun music(){
        var missed=0
        var held=emptySet<String>()
        var nextCheck=0L
        while(currentCoroutineContext().isActive){
            val notes=frame{b->
                if(SystemClock.uptimeMillis()>=nextCheck){
                    if(sight.find(b,"btn_pause",.78,.0,1.0,.22,.77)==null)missed++ else missed=0
                    nextCheck=SystemClock.uptimeMillis()+500
                }
                if(missed==0)activeNotes(b) else emptySet()
            }
            (held-notes).forEach{app.send("up",it)}
            if(missed>=2){app.status("未识别到演奏界面，停止");return}
            (notes-held).forEach{app.send("down",it)}
            held=notes
            delay(12)
        }
    }
    private suspend fun fishing(){
        var started=false
        var held=false
        var lost=0
        var lifted=false
        while(currentCoroutineContext().isActive){
            val pull=frame{b->
                if(!started){
                    check(sight.find(b,"exit_fishing",.82,.74,1.0,1.0,.74)!=null){"请先进入钓鱼界面并抛竿"}
                    started=true
                }
                if(!lifted&&sight.find(b,"lift_rod",.74,.5,1.0,1.0,.77)!=null){
                    press("mouse");lifted=true;delay(550)
                }
                fishingPull(b)
            }
            if(pull==null){
                if(held){app.send("up","mouse");held=false}
                if(lifted&&++lost>25){app.status("张力条已消失，停止控竿");return}
                delay(120)
            }else{
                lifted=true;lost=0
                if(held!=pull){app.send(if(pull)"down" else "up","mouse");held=pull}
                delay(36)
            }
        }
    }
}
