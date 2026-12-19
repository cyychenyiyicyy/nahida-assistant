package cn.nahida.assistant

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable fun Choices(labels:List<String>,chosen:String,change:(String)->Unit){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        labels.forEach{label-> FilterChip(chosen==label,{change(label)},{Text(label)})}
    }
}

@Composable fun DomainChoice(lib:Library,current:Int,choose:(Int)->Unit) {
    var show by remember{mutableStateOf(false)}
    var filter by remember{mutableStateOf("")}
    val domains=remember{lib.anchors.filter{it.farm}.sortedBy{it.country}}
    val picked=domains.firstOrNull{it.id==current}
    OutlinedButton({show=true},modifier=Modifier.fillMaxWidth()){
        Text(picked?.let{"${it.country} · ${it.name}  ›"}?:"选择秘境或掉落材料  ›")
    }
    Text(picked?.rewards?.ifBlank{"按游戏中已选难度开始"}?:"未指定时可从单人选关页或挑战机关前开始",fontSize=13.sp)
    if(show)AlertDialog(onDismissRequest={show=false},title={Text("秘境与掉落")},text={
        Column{
            OutlinedTextField(filter,{filter=it},label={Text("秘境、国家或材料")},singleLine=true)
            LazyColumn(Modifier.heightIn(max=380.dp)){
                item {TextButton({choose(0);show=false}){Text("从当前秘境开始")}}
                items(domains.filter{(it.country+it.name+it.rewards).contains(filter.trim())}){d->
                    Column(Modifier.fillMaxWidth().clickable{choose(d.id);show=false}.padding(vertical=13.dp)){
                        Text("${d.country} · ${d.name}",fontWeight=FontWeight.Bold)
                        if(d.rewards.isNotBlank())Text(d.rewards,fontSize=12.sp,color=Color(0xff52776b))
                    }
                }
            }
        }
    },confirmButton={TextButton({show=false}){Text("关闭")}})
}

@Composable fun BattleConfig(lib:Library,p:Plan,save:(Plan)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)){
            Text("按队伍推荐",fontWeight=FontWeight.Bold)
            Text("可留空自动识别四人队伍，识别不全时使用通用轮换。",fontSize=12.sp)
        }
        Switch(p.recommend,{save(p.copy(recommend=it))})
    }
    var picker by remember{mutableStateOf(-1)}
    if(p.recommend) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            repeat(4){i->
                val name=p.members().getOrNull(i)
                Column(Modifier.weight(1f).background(Color(0xffe6f3df),RoundedCornerShape(14.dp))
                    .clickable(enabled=i<=p.members().size){picker=i}.padding(9.dp)){
                    Text("${i+1} 号位",fontSize=11.sp)
                    Text(name?:"＋",fontSize=14.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
        val selected=remember(p.party){runCatching{recommend(lib.combat,p.members())}.getOrNull()}
        Text(selected?.let{"已选 · ${it.name}"}?:"请检查队伍位置",color=MaterialTheme.colorScheme.primary)
        if(selected!=null){
            Text(selected.source.take(240),fontSize=12.sp,lineHeight=18.sp)
            TextButton({save(p.copy(recommend=false,script=selected.source))}){Text("编辑这套策略")}
        }
        if(picker>=0) {
            var query by remember{mutableStateOf("")}
            AlertDialog(onDismissRequest={picker=-1},title={Text("第 ${picker+1} 位角色")},text={
                Column{
                    OutlinedTextField(query,{query=it},label={Text("搜索角色")},singleLine=true)
                    LazyColumn(Modifier.heightIn(max=340.dp)){
                        items(lib.avatars.filter{it.contains(query)&&it !in p.members()}){actor->
                            Text(actor,Modifier.fillMaxWidth().clickable{
                                val team=p.members().toMutableList()
                                if(picker>=team.size) team.add(actor) else team[picker]=actor
                                save(p.copy(party=team.joinToString("，")));picker=-1
                            }.padding(12.dp))
                        }
                    }
                }
            },confirmButton={TextButton({picker=-1}){Text("返回")}},dismissButton={TextButton({save(p.copy(party=""));picker=-1}){Text("清空队伍")}})
        }
    }
}

@Composable fun ResinChoice(lib:Library){
    var resin by remember{mutableStateOf(lib.prefs.getString("resin","原粹树脂").orEmpty())}
    Text("领取奖励时使用",fontWeight=FontWeight.Medium)
    Choices(listOf("原粹树脂","浓缩树脂"),resin){
        resin=it
        lib.prefs.edit().putString("resin",it).apply()
    }
    Text("没有所选树脂时会停止，不会自动购买或补充。",color=sage,fontSize=12.sp)
}
