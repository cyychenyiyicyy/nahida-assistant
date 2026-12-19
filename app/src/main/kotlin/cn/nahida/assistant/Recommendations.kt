package cn.nahida.assistant

data class Rotation(val name:String,val ops:List<Op>,val source:String)
fun Plan.members()=party.trim().split(Regex("[,，\\s]+")).filter{it.isNotBlank()}
fun recommend(scripts:Map<String,String>,party:List<String>):Rotation {
    if(party.isEmpty())return Rotation("四人通用轮换",parseCombat(DEFAULT_SCRIPT,emptyList()),DEFAULT_SCRIPT)
    require(party.size<=4 && party.distinct().size==party.size){"队伍最多四人，不能重复"}
    val options=scripts.mapNotNull { (name,raw)->
        val lines=raw.removePrefix("\uFEFF").lines().map{it.substringBefore("//").trim()}.filter{it.isNotBlank()}
        val chars=lines.map{it.substringBefore(" ").substringBefore("\t")}.toSet()
        if(!chars.containsAll(party))return@mapNotNull null
        val selected=lines.filter{it.substringBefore(" ").substringBefore("\t") in party}.joinToString("\n")
        val ops=runCatching{parseCombat(selected,party)}.getOrNull()?:return@mapNotNull null
        val rank=when{
            chars.size==party.size -> 400
            chars.size<=10 -> 300
            "全配队通用" in name -> 200
            else -> 100
        }
        rank to Rotation(name,ops,selected)
    }
    return options.maxByOrNull{it.first}?.second?:run {
        val known=party.mapIndexed{index,character->
            val line=scripts.entries.sortedByDescending{"全配队通用" in it.key}.firstNotNullOfOrNull{(_,text)->
                text.lines().map{it.trim()}.firstOrNull{it.substringBefore(" ")==character&&runCatching{parseCombat(it,party)}.isSuccess}
            }
            line?:"${index+1} e, q, attack(1.5)"
        }.joinToString("\n")
        Rotation("按角色组合 · 未匹配位使用通用动作",parseCombat(known,party),known)
    }
}
