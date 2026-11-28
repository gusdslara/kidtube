package com.kidstv.app.player

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Player oficial incorporado do YouTube (IFrame), para os pais conferirem um vídeo.
 * É o mesmo caminho que o app da criança usa no streaming, então um erro aqui
 * (ex.: 101/150, incorporação bloqueada) também aconteceria para ela.
 *
 * [preview] = sem som, sem controles, em loop e sem receber toques (quem está por fora
 * trata toque/segurar). Senão, player completo com os controles do próprio YouTube.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeEmbedPlayer(
    videoId: String,
    preview: Boolean,
    modifier: Modifier = Modifier,
    onPlaying: () -> Unit = {},
    onError: (code: Int) -> Unit = {}
) {
    val latestOnPlaying by rememberUpdatedState(onPlaying)
    val latestOnError by rememberUpdatedState(onError)
    val bridge = remember {
        EmbedBridge(
            onPlaying = { latestOnPlaying() },
            onError = { latestOnError(it) }
        )
    }
    val html = remember(videoId, preview) { buildEmbedHtml(videoId, preview) }

    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { ctx ->
            EmbedWebView(ctx, passThroughTouches = preview).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                isFocusable = !preview
                isFocusableInTouchMode = !preview
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    // Nada de sair para o site/app do YouTube ou links externos a partir daqui.
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return true
                        if (uri.scheme != "https") return true
                        val host = uri.host.orEmpty()
                        val allowed = host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") ||
                            host.endsWith("googlevideo.com") || host.endsWith("ytimg.com") || host.endsWith("google.com")
                        return !allowed || (request.isForMainFrame && uri.path?.startsWith("/watch") == true)
                    }
                }
                addJavascriptInterface(bridge, "KidTubeEmbed")
                loadDataWithBaseURL(EMBED_PAGE_ORIGIN, html, "text/html", "utf-8", null)
                tag = html
            }
        },
        update = { wv ->
            if (wv.tag != html) {
                wv.tag = html
                wv.loadDataWithBaseURL(EMBED_PAGE_ORIGIN, html, "text/html", "utf-8", null)
            }
        },
        onRelease = { wv ->
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.destroy()
        }
    )

    DisposableEffect(bridge) { onDispose { bridge.active = false } }
}

/** WebView que, no modo prévia, não fica com os toques (o cartão por fora trata toque/segurar). */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class EmbedWebView(context: Context, private val passThroughTouches: Boolean) : WebView(context) {
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean =
        if (passThroughTouches) false else super.dispatchTouchEvent(event)
}

private class EmbedBridge(
    private val onPlaying: () -> Unit,
    private val onError: (Int) -> Unit
) {
    @Volatile
    var active = true
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onState(state: Int) {
        if (state == 1) main.post { if (active) onPlaying() }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        main.post { if (active) onError(code) }
    }
}

/** Mesma origem usada pelo player da criança (o YouTube recusa embed sem origem válida). */
private const val EMBED_PAGE_ORIGIN = "https://com.kidstv.app"

private fun buildEmbedHtml(videoId: String, preview: Boolean): String {
    val vars = if (preview) {
        "autoplay:1,mute:1,controls:0,disablekb:1,loop:1,playlist:'$videoId',playsinline:1,rel:0,iv_load_policy:3,fs:0,cc_load_policy:0"
    } else {
        "autoplay:1,controls:1,playsinline:1,rel:0,iv_load_policy:3,fs:0"
    }
    return """
<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style>
</head><body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var player;
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{videoId:'$videoId',
    playerVars:{$vars,enablejsapi:1,origin:'$EMBED_PAGE_ORIGIN',widget_referrer:'$EMBED_PAGE_ORIGIN'},
    events:{
      onReady:function(e){${if (preview) "e.target.mute();try{e.target.unloadModule('captions');e.target.unloadModule('cc');}catch(x){}" else ""}e.target.playVideo();},
      onStateChange:function(e){if(window.KidTubeEmbed)KidTubeEmbed.onState(e.data);},
      onError:function(e){if(window.KidTubeEmbed)KidTubeEmbed.onError(e.data||-1);}
    }});
}
</script></body></html>
""".trimIndent()
}
