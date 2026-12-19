package cn.nahida.assistant

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Runs only in the isolated emulator. The test APK contains no game account or credentials. */
class EmbeddedCheck:Instrumentation(){
    override fun onCreate(arguments:Bundle?){super.onCreate(arguments);start()}
    private fun browser(view:View):WebView? {
        if(view is WebView)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)browser(view.getChildAt(i))?.let{return it}
        return null
    }
    override fun onStart(){
        val result=Bundle()
        try{
            val ctx=targetContext
            val lib=Library(ctx)
            val key=lib.accountKey(Provider.OFFICIAL)
            val previous=lib.prefs.getBoolean(key,false)
            lib.prefs.edit().putBoolean(key,true).commit()
            val intent=Intent(ctx,CloudActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("provider","OFFICIAL").putExtra("mode","TASK").putExtra("solo","DAILY")
            val activity=startActivitySync(intent) as CloudActivity
            waitForIdleSync()
            try{
                runBlocking {
                    withTimeout(35000L) {
                        withContext(Dispatchers.Main){
                            while(browser(activity.window.decorView)==null)delay(100)
                            val web=browser(activity.window.decorView)!!
                            check("Windows NT" in web.settings.userAgentString)
                            web.stopLoading()
                            web.settings.blockNetworkLoads=true
                            val html="""<!doctype html><html><head><style>
                                html,body {margin:0;width:100%;height:100%;background:black}
                                canvas {position:absolute;left:25%;top:25%;width:50%;height:50%}
                                </style></head><body><canvas width="1280" height="720"></canvas>
                                <script>
                                const c=document.querySelector('canvas').getContext('2d');
                                c.fillStyle='#ff0000';c.fillRect(0,0,640,720);
                                c.fillStyle='#00ff00';c.fillRect(640,0,640,720);
                                window.testPatternReady=true;
                                </script></body></html>"""
                            val delegate=web.webViewClient
                            web.webViewClient=object:WebViewClient(){
                                override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse {
                                    val content=if(request.isForMainFrame)html else ""
                                    return WebResourceResponse("text/html","utf-8",content.byteInputStream())
                                }
                                override fun onPageFinished(view:WebView,url:String?)=delegate.onPageFinished(view,url)
                            }
                            web.loadUrl("https://ys.mihoyo.com/cloud/__local_test__")
                            suspend fun eval(code:String)=suspendCoroutine<String>{cont->web.evaluateJavascript(code){cont.resume(it?:"")}}
                            while(eval("window.testPatternReady")!="true")delay(150)
                            delay(900)
                            eval(lib.text("cloud.js"))
                            val viewport=eval("JSON.stringify(window.nahida.viewport())")
                            result.putString("viewport",viewport)
                            result.putString("page",android.net.Uri.parse(web.url).scheme+" "+activity.lifecycle.currentState.name)
                            val bitmap=activity.capture()
                            check(bitmap.width==1280&&bitmap.height==720)
                            for(y in listOf(64,360,655))for(x in listOf(100,540,740,1180)){
                                val px=bitmap.getPixel(x,y)
                                check(if(x<640)Color.red(px)>210&&Color.green(px)<40 else Color.green(px)>210&&Color.red(px)<40){
                                    "Bad capture at $x,$y pixel=$px viewport=$viewport"
                                }
                            }
                            bitmap.recycle()
                            result.putString("embedded_capture","passed")
                        }
                    }
                }
            }finally{
                lib.prefs.edit().putBoolean(key,previous).commit()
                runOnMainSync{activity.finish()}
            }
            finish(Activity.RESULT_OK,result)
        }catch(e:Throwable){
            result.putString("error",e.stackTraceToString().take(1400))
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
