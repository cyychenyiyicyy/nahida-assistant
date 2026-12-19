package cn.nahida.assistant

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.graphics.*
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.opencv.android.OpenCVLoader
import kotlin.coroutines.resume
import kotlin.math.*

// One persistent WebView for phone sign-in, desktop tasks and manual expansion.
// A site requesting fullscreen only replaces the surface inside this host.
private class StreamHost(ctx:android.content.Context):FrameLayout(ctx){
    var desktop=false
        set(value){field=value;requestLayout()}
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)
        val h=MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w,h)
        val box=displayBox(w,h,desktop)
        for(i in 0 until childCount){
            val v=getChildAt(i)
            v.measure(MeasureSpec.makeMeasureSpec(box.w,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(box.h,MeasureSpec.EXACTLY))
        }
    }
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        val box=displayBox(r-l,b-t,desktop)
        for(i in 0 until childCount) {
            val v=getChildAt(i)
            v.pivotX=0f;v.pivotY=0f
            v.scaleX=box.scale;v.scaleY=box.scale
            v.layout(box.left,box.top,box.left+box.w,box.top+box.h)
        }
    }
}

class CloudActivity:ComponentActivity() {
    private lateinit var web:WebView
    private lateinit var host:StreamHost
    private lateinit var lib:Library
    private lateinit var requested:Mode
    private lateinit var provider:Provider
    private var mode by mutableStateOf(Mode.LOGIN)
    private var solo by mutableStateOf<Mission?>(null)
    private var expanded by mutableStateOf(false)
    private var message by mutableStateOf("")
    private var events by mutableStateOf(emptyList<String>())
    private var overlay:View?=null
    private var callback:WebChromeClient.CustomViewCallback?=null
    private var engine by mutableStateOf<Job?>(null)
    private var active=false
    private var talk by mutableStateOf(false)
    private var pick by mutableStateOf(false)
    private var userTouch=false
    private var area=Rect()
    private val task get()=mode==Mode.TASK
    private val bridge by lazy {lib.text("cloud.js")+"\n;true;"}
    private val desktopBridge by lazy {lib.text("ys-input.js")+"\n"+bridge}
    private fun trusted(url:String?):Boolean {
        val uri=Uri.parse(url.orEmpty())
        return uri.scheme=="https" && uri.host in provider.domains && uri.port in setOf(-1,443)
    }
    private fun expand(toFull:Boolean) {
        expanded=toFull
        requestedOrientation=if(toFull)ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        WindowCompat.getInsetsController(window,window.decorView).apply{
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if(toFull)hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }
    private fun layoutWeb() {
        if(!task || !trusted(web.url) || web.width<1)return
        val ratio=web.width/(resources.displayMetrics.density*1920.0)
        val content="width=1920,height=1080,initial-scale=$ratio,minimum-scale=$ratio,maximum-scale=$ratio"
        web.evaluateJavascript("""(function(){
          if(!document.head||typeof document.querySelector!=='function')return;
          let tag=document.querySelector('meta[name="viewport"]');
          if(!tag){tag=document.createElement('meta');tag.name='viewport';document.head.appendChild(tag);}
          if(tag.content!=='$content')tag.content='$content';
        })()""",null)
    }
    private fun open(next:Mode) {
        if(engine!=null)stop("已切换模式")
        if(expanded)expand(false)
        hideVideo()
        CookieManager.getInstance().flush()
        web.stopLoading()
        mode=next
        host.desktop=task
        web.settings.apply{
            useWideViewPort=true
            loadWithOverviewMode=task
            userAgentString=userAgent(next,WebSettings.getDefaultUserAgent(this@CloudActivity))
        }
        message=when(next) {
            Mode.LOGIN->"请在下方网页完成登录和验证"
            Mode.PLAY->"进入游戏后可打开辅助"
            Mode.TASK->if(provider==Provider.NETEASE)"请选择电脑版原神，进入游戏后开始" else "进入游戏后点开始，可在小窗运行"
        }
        web.loadUrl(provider.entry(next))
    }
    private fun confirmLogin(){
        if(!trusted(web.url)){
            message="请在验证完成后返回${provider.label}页面"
            return
        }
        CookieManager.getInstance().flush()
        lib.prefs.edit().putBoolean(lib.accountKey(provider),true).apply()
        if(requested==Mode.LOGIN)finish() else open(requested)
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lib=Library(this)
        provider=Provider.valueOf(intent.getStringExtra("provider")!!)
        requested=Mode.valueOf(intent.getStringExtra("mode")!!)
        solo=intent.getStringExtra("solo")?.let{Mission.valueOf(it)}
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        host=StreamHost(this).apply{setBackgroundColor(Color.BLACK)}
        web=WebView(this)
        host.addView(web)
        web.settings.apply {
            javaScriptEnabled=true
            domStorageEnabled=true
            allowFileAccess=false
            allowContentAccess=false
            mediaPlaybackRequiresUserGesture=false
            mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        CookieManager.getInstance().apply { setAcceptCookie(true);setAcceptThirdPartyCookies(web,true) }
        web.addOnLayoutChangeListener{_,l,_,r,_,ol,_,or,_->if(r-l!=or-ol)layoutWeb()}
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean =
                request.url.scheme!="https"
            override fun onPageStarted(view:WebView,url:String?,favicon:Bitmap?){
                if(engine!=null)stop("网页切换，已停止")
            }
            override fun onPageCommitVisible(view:WebView,url:String?)=layoutWeb()
            override fun onPageFinished(view:WebView,url:String?) {
                CookieManager.getInstance().flush()
                layoutWeb()
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError) {
                if(request.isForMainFrame)message="网页加载失败，请检查网络后刷新"
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onShowCustomView(view:View,cb:CustomViewCallback) {
                if(overlay!=null){cb.onCustomViewHidden();return}
                overlay=view;callback=cb
                host.addView(view)
            }
            override fun onHideCustomView(){hideVideo()}
        }
        open(initialMode(requested,lib.loginConfirmed(provider)))
        setContent {
            GardenTheme {
                SessionPanel(host,provider,mode,requested,expanded,solo,lib,message,events,engine!=null,talk,pick,
                    expand={expand(!expanded)},exit={stop("退出");finish()},
                    reload={stop("刷新中");web.reload()},confirm={confirmLogin()},login={open(Mode.LOGIN)},
                    run={if(engine!=null)stop("已手动停止") else start()},
                    toggleTalk={talk=!talk;syncPlay()},togglePick={pick=!pick;syncPlay()},
                    choose={solo=it;message="已选择${it.label}，点击开始运行"})
            }
        }
    }
    private fun hideVideo(){
        val old=overlay?:return
        overlay=null
        host.removeView(old)
        val cb=callback;callback=null;cb?.onCustomViewHidden()
    }
    private fun syncPlay(){
        if(!talk&&!pick){if(engine!=null)stop("辅助已关闭")}
        else if(engine==null)start()
    }
    private fun stop(reason:String){
        val running=engine
        engine=null
        running?.cancel()
        if(::web.isInitialized && trusted(web.url))web.evaluateJavascript("window.nahida?.stop()",null)
        talk=false;pick=false;message=reason
        if(running!=null){lib.log(reason);events=(listOf(reason)+events).take(30)}
    }
    private fun start(){
        if(!active || !trusted(web.url) || mode==Mode.LOGIN){
            message="请在服务商网页完成登录后再启用"
            talk=false;pick=false
            return
        }
        val job=lifecycleScope.launch(start=CoroutineStart.LAZY) {
            var result="已停止"
            try {
                val plan=lib.session(solo)
                if(task)withContext(Dispatchers.IO){lib.checkPlan(plan)}
                check(OpenCVLoader.initLocal()){"无法加载识别组件"}
                layoutWeb()
                check(js(if(task&&provider==Provider.OFFICIAL)desktopBridge else bridge)=="true"){"网页桥接加载失败"}
                message="等待游戏串流 · 可继续登录或排队"
                val region=withTimeoutOrNull(600000L){awaitPlayer()}?:error("未检测到串流，请进入游戏后重试")
                if(task)require(abs(region.width().toDouble()/region.height()-16.0/9)<.12){"请在云游戏画质设置中选择 16:9 分辨率"}
                status(if(task)"运行 · "+plan.queue.joinToString(" → "){it.label} else "游玩辅助已开启")
                withContext(Dispatchers.Default){
                    Sight(lib).use { sight ->
                        if(task) {
                            Runner(this@CloudActivity,lib,sight,plan).execute()
                            result="已结束 · 请核对游戏内结果"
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
            catch(e:Exception){result=e.message?.take(110)?:"识别异常，已停止"}
            finally{if(engine===coroutineContext[Job])stop(result)}
        }
        engine=job;job.start()
    }
    suspend fun status(s:String)=withContext(Dispatchers.Main) {
        message=s;events=(listOf(s)+events).take(30);lib.log(s)
    }
    private suspend fun js(code:String):String=withContext(Dispatchers.Main.immediate){
        check(active && trusted(web.url)){"云游戏页面已离开"}
        withTimeoutOrNull(4000) {
            suspendCancellableCoroutine<String>{ c->web.evaluateJavascript(code){if(c.isActive)c.resume(it?:"null")} }
        } ?: error("云游戏响应超时")
    }
    private suspend fun awaitPlayer():Rect {
        var clipped=0
        while(true){
            val value=js("window.nahida?.viewport()")
            if(value.startsWith("[") && host.width>0 && host.height>0){
                val a=JSONArray(value)
                val surface=overlay?:web
                val pos=IntArray(2);surface.getLocationInWindow(pos)
                val crop=streamCrop(pos[0],pos[1],(surface.width*surface.scaleX).roundToInt(),
                    (surface.height*surface.scaleY).roundToInt(),List(4){a.getDouble(it)})
                if(crop!=null){
                    val rect=Rect(crop.left,crop.top,crop.right,crop.bottom)
                    area=rect
                    return rect
                }
                if(clipped++==0){layoutWeb();js("window.nahida?.fitPlayer()")}
                if(clipped>=5)message="播放器被网页遮挡，请回到游戏页或点刷新"
            }
            delay(650)
        }
    }
    suspend fun capture():Bitmap=withContext(Dispatchers.Main.immediate) {
        val rect=withTimeoutOrNull(5000L){awaitPlayer()}?:error("串流中断，请检查云游戏连接")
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
        if(!active||mode!=Mode.PLAY||!trusted(web.url))return
        val target=overlay?:web
        val offset=IntArray(2);target.getLocationInWindow(offset)
        val x=(area.left+p.x*area.width()-offset[0]).toFloat()/target.scaleX
        val y=(area.top+p.y*area.height()-offset[1]).toFloat()/target.scaleY
        val time=SystemClock.uptimeMillis()
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
            val ev=MotionEvent.obtain(time,SystemClock.uptimeMillis(),action,x,y,0)
            ev.source=InputDevice.SOURCE_TOUCHSCREEN
            target.dispatchTouchEvent(ev);ev.recycle()
        }
    }
    override fun onResume(){super.onResume();active=true;web.onResume()}
    override fun onPause(){active=false;if(engine!=null)stop("进入后台，已停止");web.onPause();CookieManager.getInstance().flush();super.onPause()}
    override fun onDestroy(){hideVideo();host.removeView(web);web.destroy();super.onDestroy()}
}
