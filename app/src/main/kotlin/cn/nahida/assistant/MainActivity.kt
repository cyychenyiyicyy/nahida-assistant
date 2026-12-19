package cn.nahida.assistant

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.*
import kotlin.math.*

private val pine=Color(0xff11594c)
private val ink=Color(0xff173c33)
private val sage=Color(0xff647970)
private val mint=Color(0xffe1f2e5)
private val paper=Color(0xfff4f7ef)
private val round=RoundedCornerShape(22.dp)
private val navigation=listOf("首页" to Icons.Rounded.Home,"任务" to Icons.Rounded.Checklist,"游玩" to Icons.Rounded.SportsEsports,
    "脚本" to Icons.Rounded.Map,"记录" to Icons.Rounded.History)
private val missionIcons=listOf(Icons.Rounded.Castle,Icons.Rounded.EventAvailable,Icons.Rounded.Spa,Icons.Rounded.Bolt,Icons.Rounded.Explore,Icons.Rounded.CardGiftcard,Icons.Rounded.Mail,Icons.Rounded.Science,Icons.Rounded.Shield,Icons.Rounded.Restaurant,Icons.Rounded.Backpack,Icons.Rounded.Waves,Icons.Rounded.Forest,Icons.Rounded.MusicNote,Icons.Rounded.Healing,Icons.Rounded.Forum)

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val library=Library(this)
        setContent {
            MaterialTheme(colorScheme=lightColorScheme(primary=pine,onPrimary=Color.White,background=paper,surface=Color.White,
                onSurface=ink,onBackground=ink,secondaryContainer=mint,onSecondaryContainer=pine,surfaceContainer=Color.White)){
                Garden(library)
            }
        }
    }
}
@Composable private fun Label(title:String,caption:String="") {
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(title,fontWeight=FontWeight.Bold,fontSize=17.sp,color=ink)
        if(caption.isNotEmpty()) Text(caption,fontSize=13.sp,lineHeight=19.sp,color=sage)
    }
}
@Composable private fun Panel(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White,round).padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
}
@Composable private fun Banner(count:Int,cloud:String,launch:()->Unit) {
    Box(Modifier.fillMaxWidth().clip(round).background(Brush.linearGradient(listOf(Color(0xff10473f),Color(0xff26745c))),round)) {
        Canvas(Modifier.matchParentSize()) {
            val o=Offset(size.width*.87f,size.height*.37f)
            val d=size.height*.41f
            for(i in 0..7) {
                val theta=i*PI/4
                fun polar(a:Double,r:Float)=Offset(o.x+cos(a).toFloat()*r,o.y+sin(a).toFloat()*r)
                val tip=polar(theta,d)
                val a=polar(theta+.65,d*.62f)
                val b=polar(theta-.65,d*.62f)
                val leaf=Path().apply { moveTo(o.x,o.y);quadraticTo(a.x,a.y,tip.x,tip.y);quadraticTo(b.x,b.y,o.x,o.y) }
                drawPath(leaf,Color(0xffc9e69d).copy(alpha=if(i%2==0).28f else .14f))
                drawCircle(Color(0xfff4e6ae),3.dp.toPx(),polar(theta,d*1.13f))
            }
            drawCircle(Color(0xfff6e4a8),6.dp.toPx(),o)
        }
        Column(Modifier.padding(21.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("提瓦特  /  今日计划",fontSize=13.sp,color=Color(0xffd0e9bd),letterSpacing=1.sp)
            Text("$count 项任务",fontSize=30.sp,fontWeight=FontWeight.Bold,color=Color.White)
            Text("$cloud  ·  桌面模式",color=Color.White.copy(.85f),fontSize=13.sp)
            Button(launch,colors=ButtonDefaults.buttonColors(containerColor=Color(0xffe3f5be),contentColor=ink)){
                Icon(Icons.Rounded.PlayArrow,null); Text("启动任务",fontWeight=FontWeight.Bold)
            }
        }
    }
}

@Composable private fun Garden(lib:Library) {
    val scope=rememberCoroutineScope()
    val ctx=lib.ctx as ComponentActivity
    var page by remember{mutableIntStateOf(0)}
    var plan by remember { mutableStateOf(lib.plan()) }
    var provider by remember { mutableStateOf(Provider.valueOf(lib.prefs.getString("provider","OFFICIAL")!!)) }
    var history by remember { mutableStateOf("") }
    var routes by remember { mutableStateOf(listOf<Route>()) }
    var query by remember { mutableStateOf("") }
    var battle by remember { mutableStateOf(false) }
    var nation by remember{mutableStateOf("全部国家")}
    var category by remember{mutableStateOf("地方特产")}
    var material by remember{mutableStateOf("")}
    var selected by remember { mutableStateOf<Route?>(null) }
    var busy by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf<Mode?>(null) }
    fun toast(message:String)=Toast.makeText(ctx,message,Toast.LENGTH_LONG).show()
    fun save(p:Plan){plan=p;lib.save(p)}
    fun launch(mode:Mode) {
        if(busy)return
        if(!lib.prefs.getBoolean("consent",false)){warning=mode;return}
        val current=plan
        val target=provider
        scope.launch {
            busy=true
            try {
                if(mode==Mode.TASK)withContext(Dispatchers.IO){lib.checkPlan(current)}
                lib.save(current)
                lib.launch(mode,target)
            } catch(e:Exception){toast(e.message?:"无法启动")} finally {busy=false}
        }
    }
    DisposableEffect(ctx){
        val observer=LifecycleEventObserver{_,event-> if(event==Lifecycle.Event.ON_RESUME) history=lib.prefs.getString("history","").orEmpty()}
        ctx.lifecycle.addObserver(observer)
        onDispose{ctx.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(Unit){routes=withContext(Dispatchers.IO){lib.routes}}
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) scope.launch {
            try {
                val raw=withContext(Dispatchers.IO){lib.importFile(uri)}
                if(raw.trimStart().startsWith("{")){
                    val steps=parseRoute(raw);validateRoute(steps)
                    withContext(Dispatchers.IO){ctx.openFileOutput("route.json",0).bufferedWriter().use{it.write(raw)}}
                    save(plan.copy(routeId=-1,section=0,allLegs=false));toast("已导入 ${steps.size} 个路线点")
                }else{
                    require(raw.length<=60000){"战斗文本过长"}
                    save(plan.copy(script=raw,recommend=false));battle=true;toast("已载入，请核对队伍和策略")
                }
            } catch(e:Exception){toast(e.message?:"导入失败")}
        }
    }
    val routeName=when(plan.routeId){-1->"已导入的采集路线";else->routes.getOrNull(plan.routeId)?.let{it.title+"  ·  第 "+(plan.section+1)+" 段"}?:"未选择路线"}
    val group=remember(routes,nation,category,query){
        routes.filter{(query.isNotBlank()||it.kind==category)&&(nation=="全部国家"||it.nation==nation)&&it.title.contains(query.trim(),true)}
    }
    val groups=remember(group){group.groupBy{it.material}.entries.toList()}
    val filtered=remember(group,material){if(material.isBlank())emptyList()else group.filter{it.material==material}}
    val scroll=androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(page,battle,nation,category,material){scroll.scrollToItem(0)}
    Scaffold(bottomBar={
        NavigationBar(tonalElevation=0.dp,containerColor=Color.White) {
            navigation.forEachIndexed { i,(name,icon)->
                NavigationBarItem(page==i,{if(i==2)launch(Mode.PLAY) else page=i},
                    icon={Icon(icon,name,tint=if(page==i||i==2)pine else sage)},label={Text(name)})
            }
        }
    }) { inset ->
        LazyColumn(Modifier.fillMaxSize().padding(inset),contentPadding=PaddingValues(18.dp,14.dp,18.dp,28.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp),state=scroll) {
            item { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Image(painterResource(R.drawable.seed),null,Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)))
                Text(if(page==0)"纳西妲小助手" else navigation[page].first,fontSize=23.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                Text("预览版",Modifier.background(mint,round).padding(10.dp,5.dp),color=pine,fontSize=12.sp)
            } }
            if(busy)item {LinearProgressIndicator(Modifier.fillMaxWidth())}
            when(page) {
                0->{
                    item { Banner(plan.queue.size,provider.label){launch(Mode.TASK)} }
                    item { Panel {
                        Label("云游戏服务","任务和游玩共用所选平台的网页登录状态")
                        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Provider.entries.forEach { value ->
                                FilterChip(provider==value,{provider=value;lib.prefs.edit().putString("provider",value.name).apply()},
                                    label={Text(value.label)},leadingIcon={Icon(if(value==provider)Icons.Rounded.Check else Icons.Rounded.Cloud,null,Modifier.size(18.dp))})
                            }
                        }
                        Text(if(provider==Provider.NETEASE)"登录网易后请选择原神。任务选电脑版，游玩选手机版。" else "首次在云·原神网页登录。选择底栏「游玩」可直接进入手机版。",color=sage,fontSize=13.sp)
                    } }
                    item { Panel {
                        Row(verticalAlignment=Alignment.CenterVertically){Text("执行顺序",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));TextButton({page=1}){Text("编辑计划")}}
                        if(plan.queue.isEmpty())Text("还没有添加任务",color=sage)
                        plan.queue.forEachIndexed { i,m ->
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                Icon(missionIcons[m.ordinal],null,tint=pine)
                                Text("${i+1}   ${m.label}",Modifier.weight(1f))
                                Text(if(m==Mission.DOMAIN||m==Mission.COMBAT)"${plan.repeat} 轮" else "单次",color=sage,fontSize=13.sp)
                            }
                        }
                    } }
                    item {Text("游玩模式仅提供自动对话和自动拾取。离开云游戏页面时会停止辅助。",color=sage,fontSize=13.sp)}
                }
                1->{
                    item{ Label("任务队列","打开开关加入计划，用箭头调整顺序。任务使用桌面 UA。") }
                    item { Panel {
                        Label("一键配好日常","可继续调整顺序。合成与刷本会使用游戏资源。")
                        Choices(listOf("日常领奖","刷本后领奖","只领委托"),""){preset->
                            val rewards=listOf(Mission.DAILY,Mission.GUILD,Mission.PASS,Mission.MAIL)
                            save(plan.copy(queue=when(preset){"只领委托"->listOf(Mission.DAILY);"刷本后领奖"->listOf(Mission.DOMAIN)+rewards;else->rewards}))
                        }
                    } }
                    items(plan.queue+Mission.entries.filter{it !in plan.queue},key={it.name}){m->
                        val i=plan.queue.indexOf(m)
                        Panel {
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                Icon(missionIcons[m.ordinal],null,tint=pine)
                                Box(Modifier.weight(1f)){ Label(m.label,m.note) }
                                Switch(i>=0,{on->save(plan.copy(queue=if(on)plan.queue+m else plan.queue-m))})
                            }
                            if(m==Mission.DOMAIN) DomainChoice(lib,plan.domainId){id->
                                save(plan.copy(domainId=id,queue=(plan.queue+Mission.DOMAIN).distinct()))
                            }
                            if(i>=0&&m==Mission.GUILD)Choices(listOf("蒙德","璃月","稻妻","须弥","枫丹","挪德卡莱"),plan.guild){save(plan.copy(guild=it))}
                            if(i>=0&&m==Mission.ROUTE){
                                Text(routeName,fontSize=13.sp)
                                Row(verticalAlignment=Alignment.CenterVertically){Switch(plan.allLegs,{save(plan.copy(allLegs=it))});Text("  自动传送并连续执行全部路段",fontSize=13.sp)}
                                TextButton({page=3;battle=false}){Text("更换路线")}
                            }
                            if(i>=0) Row(verticalAlignment=Alignment.CenterVertically) {
                                Text("第 ${i+1} 项",Modifier.weight(1f),color=pine)
                                listOf(-1,1).forEach { diff ->
                                    IconButton({save(plan.copy(queue=plan.queue.toMutableList().apply{java.util.Collections.swap(this,i,i+diff)}))},enabled=i+diff in plan.queue.indices) {
                                        Icon(if(diff<0)Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,if(diff<0)"上移" else "下移")
                                    }
                                }
                            }
                        }
                    }
                    item{ Panel {
                        Label("战斗、秘境、采伐与恢复次数","秘境仅尝试原粹树脂。恢复任务会消耗已装备的食物。")
                        Row(verticalAlignment=Alignment.CenterVertically){
                            IconButton({save(plan.copy(repeat=plan.repeat-1))},enabled=plan.repeat>1){Icon(Icons.Rounded.Remove,"减少")}
                            Text("  ${plan.repeat} 轮  ",fontWeight=FontWeight.Bold)
                            IconButton({save(plan.copy(repeat=plan.repeat+1))},enabled=plan.repeat<20){Icon(Icons.Rounded.Add,"增加")}
                        }
                        Text(routeName,color=sage,fontSize=13.sp)
                        OutlinedButton({page=3}){Text("选择采集路线或战斗策略")}
                        Button({launch(Mode.TASK)},Modifier.fillMaxWidth()){Text("进入云游戏")}
                    } }
                }
                3->{
                    item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                        FilterChip(!battle,{battle=false},{Text("采集路线")})
                        FilterChip(battle,{battle=true},{Text("战斗策略")})
                        Spacer(Modifier.weight(1f))
                        TextButton({importer.launch(arrayOf("*/*"))}){Text("导入文件")}
                    } }
                    if(battle) {
                        item { Panel {
                            Label("队伍与指令","按 1–4 号位填写角色，以逗号分隔。使用编号策略可留空。支持 BetterGI TXT 常用指令。")
                            BattleConfig(lib,plan){save(it)}
                            OutlinedTextField(plan.party,{save(plan.copy(party=it))},label={Text("队伍顺序")},singleLine=true)
                            if(!plan.recommend) OutlinedTextField(plan.script,{save(plan.copy(script=it))},label={Text("当前策略 · 自动保存")},minLines=4,maxLines=9)
                            Row { TextButton({runCatching{if(plan.recommend)recommend(lib.combat,plan.members()).ops else plan.strategy()}.onSuccess{toast("校验通过 · ${it.size} 条动作")}.onFailure{toast(it.message?:"校验失败")}}){Text("校验策略")}
                                TextButton({save(plan.copy(script=DEFAULT_SCRIPT,recommend=false))}){Text("恢复编号策略")} }
                        } }
                        item { Label("BetterGI 策略库","选择后载入编辑区。部分高级指令暂不支持，请校验后使用。") }
                        items(lib.combat.keys.toList()){name->
                            Text(name,Modifier.fillMaxWidth().background(Color.White,round).clickable{
                                save(plan.copy(script=lib.combat.getValue(name),recommend=false));scope.launch{scroll.scrollToItem(0)};toast("已载入 $name")
                            }.padding(16.dp))
                        }
                    } else {
                        item { Panel {
                            Label("当前采集路线",routeName)
                            OutlinedTextField(query,{query=it;material=""},singleLine=true,modifier=Modifier.fillMaxWidth(),label={Text("搜索材料或区域")},leadingIcon={Icon(Icons.Rounded.Search,null)})
                            Choices(listOf("地方特产","食材与炼金","矿物","敌人与魔物","锄地专区"),if(query.isBlank())category else ""){category=it;material="";query=""}
                            Choices(listOf("全部国家","蒙德","璃月","稻妻","须弥","枫丹","纳塔","挪德卡莱","至冬"),nation){nation=it;material=""}
                            if(material.isNotEmpty())TextButton({material=""}){Text("‹  返回材料列表    /    "+material)}
                            Text(groups.size.toString()+" 类 · "+group.size+" 条路线 · 按地区筛选",color=sage,fontSize=13.sp)
                        } }
                        if(material.isEmpty())items(groups.chunked(2)){pair->
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                pair.forEach{entry->
                                    Column(Modifier.weight(1f).background(Color.White,round).clickable{material=entry.key}.padding(15.dp)){
                                        Text(entry.key,fontSize=16.sp,fontWeight=FontWeight.Bold)
                                        Text(entry.value.map{it.nation}.distinct().take(2).joinToString(" / ")+" · "+entry.value.size+" 条",fontSize=12.sp,color=sage)
                                    }
                                }
                                if(pair.size==1)Spacer(Modifier.weight(1f))
                            }
                        }
                        items(filtered,key={it.id}) { r ->
                            Row(Modifier.fillMaxWidth().background(if(r.id==plan.routeId)mint else Color.White,round).clickable{selected=r}.padding(15.dp),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){
                                    Text(r.title.substringAfterLast('/'),fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Text("${r.title.substringBeforeLast('/')} · ${r.size} 点",color=sage,fontSize=12.sp)
                                }
                                Icon(Icons.Rounded.ChevronRight,"预览",tint=pine)
                            }
                        }
                    }
                }
                else->item{Panel{
                    Label("运行记录","仅保存在本机 · 不记录账号或游戏画面")
                    Text(history.ifBlank{"尚未运行任务"},fontSize=13.sp,lineHeight=22.sp)
                    TextButton({lib.prefs.edit().remove("history").apply();history=""}){Text("清空记录")}
                }}
            }
        }
    }
    selected?.let { r-> RouteDialog(lib,r,{selected=null}){save(plan.copy(routeId=r.id,section=it,allLegs=false,queue=(plan.queue+Mission.ROUTE).distinct()));selected=null;toast("已加入任务，启动时自动传送")} }
    warning?.let { mode ->
        AlertDialog(onDismissRequest={warning=null},title={Text("进入云游戏前")},text={Text("请在平台网页自行登录、验证和排队。云游戏可能消耗时长，自动操作有误触和账号风险。秘境、合成、恢复和烹饪等任务可能消耗树脂、食物或材料。仅在游戏画面内使用，切到后台即停。")},
            confirmButton={TextButton({lib.prefs.edit().putBoolean("consent",true).apply();warning=null;launch(mode)}){Text("了解并继续")}},
            dismissButton={TextButton({warning=null}){Text("返回")}})
    }
}
