package cn.nahida.assistant

import android.annotation.SuppressLint
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.opencv.android.OpenCVLoader
import kotlin.coroutines.resume
import kotlin.math.*

class CloudActivity:ComponentActivity() {
    private lateinit var web:WebView
    private lateinit var root:FrameLayout
    private lateinit var panel:LinearLayout
    private lateinit var info:TextView
    private lateinit var run:Button
    private lateinit var lib:Library
    private lateinit var mode:Mode
    private lateinit var provider:Provider
    private var overlay:View?=null
    private var callback:WebChromeClient.CustomViewCallback?=null
    private var engine:Job?=null
    private var active=false
    private var talk=false
    private var pick=false
    private var userTouch=false
    private var area=Rect()
    private val task get()=mode==Mode.TASK
    private val bridge by lazy { (if(task && provider==Provider.OFFICIAL) lib.text("ys-input.js")+"\n" else "")+lib.text("cloud.js")+"\n;true;" }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun trusted(url:String?):Boolean {
        val uri=Uri.parse(url.orEmpty())
        return uri.scheme=="https" && uri.host in provider.domains && uri.port in setOf(-1,443)
    }
    private fun immersive() {
        WindowCompat.getInsetsController(window,window.decorView).apply{
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    @SuppressLint("SetJavaScriptEnabled","ClickableViewAccessibility")
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        lib=Library(this)
        provider=Provider.valueOf(intent.getStringExtra("provider")!!)
        mode=Mode.valueOf(intent.getStringExtra("mode")!!)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // PixelCopy requires a readable app window. Frames stay in memory.
        WindowCompat.setDecorFitsSystemWindows(window,false)
        immersive()
        root=FrameLayout(this).apply{ setBackgroundColor(Color.BLACK) }
        web=WebView(this)
        root.addView(web,FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        web.settings.apply {
            javaScriptEnabled=true
            domStorageEnabled=true
            allowFileAccess=false
            allowContentAccess=false
            mediaPlaybackRequiresUserGesture=false
            mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            useWideViewPort=true
            loadWithOverviewMode=task
            userAgentString=userAgent(mode,userAgentString)
        }
        CookieManager.getInstance().apply { setAcceptCookie(true);setAcceptThirdPartyCookies(web,true) }
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean =
                request.url.scheme!="https"
            override fun onPageStarted(view:WebView,url:String?,favicon:Bitmap?){
                if(engine!=null)stop("网页切换，已停止")
                if(task)info.text="登录并进入游戏后点开始"
            }
            override fun onPageFinished(view:WebView,url:String?) {
                CookieManager.getInstance().flush()
                if(task)info.text=if(provider==Provider.NETEASE)"网易 · 请选择电脑版原神" else "桌面模式 · 进入游戏后开始"
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError) {
                if(request.isForMainFrame)Toast.makeText(this@CloudActivity,"加载失败，请检查网络后刷新",Toast.LENGTH_LONG).show()
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onShowCustomView(view:View,cb:CustomViewCallback) {
                if(overlay!=null){cb.onCustomViewHidden();return}
                overlay=view;callback=cb
                root.addView(view,FrameLayout.LayoutParams(-1,-1));panel.bringToFront();immersive()
            }
            override fun onHideCustomView(){hideVideo()}
        }
        controls()
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){if(overlay!=null)hideVideo() else if(engine!=null)stop("已停止") else finish()}
        })
        web.loadUrl(provider.entry(mode))
    }
    private fun hideVideo(){
        val old=overlay?:return
        overlay=null
        root.removeView(old)
        val cb=callback;callback=null;cb?.onCustomViewHidden()
    }
    private fun controls() {
        panel=LinearLayout(this).apply {
            gravity=Gravity.CENTER_VERTICAL
            background=GradientDrawable().also{it.cornerRadius=dp(22).toFloat();it.setColor(0xe619453d.toInt())}
            setPadding(dp(3),0,dp(3),0)
        }
        root.addView(panel,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply{topMargin=dp(5)})
        fun button(name:String,click:(Button)->Unit):Button {
            val btn=Button(this).apply {
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
                isAllCaps=false;text=name;textSize=12f;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                setPadding(dp(9),0,dp(9),0);setTextColor(Color.WHITE);setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener{click(this)}
            }
            panel.addView(btn,LinearLayout.LayoutParams(-2,dp(39)));return btn
        }
        button("✦"){b->
            val expand=panel.getChildAt(1).visibility==View.GONE
            for(i in 1 until panel.childCount)panel.getChildAt(i).visibility=if(expand)View.VISIBLE else View.GONE
            b.text=if(expand)"✦" else if(engine!=null)"✦ 运行中" else "✦"
        }
        info=TextView(this).apply{ textSize=11f;setTextColor(0xffd7edc0.toInt());maxWidth=dp(185);maxLines=2 }
        if(task){
            panel.addView(info)
            run=button("开始"){if(engine!=null)stop("已手动停止") else start()}
        } else {
            button("自动对话 · 关"){talk=!talk;syncPlay()}
            button("自动拾取 · 关"){pick=!pick;syncPlay()}
        }
        button("刷新"){stop("刷新");web.reload()}
        button("退出"){stop("退出");finish()}
    }
    private fun syncPlay(){
        (panel.getChildAt(1) as Button).text="自动对话 · "+if(talk)"开" else "关"
        (panel.getChildAt(2) as Button).text="自动拾取 · "+if(pick)"开" else "关"
        if(!talk&&!pick){if(engine!=null)stop("辅助已关闭")}
        else if(engine==null)start()
    }
    private fun stop(message:String){
        val running=engine
        engine=null
        running?.cancel()
        if(::web.isInitialized)web.evaluateJavascript("window.nahida?.stop()",null)
        if(!::panel.isInitialized)return
        (panel.getChildAt(0) as Button).text="✦"
        if(task){info.text=message;run.text="开始"}
        else {talk=false;pick=false;syncPlay()}
        if(running!=null) lib.log(message)
    }
    private fun start(){
        if(!active || !trusted(web.url)){
            Toast.makeText(this,"请在服务商网页完成登录后再启用",Toast.LENGTH_LONG).show()
            if(!task){talk=false;pick=false;syncPlay()}
            return
        }
        if(task)run.text="停止"
        val job=lifecycleScope.launch(start=CoroutineStart.LAZY) {
            var result="已停止"
            try {
                check(OpenCVLoader.initLocal()){"无法加载识别组件"}
                check(js(bridge)=="true"){"网页桥接加载失败"}
                val viewport=viewport()
                if(task)require(abs(viewport.width().toDouble()/viewport.height()-16.0/9)<.09){"请切换到 16:9 桌面串流"}
                lib.log("${provider.label} · "+if(task)"启动任务" else "启动游玩辅助")
                withContext(Dispatchers.Default){
                    Sight(lib).use { sight ->
                        if(task) {
                            val plan=lib.plan()
                            lib.checkPlan(plan)
                            Runner(this@CloudActivity,lib,sight,plan).execute()
                            result="队列执行结束，请核对记录"
                        }else while(isActive) {
                            val frame=capture()
                            val flags=withContext(Dispatchers.Main){talk to pick}
                            val at=try{sight.assist(frame,flags.first,flags.second)}finally{frame.recycle()}
                            if(at!=null)withContext(Dispatchers.Main){
                                if(flags==(talk to pick) && !userTouch)tap(at)
                            }
                            delay(if(at==null)450 else 310)
                        }
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                result=e.message?.take(90)?:"识别异常，已停止"
                Toast.makeText(this@CloudActivity,result,Toast.LENGTH_LONG).show()
            }finally{if(engine===coroutineContext[Job])stop(result)}
        }
        engine=job;job.start()
    }
    suspend fun status(s:String)=withContext(Dispatchers.Main) {info.text=s;lib.log(s)}
    private suspend fun js(code:String):String=withContext(Dispatchers.Main.immediate){
        check(active && trusted(web.url)){"云游戏页面已离开"}
        withTimeoutOrNull(4000) {
            suspendCancellableCoroutine<String>{ c->web.evaluateJavascript(code){if(c.isActive)c.resume(it?:"null")} }
        } ?: error("云游戏响应超时")
    }
    private suspend fun viewport():Rect=withContext(Dispatchers.Main.immediate) {
        val value=js("window.nahida?.viewport()")
        check(value.startsWith("[")){"请等待游戏串流就绪并全屏后重试"}
        val a=JSONArray(value)
        val offset=IntArray(2);web.getLocationInWindow(offset)
        val x=offset[0]+web.width*a.getDouble(0)
        val y=offset[1]+web.height*a.getDouble(1)
        val w=web.width*a.getDouble(2);val h=web.height*a.getDouble(3)
        require(w>=320&&h>=180&&x>=-2&&y>=-2&&x+w<=root.width+3&&y+h<=root.height+3){"请将游戏完整显示在屏幕内"}
        Rect(x.roundToInt(),y.roundToInt(),(x+w).roundToInt(),(y+h).roundToInt()).also{area=it}
    }
    suspend fun capture():Bitmap=withContext(Dispatchers.Main.immediate) {
        val rect=viewport()
        val bitmap=Bitmap.createBitmap(if(task)1280 else (720.0*rect.width()/rect.height()).roundToInt(),720,Bitmap.Config.ARGB_8888)
        val ok=suspendCancellableCoroutine<Boolean>{c->
            PixelCopy.request(window,rect,bitmap,{code->if(c.isActive)c.resume(code==PixelCopy.SUCCESS)},Handler(Looper.getMainLooper()))
        }
        check(ok){"无法读取本应用内的串流画面"}
        bitmap
    }
    suspend fun look(dx:Int,dy:Int,x:Double=.5,y:Double=.5){
        check(task && js("window.nahida?.look($dx,$dy,$x,$y)")=="true"){"视角控制不可用"}
    }
    suspend fun send(kind:String,key:String,point:Point=Point(.5,.5)){
        check(task)
        check(js("window.nahida?.send('$kind','$key',${point.x},${point.y})")=="true"){"按键发送失败，检查串流"}
    }
    override fun dispatchTouchEvent(ev:MotionEvent):Boolean {
        userTouch=ev.actionMasked!=MotionEvent.ACTION_UP&&ev.actionMasked!=MotionEvent.ACTION_CANCEL
        return super.dispatchTouchEvent(ev)
    }
    private fun tap(p:Point) {
        if(!active||task||!trusted(web.url))return
        val target=overlay?:web
        val offset=IntArray(2);target.getLocationInWindow(offset)
        val x=(area.left+p.x*area.width()-offset[0]).toFloat()
        val y=(area.top+p.y*area.height()-offset[1]).toFloat()
        val time=SystemClock.uptimeMillis()
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
            val ev=MotionEvent.obtain(time,SystemClock.uptimeMillis(),action,x,y,0)
            ev.source=InputDevice.SOURCE_TOUCHSCREEN
            target.dispatchTouchEvent(ev);ev.recycle()
        }
    }
    override fun onResume(){super.onResume();active=true;web.onResume();immersive()}
    override fun onPause(){active=false;stop("进入后台，已暂停");web.onPause();CookieManager.getInstance().flush();super.onPause()}
    override fun onDestroy(){hideVideo();root.removeView(web);web.destroy();super.onDestroy()}
}
