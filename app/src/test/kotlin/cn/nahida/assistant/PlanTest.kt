package cn.nahida.assistant

import org.junit.Assert.*
import org.junit.Test

class PlanTest {
    @Test fun uaBoundary(){
        val desktop=userAgent(Mode.TASK,"Chrome/145.3 Android Mobile")
        assertTrue("Windows NT" in desktop && "Android" !in desktop && "Mobile" !in desktop)
        val mobile=userAgent(Mode.PLAY,"Chrome/142.0")
        assertTrue("Mobile" in mobile && "Android" in mobile && "142." in mobile)
        for(p in Provider.entries)for(mode in Mode.entries) assertTrue(java.net.URI(p.entry(mode)).host in p.domains)
    }
    @Test fun loginAndResume(){
        assertEquals(Mode.LOGIN,initialMode(Mode.TASK,false))
        assertEquals(Mode.TASK,initialMode(Mode.TASK,true))
        assertEquals(Mode.PLAY,initialMode(Mode.PLAY,false))
        assertTrue("Mobile" in userAgent(Mode.LOGIN,"Chrome/140.0"))
        assertTrue("/m/" in Provider.OFFICIAL.entry(Mode.LOGIN))
    }
    @Test fun separateTask(){
        val p=Plan(listOf(Mission.DAILY,Mission.DOMAIN),3,"","",-2)
        Mission.entries.forEach { assertEquals(listOf(it),p.forMission(it).queue) }
        assertEquals(listOf(Mission.DAILY,Mission.DOMAIN),p.forMission(null).queue)
    }
    @Test fun embeddedViewport(){
        val box=displayBox(720,405,true)
        assertEquals(1920,box.w)
        assertEquals(.375f,box.scale,.0001f)
        assertEquals(0,box.top)
        assertEquals(240,displayBox(2400,1080,true).left)
        assertEquals(1f,displayBox(720,405,false).scale,0f)
        assertEquals(Crop(24,260,744,665),streamCrop(24,260,720,405,listOf(-.001,0.0,1.002,1.0)))
        assertEquals(Crop(10,170,266,314),streamCrop(10,170,256,144,listOf(0.0,0.0,1.0,1.0)))
        assertNull(streamCrop(24,260,720,405,listOf(-.5,0.0,1.0,1.0)))
    }
    @Test fun pathCommands(){
        val s=Step(Point(.0,.0),"path","combat_script","walk","wait(0.2);万叶 e(wait,hold),attack(0.2);keypress(F);walk(s, 0.2)")
        validateRoute(listOf(s))
        val ops=s.commands()
        assertEquals(Op("wait",200),ops.first())
        assertTrue(Op("actor/万叶",120) in ops)
        assertTrue(Op("skillWait",850) in ops)
        assertTrue(ops.any{it.code=="f"})
        assertEquals("middle",s.copy(params="keydown(VK_LCONTROL),wait(1),keyup(VK_LCONTROL),keypress(VK_MBUTTON)").commands().last().code)
        assertTrue(runCatching{validateRoute(listOf(s.copy(params="eval(alert())")))}.isFailure)
    }
    @Test fun preset(){assertEquals(4,parseCombat(DEFAULT_SCRIPT,emptyList()).count{it.code=="attack"})}
    @Test fun mapping(){
        val items=parseCombat("// 测试\n纳西妲 e(hold), wait(0.5), q, attack(1.2)",listOf("钟离","纳西妲"))
        assertEquals("2",items.first().code)
        assertTrue(Op("e",850) in items && Op("wait",500) in items)
    }
    @Test fun unsafeCommands(){
        for(raw in listOf("","1 eval(alert())","1 keypress(f1)","1 wait(9999)","1 keydown(q)","1 keyup(e)","5 e","神里绫华 e")){
            assertTrue(raw,runCatching{parseCombat(raw,emptyList())}.isFailure)
        }
    }
    @Test fun multiTeam(){
        val ops=parseCombat("甲 skill,burst,check,ready\n乙 moveby(0, 320),click(middle)\n丙 e\n丁 e\n戊 unknown", listOf("乙","甲"))
        assertEquals("2",ops.first().code)
        assertTrue(ops.any{it.code=="move/0/320"})
        assertTrue(ops.any{it.code=="middle"})
    }
    @Test fun path(){
        val route=parseRoute("""{"positions":[{"type":"teleport","x":100,"y":-5},{"type":"target","x":103,"y":-1}]}""")
        validateRoute(route)
        assertEquals(listOf(route,route),sections(route+route))
        assertEquals(5.0,route[0].pos.distance(route[1].pos),.001)
        assertThrows(IllegalArgumentException::class.java){ validateRoute(route+route) }
        assertThrows(IllegalArgumentException::class.java){ parseRoute("""{"positions":[]}""") }
    }
    @Test fun bundledScripts(){
        val root=java.io.File("build/catalog")
        val routes=org.json.JSONArray(root.resolve("routes.json").readText())
        assertTrue(routes.length()>=5300)
        var usable=0
        var partial=0
        var legs=0
        java.util.zip.ZipFile(root.resolve("routes.zip")).use{archive->
            assertEquals(routes.length(),archive.size())
            for(i in 0 until routes.length()){
                val raw=archive.getInputStream(archive.getEntry(i.toString())).bufferedReader().use{it.readText()}
                val pts=runCatching{parseRoute(raw)}.getOrNull()?:continue
                if(sections(pts).all{runCatching{validateRoute(it)}.isSuccess})usable++
                val supported=sections(pts).count{runCatching{validateRoute(it)}.isSuccess}
                if(supported>0)partial++
                legs+=supported
            }
        }
        assertTrue("没有足够可用的单段路线",usable>100)
        val scripts=org.json.JSONObject(root.resolve("combat.json").readText())
        assertEquals(22,scripts.length())
        val ops=parseCombat(scripts.getString("神鹤万钟"),listOf("钟离","申鹤","枫原万叶","神里凌华"))
        assertTrue(ops.size>20)
        val summary="离线资源校验通过 $usable / ${routes.length()} 条整线通过，$partial 条包含可选路段，共 $legs 段，22 份策略已装载。"
        println(summary)
        System.getenv("GITHUB_STEP_SUMMARY")?.let { java.io.File(it).appendText(summary+"\n") }
        java.io.File("build/checked.txt").writeText(summary)
    }
    @Test fun worldCoordinateOrder(){
        val points=readAnchors(java.io.File("src/main/assets/tp.json").readText())
        val d=points.first{it.name=="仲夏庭园"}
        assertEquals(-1559.558,d.pos.x,.002)
        assertEquals(2488.915,d.pos.y,.002)
        val first=parseRoute(java.io.File("src/main/assets/冒险家协会_蒙德.json").readText()).first().pos
        assertEquals("蒙德",points.minBy{it.pos.distance(first)}.country)
    }
    @Test fun projectionRejectsBadMatches(){
        val ok=(0..12).map{i->Point(i*22.0,i*9.0)}.map{Pairing(it,Point(240-it.x*.3,135-it.y*.3))}
        val projection=project(ok+Pairing(Point(500.0,100.0),Point(22.0,271.0)))!!
        assertEquals(.3,projection.scale,.001)
        assertEquals(.5,projection.screen(Point(0.0,0.0)).x,.001)
        assertNull(project(ok.take(4)))
    }
    @Test fun specializedPartyWins(){
        val pool=mapOf("通用" to "甲 e\n乙 q\n丙 e\n丁 e\n戊 e","专用" to "乙 q\n甲 e")
        val best=recommend(pool,listOf("甲","乙"))
        assertEquals("专用",best.name)
        assertEquals("2",best.ops.first().code)
    }
    @Test fun compassHandedness(){
        assertEquals("a",movementKeys(-2))
        assertEquals("d",movementKeys(2))
        assertEquals("s",movementKeys(4))
    }
    @Test fun atlas(){
        val layer=Layer("test",200.0,500.0,3.0,0,1000,1000)
        assertTrue(layer.covers(Point(100.0,400.0)))
        assertEquals(60.0,layer.x(Point(100.0,400.0)),.001)
        assertFalse(layer.covers(Point(999.0,400.0)))
    }
}
