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

val pine=Color(0xff11594c)
val ink=Color(0xff173c33)
val sage=Color(0xff647970)
val mint=Color(0xffe1f2e5)
val paper=Color(0xfff4f7ef)
val round=RoundedCornerShape(22.dp)
private val navigation=listOf("首页" to Icons.Rounded.Home,"任务" to Icons.Rounded.Checklist,"游玩" to Icons.Rounded.SportsEsports,
    "脚本" to Icons.Rounded.Map,"记录" to Icons.Rounded.History)
private val missionIcons=listOf(Icons.Rounded.Castle,Icons.Rounded.EventAvailable,Icons.Rounded.Spa,Icons.Rounded.Bolt,Icons.Rounded.Explore,Icons.Rounded.CardGiftcard,Icons.Rounded.Mail,Icons.Rounded.Science,Icons.Rounded.Shield,Icons.Rounded.Restaurant,Icons.Rounded.Backpack,Icons.Rounded.Waves,Icons.Rounded.Forest,Icons.Rounded.MusicNote,Icons.Rounded.Healing,Icons.Rounded.Forum,Icons.Rounded.Place,Icons.Rounded.Inventory2,Icons.Rounded.LocalFlorist,Icons.Rounded.Cottage,Icons.Rounded.Favorite,Icons.Rounded.Handyman,Icons.Rounded.Style,Icons.Rounded.FilterAlt)

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val library=Library(this)
        setContent {
            GardenTheme { Garden(library) }
        }
    }
}
@Composable private fun Label(title:String,caption:String="") {
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(title,fontWeight=FontWeight.Bold,fontSize=17.sp,color=ink)
        if(caption.isNotEmpty()) Text(caption,fontSize=13.sp,lineHeight=19.sp,color=sage)
    }
}
@Composable fun Panel(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White,round).padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
}
@Composable fun GardenTheme(content:@Composable ()->Unit){
    MaterialTheme(colorScheme=lightColorScheme(primary=pine,onPrimary=Color.White,background=paper,surface=Color.White,
        onSurface=ink,onBackground=ink,secondaryContainer=mint,onSecondaryContainer=pine,surfaceContainer=Color.White),
        content=content)
}

private val groupsOfTools=listOf(
    "日常" to listOf(Mission.DAILY,Mission.GUILD,Mission.PASS,Mission.MAIL,Mission.CRAFT),
    "战斗" to listOf(Mission.DOMAIN,Mission.COMBAT,Mission.BOSS,Mission.LEYLINE),
    "采集" to listOf(Mission.ROUTE,Mission.WOOD,Mission.FISH,Mission.COOK,Mission.TREASURE),
    "辅助" to listOf(Mission.LOOT,Mission.STORY,Mission.EAT,Mission.MUSIC,Mission.TELEPORT),
    "生活" to listOf(Mission.POT,Mission.TRUST,Mission.FORGE,Mission.CARDS,Mission.SALVAGE)
)
private val defaults=listOf(Mission.DOMAIN,Mission.ROUTE,Mission.DAILY,Mission.COMBAT)
private data class Launch(val mode:Mode,val mission:Mission?)

@Composable private fun TaskIcon(m:Mission,large:Boolean=false){
    val (bg,fg)=when(m){
        in groupsOfTools[1].second->Color(0xffffefdc) to Color(0xff985326)
        in groupsOfTools[2].second->Color(0xffe5f3dc) to Color(0xff477636)
        in groupsOfTools[3].second->Color(0xffede9fb) to Color(0xff604e99)
        else->Color(0xffe3f1ef) to pine
    }
    Box(Modifier.size(if(large)48.dp else 40.dp).background(bg,RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){
        Icon(missionIcons[m.ordinal],null,tint=fg)
    }
}

@Composable private fun ToolRow(m:Mission,caption:String,open:()->Unit){
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable(onClick=open)
        .padding(14.dp,12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        TaskIcon(m)
        Column(Modifier.weight(1f)){
            Text(m.label,fontWeight=FontWeight.Bold,fontSize=16.sp)
            Text(caption,color=sage,fontSize=12.sp,lineHeight=18.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight,null,tint=sage)
    }
}

@Composable fun CountGoal(lib:Library,m:Mission,changed:(Int)->Unit={}){
    var count by remember(m){mutableIntStateOf(lib.goal(m))}
    fun set(n:Int){count=n;lib.setGoal(m,n);changed(n)}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(when(m){Mission.DOMAIN->"刷本次数";Mission.WOOD->"采伐次数";Mission.EAT->"恢复上限";else->"战斗轮数"},Modifier.weight(1f),fontWeight=FontWeight.Medium)
            IconButton({set(count-1)},enabled=count>1){Icon(Icons.Rounded.Remove,"减少")}
            Text(count.toString(),fontWeight=FontWeight.Bold,fontSize=20.sp,color=pine)
            IconButton({set(count+1)},enabled=count<20){Icon(Icons.Rounded.Add,"增加")}
        }
        Choices(listOf("1","2","4","8","10","20"),count.toString()){set(it.toInt())}
    }
}

private fun hint(m:Mission)=when(m){
    Mission.DOMAIN->"选定秘境后从大世界自动传送。使用当前队伍和难度，只消耗你选定的树脂。"
    Mission.ROUTE->"已解锁起点附近的传送锚点即可。从大世界启动，固定小地图方向。"
    Mission.DAILY->"打开冒险之证，尝试领取已满足条件的历练点奖励。不会逐关代做随机委托。"
    Mission.BOSS->"先到首领附近，出现首领名称后开始。名称消失或达到轮数上限时停止。"
    Mission.STORY->"检测对话时自动推进，可能选择分支。重要剧情请手动处理。"
    Mission.LOOT->"只在大世界识别到已知材料名称和交互提示时拾取。"
    Mission.COMBAT->"大世界或秘境中执行策略，轮数用完即停。"
    Mission.FISH->"选好鱼饵并抛竿后启动，自动提竿并控制张力。"
    Mission.CRAFT->"前往选定地区的合成台，尝试合成一枚浓缩树脂，可能消耗材料。"
    Mission.WOOD->"站在树林里并装备王树瑞佑，按指定次数使用，间隔 16 秒。"
    else->m.note
}


@Composable private fun ToolRowPanel(label:String,note:String,open:()->Unit){
    Row(Modifier.fillMaxWidth().clip(round).background(Color.White).clickable(onClick=open).padding(16.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(Icons.Rounded.PlaylistPlay,null,tint=pine)
        Box(Modifier.weight(1f).padding(horizontal=12.dp)){Label(label,note)}
        Icon(Icons.Rounded.ChevronRight,null,tint=sage)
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
    var warning by remember{mutableStateOf<Launch?>(null)}
    var detail by remember{mutableStateOf<Mission?>(null)}
    var composer by remember{mutableStateOf(false)}
    var editing by remember{mutableStateOf(false)}
    var categoryTab by remember{mutableStateOf("全部")}
    var findTask by remember{mutableStateOf("")}
    var logged by remember{mutableStateOf(lib.loginConfirmed(provider))}
    var pins by remember{mutableStateOf(lib.prefs.getString("pins",null)?.split(",")?.mapNotNull{v->Mission.entries.find{it.name==v}}?:defaults)}
    var recent by remember{mutableStateOf(lib.prefs.getString("last",null))}
    fun toast(message:String)=Toast.makeText(ctx,message,Toast.LENGTH_LONG).show()
    fun save(p:Plan){plan=p;lib.save(p)}
    fun openMission(m:Mission){detail=m;editing=false}
    fun showScript(combat:Boolean){battle=combat;material="";editing=true}
    fun goBack(){when{
        (editing||page==3)&&!battle&&material.isNotBlank()->material=""
        editing->editing=false
        detail!=null->detail=null
        composer->composer=false
        else->page=0
    }}
    androidx.activity.compose.BackHandler(enabled=detail!=null||composer||page!=0){goBack()}
    fun launch(mode:Mode,solo:Mission?=null) {
        if(busy)return
        if(!lib.prefs.getBoolean("consent",false)){warning=Launch(mode,solo);return}
        val current=plan.forMission(solo)
        val target=provider
        busy=true
        scope.launch {
            try {
                if(mode==Mode.TASK)withContext(Dispatchers.IO){lib.checkPlan(current)}
                if(solo!=null){
                    recent=solo.name
                    lib.prefs.edit().putString("last",solo.name).apply()
                }
                lib.launch(mode,target,solo)
            } catch(e:Exception){toast(e.message?:"无法启动")} finally {busy=false}
        }
    }
    DisposableEffect(ctx,provider){
        val observer=LifecycleEventObserver{_,event-> if(event==Lifecycle.Event.ON_RESUME){
            history=lib.prefs.getString("history","").orEmpty()
            logged=lib.loginConfirmed(provider)
            plan=lib.plan()
        }}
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
        routes.filter{(query.isNotBlank()||it.kind==category)&&(nation=="全部国家"||it.nation==nation)&&(it.title+it.nation+it.material).contains(query.trim(),true)}
    }
    val groups=remember(group){group.groupBy{it.material}.entries.toList()}
    val filtered=remember(group,material){if(material.isBlank())emptyList()else group.filter{it.material==material}}
    val scroll=androidx.compose.foundation.lazy.rememberLazyListState()
    val routeTitle=routes.getOrNull(plan.routeId)?.title?.substringAfterLast('/')?:routeName
    val domainName=remember(plan.domainId){lib.anchors.firstOrNull{it.farm&&it.id==plan.domainId}?.name}
    val active=detail
    val sub=editing||active!=null||composer
    val visiblePage=when{editing->3;active!=null->5;composer->6;else->page}
    fun caption(m:Mission)=when(m){
        Mission.ROUTE->if(plan.routeId>=-1)routeTitle else "按国家和材料选择路线"
        Mission.DOMAIN->(domainName?:"选择秘境或掉落物")+" · "+lib.goal(m)+" 次"
        Mission.COMBAT->(if(plan.recommend)"按队伍推荐" else "自定义策略")+" · "+lib.goal(m)+" 轮"
        Mission.DAILY->"领取历练点奖励"
        Mission.GUILD->plan.guild+" · 每日奖励与探索派遣"
        else->m.note
    }
    LaunchedEffect(visiblePage,detail,battle,nation,category,material,categoryTab){scroll.scrollToItem(0)}
    Scaffold(bottomBar={
        if(!sub){
            NavigationBar(tonalElevation=0.dp,containerColor=Color.White) {
                navigation.forEachIndexed { i,(name,icon)->
                    NavigationBarItem(page==i,{if(i==2)launch(Mode.PLAY) else {page=i;material=""}},
                        icon={Icon(icon,null,tint=if(page==i||i==2)pine else sage)},label={Text(name)})
                }
            }
        }else Surface(color=Color.White){
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp,12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                when{
                    editing->Button({editing=false},Modifier.weight(1f).height(50.dp)){Text("返回任务设置")}
                    active!=null->{
                        val added=active in plan.queue
                        OutlinedButton({save(plan.copy(queue=if(added)plan.queue-active else plan.queue+active))},Modifier.height(50.dp)){
                            Text(if(added)"移出组合" else "加入组合")
                        }
                        val needsRoute=active==Mission.ROUTE&&plan.routeId< -1
                        Button({if(needsRoute)showScript(false) else launch(Mode.TASK,active)},Modifier.weight(1f).height(50.dp),enabled=!busy){
                            Icon(if(needsRoute)Icons.Rounded.Map else Icons.Rounded.PlayArrow,null)
                            Text(if(needsRoute)"选择路线" else "单独启动")
                        }
                    }
                    else->Button({launch(Mode.TASK)},Modifier.weight(1f).height(50.dp),enabled=!busy&&plan.queue.isNotEmpty()){
                        Text("运行组合 · ${plan.queue.size} 项")
                    }
                }
            }
        }
    }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset)){
            Row(Modifier.fillMaxWidth().padding(16.dp,10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                if(sub)IconButton({goBack()}){Icon(Icons.Rounded.ArrowBack,"返回")}
                else Image(painterResource(R.drawable.seed),null,Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)))
                val title=when(visiblePage){0->"纳西妲小助手";1->"独立任务";3->"脚本库";5->active!!.label;6->"组合计划";else->"运行记录"}
                Text(title,fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                if(visiblePage==1)TextButton({composer=true}){Icon(Icons.Rounded.PlaylistPlay,null);Text("组合计划")}
                else if(visiblePage==5 && active!=null){
                    val pinned=active in pins
                    IconButton({
                        pins=if(pinned)pins-active else pins+active
                        lib.prefs.edit().putString("pins",pins.joinToString(","){it.name}).apply()
                        toast(if(pinned)"已从首页移除" else "已添加到首页")
                    }){Icon(if(pinned)Icons.Rounded.Star else Icons.Rounded.StarBorder,if(pinned)"取消收藏" else "收藏到首页",tint=if(pinned)Color(0xffaa7428) else sage)}
                }else if(visiblePage==3)TextButton({importer.launch(arrayOf("*/*"))}){Text("导入文件")}
                else if(visiblePage==0)Text("预览版",Modifier.background(mint,round).padding(10.dp,5.dp),color=pine,fontSize=12.sp)
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().weight(1f),contentPadding=PaddingValues(16.dp,4.dp,16.dp,24.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp),state=scroll) {
            when(visiblePage) {
                0->{
                    item{
                        Column(Modifier.fillMaxWidth().clip(round).background(Brush.linearGradient(listOf(Color(0xff10473f),Color(0xff26745c)))).padding(18.dp),
                            verticalArrangement=Arrangement.spacedBy(12.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Icon(Icons.Rounded.Cloud,null,tint=Color(0xffd0edbc))
                                Text("  云游戏账号",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp)
                            }
                            Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha=.11f),RoundedCornerShape(16.dp)).padding(4.dp)){
                                Provider.entries.forEach{p->
                                    val on=provider==p
                                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if(on)Color.White else Color.Transparent).clickable{
                                        provider=p;logged=lib.loginConfirmed(p);lib.prefs.edit().putString("provider",p.name).apply()
                                    }.padding(vertical=12.dp),contentAlignment=Alignment.Center){
                                        Text(p.label,color=if(on)pine else Color.White,fontWeight=FontWeight.Medium)
                                    }
                                }
                            }
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(if(logged)"已确认登录，任务使用桌面版" else "首次使用请先登录手机版",Modifier.weight(1f),color=Color(0xffe1f2e6),fontSize=13.sp)
                                Button({launch(Mode.LOGIN)},colors=ButtonDefaults.buttonColors(containerColor=Color(0xffdff2c5),contentColor=ink)){
                                    Text(if(logged)"切换账号" else "手机登录")
                                }
                            }
                        }
                    }
                    item {Row(verticalAlignment=Alignment.CenterVertically){
                        Text("常用任务",Modifier.weight(1f),fontSize=18.sp,fontWeight=FontWeight.Bold)
                        TextButton({page=1}){Text("全部任务");Icon(Icons.Rounded.ChevronRight,null)}
                    }}
                    if(pins.isEmpty())item{Text("打开任务，点右上角星标即可添加到首页。",color=sage)}
                    items(pins.chunked(2)){row->
                        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            for(m in row){
                                Column(Modifier.weight(1f).clip(round).background(Color.White).clickable{openMission(m)}.padding(15.dp),
                                    verticalArrangement=Arrangement.spacedBy(7.dp)){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        TaskIcon(m);Spacer(Modifier.weight(1f));Icon(Icons.Rounded.ChevronRight,null,tint=sage)
                                    }
                                    Text(m.label,fontWeight=FontWeight.Bold,fontSize=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    Text(caption(m),color=sage,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                            }
                            if(row.size<2)Spacer(Modifier.weight(1f))
                        }
                    }
                    Mission.entries.firstOrNull{it.name==recent}?.let{last->
                        item{Text("上次选择",fontWeight=FontWeight.Bold,fontSize=16.sp)}
                        item{ToolRow(last,caption(last)){openMission(last)}}
                    }
                    item{ToolRowPanel("组合计划",if(plan.queue.isEmpty())"按需组合多项任务" else plan.queue.joinToString(" → "){it.label}){composer=true}}
                }
                1->{
                    item{
                        OutlinedTextField(findTask,{findTask=it},Modifier.fillMaxWidth(),placeholder={Text("搜索任务或功能")},singleLine=true,
                            leadingIcon={Icon(Icons.Rounded.Search,null)},shape=RoundedCornerShape(18.dp),
                            trailingIcon={if(findTask.isNotEmpty())IconButton({findTask=""}){Icon(Icons.Rounded.Close,"清空")}})
                    }
                    item{Choices(listOf("全部")+groupsOfTools.map{it.first},categoryTab){categoryTab=it}}
                    var matches=0
                    for((name,tasks) in groupsOfTools){
                        if(categoryTab!="全部"&&categoryTab!=name)continue
                        val visible=tasks.filter{(name+it.label+it.note).contains(findTask.trim(),true)}
                        if(visible.isEmpty())continue
                        matches+=visible.size
                        item{Text(name,Modifier.padding(top=4.dp),fontWeight=FontWeight.Bold,fontSize=17.sp)}
                        items(visible,key={it.name}){m->ToolRow(m,caption(m)){openMission(m)}}
                    }
                    if(matches==0)item{Text("没有匹配的任务，试试切换分类。",color=sage)}
                }
                5->{
                    val m=active!!
                    item{Panel{
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            TaskIcon(m,true);Label("运行条件",provider.label+" · 桌面模式")
                        }
                        Text(hint(m),fontSize=14.sp,lineHeight=22.sp,color=sage)
                    }}
                    if(m==Mission.DOMAIN)item{Panel{
                        Label("目标秘境",domainName?:"未选择时，从选关页或挑战机关前开始")
                        DomainChoice(lib,plan.domainId){save(plan.copy(domainId=it))}
                        ResinChoice(lib)
                    }}
                    if(m==Mission.GUILD||m==Mission.CRAFT)item{Panel{
                        Label("目标地区")
                        val towns=if(m==Mission.GUILD)listOf("蒙德","璃月","稻妻","须弥","枫丹","挪德卡莱") else listOf("蒙德","璃月","枫丹","稻妻")
                        if(m==Mission.GUILD)Choices(towns,plan.guild){save(plan.copy(guild=it))}
                        else{
                            var craftTown by remember{mutableStateOf(lib.prefs.getString("craftTown","蒙德").orEmpty())}
                            Choices(towns,craftTown){craftTown=it;lib.prefs.edit().putString("craftTown",it).apply()}
                        }
                    }}
                    if(m==Mission.ROUTE)item{Panel{
                        Label("目标路线",routeName)
                        OutlinedButton({showScript(false)},Modifier.fillMaxWidth()){Text(if(plan.routeId< -1)"浏览材料和国家" else "更换路线")}
                        if(plan.routeId>=0)ToggleLine("连续执行全部路段",plan.allLegs){save(plan.copy(allLegs=!plan.allLegs))}
                    }}
                    if(m==Mission.TELEPORT)item{Panel{
                        var show by remember{mutableStateOf(false)}
                        var filter by remember{mutableStateOf("")}
                        var country by remember{mutableStateOf("全部")}
                        var chosen by remember{mutableIntStateOf(lib.prefs.getInt("anchor",-1))}
                        val points=remember{lib.anchors.filter{it.kind!="Other"&&it.name.isNotBlank()}}
                        val region=points.firstOrNull{it.id==chosen}
                        Label("传送目标",region?.let{it.country+" · "+it.area+" · "+it.name+" #"+it.id}?:"先选择已解锁的锚点")
                        OutlinedButton({show=true},Modifier.fillMaxWidth()){Text("选择传送点")}
                        if(show)AlertDialog(onDismissRequest={show=false},title={Text("选择传送点")},text={
                            Column{
                                OutlinedTextField(filter,{filter=it},placeholder={Text("名称、区域或编号")},singleLine=true)
                                Choices(listOf("全部")+points.map{it.country}.filter{it.isNotBlank()}.distinct(),country){country=it}
                                LazyColumn(Modifier.heightIn(max=360.dp)){
                                    items(points.filter{(country=="全部"||country==it.country)&&(it.country+it.name+it.area+it.id).contains(filter.trim())}){a->
                                        Column(Modifier.fillMaxWidth().clickable{
                                            chosen=a.id;lib.prefs.edit().putInt("anchor",chosen).apply();show=false
                                        }.padding(vertical=10.dp)){
                                            Text(a.name+" #"+a.id,fontWeight=FontWeight.Medium)
                                            Text(a.country+" · "+a.area+"  ("+a.pos.x.toInt()+", "+a.pos.y.toInt()+")",fontSize=12.sp,color=sage)
                                        }
                                    }
                                }
                            }
                        },confirmButton={TextButton({show=false}){Text("关闭")}})
                    }}
                    if(m==Mission.CARDS)item{Panel{
                        var order by remember{mutableStateOf(lib.prefs.getString("cards","231").orEmpty())}
                        var passTurn by remember{mutableStateOf(lib.prefs.getBoolean("passTurn",false))}
                        Label("技能顺序","按右下角技能从右往左编号，输入 1、2、3，最多 16 步。")
                        OutlinedTextField(order,{v->if(v.length<=16&&v.all{it in '1'..'3'}){order=v;lib.prefs.edit().putString("cards",v).apply()}},singleLine=true,label={Text("技能编号")})
                        ToggleLine("已行动且骰子不足时结束回合",passTurn){passTurn=!passTurn;lib.prefs.edit().putBoolean("passTurn",passTurn).apply()}
                    }}
                    if(m==Mission.SALVAGE)item{Panel{
                        var stars by remember{mutableIntStateOf(lib.prefs.getInt("stars",3))}
                        Label("筛选星级上限","按默认勾选状态排除更高星级。请核对选项与物品，应用不会点击最终分解。")
                        Choices(listOf("1 星","2 星","3 星","4 星"),"$stars 星"){
                            stars=it.first().digitToInt();lib.prefs.edit().putInt("stars",stars).apply()
                        }
                    }}
                    if(m.counted)item{Panel{CountGoal(lib,m)}}
                    if(m in listOf(Mission.COMBAT,Mission.DOMAIN,Mission.BOSS,Mission.ROUTE,Mission.LEYLINE))item{Panel{
                        Label("战斗策略",if(plan.recommend)"按队伍推荐 · "+plan.party.ifBlank{"自动识别角色"} else "自定义 · "+plan.party.ifBlank{"按编号切换角色"})
                        OutlinedButton({showScript(true)},Modifier.fillMaxWidth()){Text("配置队伍与策略")}
                    }}
                    item{Text(if(logged)"设置已保存。单独启动只运行本项。" else "首次启动将先打开手机登录页。",color=sage,fontSize=13.sp)}
                }
                6->{
                    item{Panel{
                        Label("组合模板","选择模板会替换当前组合，不影响各任务的独立设置。")
                        Choices(listOf("日常领奖","刷本后领奖","清空"),""){preset->
                            val daily=listOf(Mission.DAILY,Mission.GUILD,Mission.PASS,Mission.MAIL)
                            save(plan.copy(queue=when(preset){"清空"->emptyList();"刷本后领奖"->listOf(Mission.DOMAIN)+daily;else->daily}))
                        }
                    }}
                    item{Label("执行顺序","点击任务名称可以修改目标")}
                    if(plan.queue.isEmpty())item{Text("请从下方添加任务。",color=sage)}
                    items(plan.queue,key={it.name}){m->
                        val i=plan.queue.indexOf(m)
                        Row(Modifier.fillMaxWidth().clip(round).background(Color.White).padding(start=14.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f).clickable{openMission(m)}.padding(vertical=12.dp)){
                                Text("${i+1}   ${m.label}",fontWeight=FontWeight.Bold)
                                Text(caption(m),color=sage,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                            listOf(-1,1).forEach{d->
                                IconButton({save(plan.copy(queue=plan.queue.toMutableList().apply{java.util.Collections.swap(this,i,i+d)}))},enabled=i+d in plan.queue.indices){
                                    Icon(if(d<0)Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,if(d<0)"上移" else "下移")
                                }
                            }
                            IconButton({save(plan.copy(queue=plan.queue-m))}){Icon(Icons.Rounded.RemoveCircleOutline,"移除")}
                        }
                    }
                    item{Text("添加任务",fontWeight=FontWeight.Bold)}
                    items(Mission.entries.filter{it !in plan.queue},key={it.name}){m->
                        TextButton({save(plan.copy(queue=plan.queue+m))},Modifier.fillMaxWidth()){
                            Icon(Icons.Rounded.Add,null);Text(m.label,Modifier.weight(1f).padding(start=10.dp))
                        }
                    }
                }
                3->{
                    item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                        FilterChip(!battle,{battle=false},{Text("采集路线")})
                        FilterChip(battle,{battle=true},{Text("战斗策略")})
                        Spacer(Modifier.weight(1f))
                        if(!editing)TextButton({openMission(if(battle)Mission.COMBAT else Mission.ROUTE)}){Text("去运行")}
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
    }
    selected?.let { r-> RouteDialog(lib,r,{selected=null}){save(plan.copy(routeId=r.id,section=it,allLegs=false));selected=null;material="";if(editing)editing=false else openMission(Mission.ROUTE)} }
    warning?.let { mode ->
        AlertDialog(onDismissRequest={warning=null},title={Text("进入云游戏前")},text={Text("请在平台网页自行登录、验证和排队。云游戏可能消耗时长，自动操作有误触和账号风险。秘境、合成、恢复和烹饪等任务可能消耗树脂、食物或材料。仅在游戏画面内使用，切到后台即停。")},
            confirmButton={TextButton({lib.prefs.edit().putBoolean("consent",true).apply();warning=null;launch(mode.mode,mode.mission)}){Text("了解并继续")}},
            dismissButton={TextButton({warning=null}){Text("返回")}})
    }
}
