package com.kidstv.core.player.embed

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface EmbedPlayerEntryPoint {
    fun embedPlayer(): EmbedPlayer
}

/**
 * Shows the app's [EmbedPlayer]. Several screens may show it (inline, fullscreen, the TV mirror);
 * the WebView moves to the newest one, like ExoPlayer's surface.
 */
@Composable
fun EmbedSurface(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val embed = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, EmbedPlayerEntryPoint::class.java).embedPlayer()
    }
    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { ctx ->
            FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                isFocusable = false
                val web = embed.view
                (web.parent as? ViewGroup)?.removeView(web)
                addView(web)
            }
        },
        onRelease = { container -> if (embed.view.parent === container) container.removeView(embed.view) }
    )
}

/**
 * A separate YouTube embed for the parents' search and "Watch" page, for videos our player cannot
 * stream. [preview] = muted, looping, no controls and no touches (the card around it handles
 * taps); otherwise YouTube's full player with its own controls, so parents can check the video.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeEmbedView(videoId: String, preview: Boolean, modifier: Modifier = Modifier) {
    val html = remember(videoId, preview) { parentEmbedHtml(videoId, preview) }
    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { ctx ->
            @SuppressLint("ClickableViewAccessibility")
            val web = object : WebView(ctx) {
                override fun dispatchTouchEvent(event: MotionEvent?): Boolean = if (preview) false else super.dispatchTouchEvent(event)
            }
            web.apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(android.graphics.Color.BLACK)
                isFocusable = !preview
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                        !EmbedPlayer.isAllowedNavigation(request)
                }
                loadDataWithBaseURL(EmbedPlayer.EMBED_ORIGIN, html, "text/html", "utf-8", null)
                tag = html
            }
        },
        update = { web ->
            if (web.tag != html) {
                web.tag = html
                web.loadDataWithBaseURL(EmbedPlayer.EMBED_ORIGIN, html, "text/html", "utf-8", null)
            }
        },
        onRelease = { web ->
            web.stopLoading()
            web.loadUrl("about:blank")
            web.destroy()
        }
    )
}

private fun parentEmbedHtml(videoId: String, preview: Boolean): String {
    require(EmbedPlayer.VIDEO_ID.matches(videoId)) { "Invalid video id" }
    val vars = if (preview) {
        "autoplay:1,mute:1,controls:0,disablekb:1,loop:1,playlist:'$videoId',playsinline:1,rel:0,iv_load_policy:3,fs:0,cc_load_policy:0"
    } else {
        "autoplay:1,controls:1,playsinline:1,rel:0,iv_load_policy:3,fs:0"
    }
    val origin = EmbedPlayer.EMBED_ORIGIN
    return """
        <!DOCTYPE html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style>
        </head><body><div id="p"></div>
        <script src="https://www.youtube.com/iframe_api"></script>
        <script>
        function onYouTubeIframeAPIReady(){
          new YT.Player('p',{videoId:'$videoId',
            playerVars:{$vars,enablejsapi:1,origin:'$origin',widget_referrer:'$origin'},
            events:{onReady:function(e){${if (preview) "e.target.mute();" else ""}e.target.playVideo();}}});
        }
        </script></body></html>
    """.trimIndent()
}
