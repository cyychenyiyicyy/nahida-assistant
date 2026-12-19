package cn.nahida.assistant

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun SessionPanel(host:View,provider:Provider,mode:Mode,requested:Mode,full:Boolean,solo:Mission?,
                 lib:Library,message:String,events:List<String>,running:Boolean,talk:Boolean,pick:Boolean,
                 expand:()->Unit,exit:()->Unit,reload:()->Unit,confirm:()->Unit,login:()->Unit,
                 run:()->Unit,toggleTalk:()->Unit,togglePick:()->Unit,choose:(Mission)->Unit){
    val loginPage=mode==Mode.LOGIN
    val desktop=mode==Mode.TASK
    var switching by remember{mutableStateOf(false)}
    var livePlan by remember(solo){mutableStateOf(lib.session(solo))}
    var goal by remember(solo){mutableIntStateOf(solo?.let{lib.goal(it)}?:1)}
    var small by remember{mutableStateOf(false)}
    var minimal by remember(full){mutableStateOf(false)}
    val title=when(mode){Mode.LOGIN->"手机登录";Mode.TASK->solo?.label?:"组合运行";Mode.PLAY->"自由游玩"}
    BackHandler {when{full->expand();running->run();else->exit()}}
    Box(Modifier.fillMaxSize().background(if(full)Color.Black else paper)){
        Column(if(full)Modifier.fillMaxSize() else Modifier.fillMaxSize().safeDrawingPadding().imePadding()){
            if(!full) {
                Row(Modifier.fillMaxWidth().padding(6.dp,5.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(exit){Icon(Icons.Rounded.ArrowBack,"退出")}
                    Column(Modifier.weight(1f)){
                        Text(title,fontWeight=FontWeight.Bold,fontSize=18.sp)
                        Text(provider.label+"  ·  "+if(desktop)"桌面模式" else "手机模式",color=sage,fontSize=12.sp)
                    }
                    if(!loginPage)TextButton(login,enabled=!running){Text("重新登录")}
                    IconButton(reload,enabled=!running){Icon(Icons.Rounded.Refresh,"刷新")}
                }
                if(loginPage)Text(message,Modifier.padding(18.dp,0.dp,18.dp,12.dp),fontSize=14.sp,color=sage)
            }
            val frame=when {
                full ->Modifier.fillMaxSize()
                loginPage ->Modifier.fillMaxWidth().weight(1f)
                else ->Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(if(small).58f else 1f)
                    .padding(horizontal=if(small)0.dp else 12.dp).aspectRatio(16f/9f).clip(RoundedCornerShape(16.dp))
            }
            AndroidView(factory={host},modifier=frame.background(Color.Black))
            if(!full && loginPage) {
                Button(confirm,Modifier.fillMaxWidth().padding(16.dp).heightIn(min=50.dp)){
                    Text(if(requested==Mode.TASK)"已登录，进入桌面任务" else "已登录，返回首页")
                }
            }else if(!full){
                Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
                    TextButton({small=!small}){Icon(if(small)Icons.Rounded.OpenInFull else Icons.Rounded.CloseFullscreen,null,Modifier.size(18.dp));Text(if(small)" 放大" else " 缩小")}
                    Spacer(Modifier.weight(1f))
                    TextButton(expand){Icon(Icons.Rounded.Fullscreen,null);Text("全屏")}
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)){
                    Panel{
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(9.dp).background(if(running)Color(0xff2ca35d) else Color(0xffafbcac),RoundedCornerShape(9.dp)))
                            Text(if(running)"  运行中" else if(desktop)"  任务控制" else "  游玩辅助",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                            if(desktop)TextButton({switching=true},enabled=!running){Text("切换任务")}
                        }
                        if(desktop){
                            Text(livePlan.queue.joinToString("  →  "){it.label+if(it.counted)" × "+(if(it==solo)goal else lib.goal(it)) else ""},color=pine,fontWeight=FontWeight.Medium)
                        }else{
                            ToggleLine("自动对话",talk,toggleTalk)
                            ToggleLine("自动拾取",pick,togglePick)
                        }
                        Text(message,color=sage,fontSize=14.sp,lineHeight=20.sp)
                    }
                    if(desktop && !running && solo!=null && solo.counted)Panel{
                        if(solo==Mission.DOMAIN){
                            DomainChoice(lib,livePlan.domainId){id->
                                lib.save(lib.plan().copy(domainId=id))
                                livePlan=lib.session(solo)
                            }
                            ResinChoice(lib)
                        }
                        CountGoal(lib,solo){goal=it}
                    }
                    if(desktop && events.isNotEmpty()){
                        Text("本次记录",fontWeight=FontWeight.Bold)
                        events.take(12).forEach{Text(it,fontSize=13.sp,color=sage)}
                    }
                    Spacer(Modifier.height(6.dp))
                }
                if(desktop)Button(run,Modifier.fillMaxWidth().padding(16.dp).heightIn(min=52.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=if(running)Color(0xff994331) else pine)){
                    Icon(if(running)Icons.Rounded.Stop else Icons.Rounded.PlayArrow,null)
                    Text(if(running)"停止任务" else "开始运行")
                }
            }
        }
        if(full)Row(Modifier.align(Alignment.TopCenter).padding(top=5.dp)
            .background(Color(0xdb143e35),round).horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
            CompositionLocalProvider(LocalContentColor provides Color.White){
                IconButton({minimal=!minimal}){Icon(if(minimal)Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,"收放工具栏")}
                if(!minimal){
                    if(desktop){
                        Text(message,Modifier.widthIn(max=192.dp),fontSize=12.sp,maxLines=2)
                        TextButton(run){Text(if(running)"停止任务" else "开始运行",color=Color.White)}
                    }else{
                        TextButton(toggleTalk){Text(if(talk)"关闭对话" else "自动对话",color=Color.White)}
                        TextButton(togglePick){Text(if(pick)"关闭拾取" else "自动拾取",color=Color.White)}
                    }
                    TextButton(expand){Text("返回小窗",color=Color.White)}
                }
            }
        }
    }
    if(switching)AlertDialog(onDismissRequest={switching=false},title={Text("切换任务")},text={
        LazyColumn{
            items(Mission.entries.toList()){m->
                val available=(m!=Mission.ROUTE||lib.plan().routeId>=-1)&&(m!=Mission.TELEPORT||lib.prefs.contains("anchor"))
                Row(Modifier.fillMaxWidth().clickable(enabled=available){choose(m);switching=false}.padding(vertical=14.dp)){
                    Text(m.label,Modifier.weight(1f),color=if(available)ink else sage)
                    if(!available)Text("请先设置目标",color=sage)
                    if(m==solo)Icon(Icons.Rounded.Check,null,tint=pine)
                }
            }
        }},confirmButton={TextButton({switching=false}){Text("取消")}})
}

@Composable fun ToggleLine(text:String,checked:Boolean,toggle:()->Unit){
    Row(Modifier.fillMaxWidth().clickable{toggle()},verticalAlignment=Alignment.CenterVertically){
        Text(text,Modifier.weight(1f))
        Switch(checked,{toggle()})
    }
}
