package cn.nahida.assistant

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlin.math.*

class Runner(private val app:CloudActivity,private val lib:Library,private val sight:Sight,private val plan:Plan) {
    private var goal=1
    private var team=plan.members()
    private var currentSlot=0
    private val readyAt=mutableMapOf<Int,Long>()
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
            goal=lib.goal(m)
            app.status("${index+1}/${plan.queue.size} · ${m.label}")
            withTimeoutOrNull(30*60*1000L) {
                when(m){
                    Mission.DAILY->daily()
                    Mission.COMBAT->{
                        repeat(goal){i->
                            check(frame{ sight.field(it)||sight.domain(it) }){"未识别到原神战斗界面"}
                            app.status("战斗策略 ${i+1}/${goal}")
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
                    Mission.TELEPORT->teleport(lib.anchors.first{it.id==lib.prefs.getInt("anchor",-1)})
                    Mission.POT->quickPot()
                    Mission.TRUST->potRewards()
                    Mission.CARDS->cards()
                    Mission.FORGE->forge()
                    Mission.SALVAGE->salvage()
                    Mission.LEYLINE->leyLine()
                    Mission.TREASURE->treasure()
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
        if(ops.any{it.code.startsWith("actor/")})party()
        val actors=team.map{lib.canonical(it)}
        val resolved=ops.map{op->
            if(op.code.startsWith("actor/")){
                val name=lib.canonical(op.code.substringAfter('/'))
                val slot=actors.indexOf(name)+1
                require(slot>0){"未识别到 $name，请在战斗策略中设置队伍"}
                op.copy(code=slot.toString())
            }else op
        }
        for((code,ms) in resolved){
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
                code in setOf("1","2","3","4")->{currentSlot=code.toInt();press(code,ms)}
                code in setOf("skillWait","skillFast","e")->{
                    val remaining=(readyAt[currentSlot]?:0L)-SystemClock.uptimeMillis()
                    if(code=="skillFast"&&remaining>0)continue
                    if(code=="skillWait"&&remaining>0)delay(remaining.coerceAtMost(30000))
                    press("e",ms)
                    val seconds=lib.cooldown(actors.getOrNull(currentSlot-1))
                    readyAt[currentSlot]=SystemClock.uptimeMillis()+(seconds*1000).toLong()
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
        val preferred=lib.prefs.getString("resin","原粹树脂")
        var rounds=0
        var win=false
        var fighting=false
        var entered=false
        var spent=false
        var walked=0
        var idle=0
        var attempts=0
        while(rounds<goal){
            require(++attempts<=goal*70){"秘境未能完成，请检查画面"}
            val state=frame{b->Triple(sight.read(b),sight.domain(b),sight.interact(b))}
            val (lines,inDomain,canF)=state
            fun has(s:String)=lines.any{it.text.contains(s)}
            fun option(vararg names:String)=lines.firstOrNull{it.at.y>.45&&it.text in names}?.at
            val enter=option("单人挑战","开始挑战","开始游戏")
            val again=option("继续挑战","再次挑战")
            val exit=option("离开秘境","退出秘境")
            val resin=if(preferred=="浓缩树脂")option("使用浓缩树脂","使用1浓缩树脂","使用浓缩树脂×1") else option("使用原粹树脂","使用20原粹树脂","使用原粹树脂×20")
            when {
                has("原粹树脂不足")||has("补充原粹树脂")||has("是否消耗")||has("购买")||has("挑战失败")->error("树脂不足、失败或需确认，已停止")
                spent&&(again!=null||exit!=null)->{
                    rounds++
                    app.status("已识别秘境结算 $rounds/${goal}")
                    if(rounds==goal){
                        if(exit!=null){click(exit);waitField()}
                        return
                    }
                    click(again?:error("未找到继续挑战"))
                    entered=true;win=false;spent=false;fighting=false;walked=0;delay(4600)
                }
                win&&!spent&&resin==null&&(has("使用原粹树脂")||has("使用浓缩树脂")) -> error("没有找到$preferred，已停止")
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
                    "combat_script" -> {
                        val ops=s.commands()
                        perform(ops)
                        if(ops.any{it.code.startsWith("move/")||it.code=="middle"})heading=null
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
        val country=lib.prefs.getString("craftTown","蒙德").orEmpty().takeIf{it in setOf("蒙德","枫丹","璃月","稻妻")}?:"蒙德"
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
        repeat(goal){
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
    private suspend fun findIcon(name:String,x:Double=.0,y:Double=.0,r:Double=1.0,b:Double=1.0,score:Double=.80)=
        frame{sight.find(it,name,x,y,r,b,score)}
    private suspend fun quickPot(){
        check(frame{sight.field(it)}){"请先返回大世界或尘歌壶"}
        press("b");delay(1450)
        val bag=words()
        check(bag.any{it.text.contains("背包")||it.text.contains("道具")||it.text.contains("圣遗物")}||
            findIcon("bag_artifact_unchecked",.05,.0,.95,.17)!=null){"未识别到背包"}
        click(Point(1050.0/1920,50.0/1080))
        val teapot=findIcon("SereniteaPotIcon",0.0,.08,.72,.96,.75)?:error("请先获得尘歌壶道具并将它显示在背包中")
        click(teapot)
        check(pickText("放置",right=true,bottom=true)){"未找到放置按钮"}
        delay(1100)
        repeat(8){
            val lines=words()
            if(lines.any{it.at.x in .48.. .84 && (it.text.contains("进入尘歌壶")||it.text.contains("离开尘歌壶"))}&&frame{sight.interact(it)}){
                press("f");delay(1500)
                val dialog=words()
                if(dialog.any{it.text.contains("尘歌壶")} && dialog.none{it.text.contains("购买")})pickText("确认","确定",bottom=true)
                waitField();return
            }
            delay(500)
        }
        error("未识别到尘歌壶进出提示")
    }
    private suspend fun potRewards(){
        var entered=false
        for(i in 1..8){
            val text=words()
            val trust=text.firstOrNull{it.text=="信任等阶"&&it.at.x>.48}
            if(trust!=null){click(trust.at);delay(700);entered=true;break}
            if(text.any{it.text.contains("洞天宝钱")||it.text.contains("洞天仙力")}){entered=true;break}
            if(text.none{it.text.contains("阿圆")})break
            if(frame{sight.interact(it)})press("f")else press("space")
            delay(650)
        }
        check(entered){"请先站在阿圆旁边或进入信任等阶页面"}
        var hits=0
        for(icon in listOf("sereniteapot_love","sereniteapot_money")){
            val point=findIcon(icon,score=.81)?:continue
            click(point);delay(600);hits++
            findIcon("sereniteapot_page_close")?.let{click(it)}
        }
        check(hits>0){"没有识别到可领取的洞天奖励图标"}
        app.status("已点击 $hits 处洞天奖励，请核对")
    }
    private suspend fun treasure(){
        val icon=findIcon("chest_F_icon",.46,.20,.87,.86,.80)
        val options=words().filter{it.at.x in .5.. .86 && it.at.y in .23.. .84}
        check(icon!=null && options.any{it.text.contains("宝箱")} && frame{sight.interact(it)}){"未发现可开启的宝箱，请靠近宝箱"}
        press("f");delay(920)
        repeat(10){
            if(!frame{pickupPrompt(it)})return
            press("f");delay(270)
        }
    }
    private suspend fun leyLine(){
        val challenge=words().firstOrNull{it.at.x in .48.. .88 &&
            listOf("地脉溢口","启示之花","藏金之花","地脉之花").any{key->it.text.contains(key)}}
        check(challenge!=null&&frame{sight.interact(it)}){"请先靠近地脉溢口，等待交互提示"}
        press("f");delay(2000)
        var started=false
        repeat(28){
            val text=words()
            if(text.any{it.text.contains("挑战失败")})error("地脉挑战失败")
            if(text.any{it.text.contains("挑战达成")||it.text.contains("挑战成功")||it.text.contains("地脉之花")}){
                app.status("地脉挑战已结束，奖励由你手动领取")
                return
            }
            if(text.any{it.text.contains("击败")||it.text.contains("剩余挑战时间")})started=true
            if(!started){
                check(it<4){"未识别到地脉挑战目标"};delay(650)
            }else{
                check(frame{sight.field(it)}){"已离开地脉挑战画面"}
                perform(rotation().ops,true)
            }
        }
        error("地脉战斗超出轮数上限")
    }
    private suspend fun salvage(){
        if(frame{sight.field(it)}){press("b");delay(1400)}
        findIcon("bag_artifact_unchecked",.08,.0,.9,.17)?.let{click(it)}
        check(findIcon("bag_artifact_checked",.08,.0,.9,.17)!=null){"请打开背包的圣遗物页"}
        click(findIcon("btn_artifact_salvage",.0,.78,1.0,1.0)?:error("未识别到圣遗物分解入口"))
        delay(700)
        val quick=words().firstOrNull{it.at.x<.32&&it.at.y>.82&&it.text.contains("快速选择")}
        click(quick?.at?:error("未找到快速选择"))
        val max=lib.prefs.getInt("stars",3).coerceIn(1,4)
        val lines=words().filter{it.at.x<.33}
        val excluded=(max+1..4).map{stars->
            lines.firstOrNull{it.text.contains("${stars}星")||it.text.contains("${stars}★")}?.at
                ?:error("未确认 $stars 星筛选项，已停止，请手动核对")
        }
        for(at in excluded)click(at)
        app.status("已调整快速选择，目标 ≤ $max 星。请检查选中物品并手动确认分解")
    }
    private suspend fun cards(){
        val order=lib.prefs.getString("cards","231").orEmpty()
        require(order.matches(Regex("[123]{1,16}"))){"请设置有效的技能顺序"}
        var step=0
        var waiting=0
        var acted=false
        while(currentCoroutineContext().isActive){
            val turn=findIcon("回合结束",.0,.1,.35,.85,.78)
            if(turn==null){
                if(findIcon("退出挑战",.0,.5,1.0,1.0)!=null){app.status("对局结束");return}
                if(++waiting>35)error("等待己方行动超时，请处理换人、选牌或投骰后再启动")
                if(waiting%5==0)app.status("等待己方行动 · 选牌和投骰请手动完成")
                delay(1200);continue
            }
            waiting=0
            val skill=order[step%order.length].digitToInt()
            val at=Point(1-100.0*skill/1920,1-120.0/1080)
            app.status("七圣召唤 · 第 ${step+1} 步，右起第 $skill 个技能")
            click(at);delay(650)
            if(findIcon("元素骰子不足",score=.78)!=null){
                click(Point(.5,.5))
                if(!acted||!lib.prefs.getBoolean("passTurn",false))error("骰子不足，请手动调和或结束回合")
                val end=findIcon("回合结束",.0,.1,.35,.85,.78)?:error("没有找到回合结束")
                click(end);delay(350);click(end);acted=false;delay(3000)
            }else{
                click(at);delay(2300);step++;acted=true
                if(step>=order.length){app.status("技能序列已执行，请检查对局");return}
            }
        }
    }
    private suspend fun forge(){
        val text=words()
        check(text.any{it.text.contains("锻造")}){"请在铁匠的锻造队列页启动"}
        var hits=0
        repeat(4){
            val btn=words().firstOrNull{it.text in setOf("全部领取","领取","领取产物","获取产物")&&it.at.y>.55}
            if(btn==null){app.status("已点击 $hits 次锻造领取");return}
            click(btn.at);delay(500);hits++
            if(words().any{it.text.contains("获得")}){press("escape");delay(700)}
        }
    }
    private suspend fun wood(){
        repeat(goal){i->
            check(frame{b->sight.field(b)&&sight.find(b,"TheBoonOfTheElderTree",.72,.52,1.0,1.0,.77)!=null}){"需要装备王树瑞佑并进入树林"}
            press("z");app.status("王树瑞佑 ${i+1}/${goal}")
            if(i+1<goal)delay(16000)
        }
    }
    private suspend fun eat(){
        repeat(goal){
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
