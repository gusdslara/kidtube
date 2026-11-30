package com.kidstv.core.player.embed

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
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * YouTube's own IFrame player, used only for videos whose streams googlevideo cuts short
 * ([com.kidstv.core.youtube.StreamsRestrictedException], "made for kids" videos without a PO
 * token). YouTube may show ads here. The child never touches it: the WebView takes no touches or
 * focus, YouTube's own controls are hidden, and the KidTube overlay drives it through [play],
 * [pause] and [load]. One WebView for the whole app, moved between screens like the ExoPlayer.
 */
@Singleton
class EmbedPlayer @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** Player events, on the main thread, for the video loaded last. */
    interface Listener {
        /** YouTube IFrame states: -1 unstarted, 0 ended, 1 playing, 2 paused, 3 buffering, 5 cued. */
        fun onState(state: Int)
        fun onProgress(positionMs: Long, durationMs: Long)
        fun onError(code: Int)
    }

    var listener: Listener? = null

    private var pageLoaded = false
    private var currentId: String? = null

    /** Created on first use, on the main thread. */
    @get:SuppressLint("SetJavaScriptEnabled")
    val view: WebView by lazy { createView() }

    fun load(youtubeId: String, startMs: Long) {
        require(VIDEO_ID.matches(youtubeId)) { "Invalid video id" }
        currentId = youtubeId
        val start = (startMs / 1000L).coerceAtLeast(0L)
        if (pageLoaded) {
            // The page and the IFrame API stay loaded: switching video is one call.
            view.evaluateJavascript("kidLoad('$youtubeId',$start);", null)
        } else {
            pageLoaded = true
            view.loadDataWithBaseURL(EMBED_ORIGIN, embedHtml(youtubeId, start), "text/html", "utf-8", null)
        }
    }

    fun play() = command("playVideo()")

    fun pause() = command("pauseVideo()")

    fun seekTo(positionMs: Long) = command("seekTo(${positionMs / 1000.0},true)")

    /** Stops the video but keeps the page, so the next embedded video starts quickly. */
    fun stop() {
        if (currentId == null) return
        currentId = null
        command("stopVideo()")
    }

    private fun command(call: String) {
        if (pageLoaded) view.evaluateJavascript("if(window.player&&ready){try{player.$call;}catch(x){}}", null)
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun createView(): WebView = object : WebView(context) {
        // The child only uses KidTube's controls on top; YouTube's never get a touch.
        override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false
    }.apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        isFocusable = false
        isFocusableInTouchMode = false
        setBackgroundColor(android.graphics.Color.BLACK)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = WebChromeClient()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(this, HIDE_YOUTUBE_CHROME_JS, EMBED_FRAME_ORIGINS)
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                !isAllowedNavigation(request)
        }
        addJavascriptInterface(Bridge(), BRIDGE_NAME)
    }

    private inner class Bridge {
        private val main = Handler(Looper.getMainLooper())

        /** Events from an older video (the page outlives each one) are dropped. */
        private fun current(id: String?) = id.isNullOrEmpty() || id == currentId

        @JavascriptInterface
        fun onState(state: Int, id: String?) {
            main.post { if (current(id) && currentId != null) listener?.onState(state) }
        }

        @JavascriptInterface
        fun onTime(id: String?, positionSec: Double, durationSec: Double) {
            main.post {
                if (current(id) && currentId != null) listener?.onProgress((positionSec * 1000).toLong(), (durationSec * 1000).toLong())
            }
        }

        @JavascriptInterface
        fun onError(code: Int) {
            main.post { if (currentId != null) listener?.onError(code) }
        }
    }

    companion object {
        /**
         * Origin of the page that hosts the player. YouTube refuses embeds (errors 152/153) without
         * a valid referrer; for apps the guidance is https://<package name>.
         */
        const val EMBED_ORIGIN = "https://com.kidstv.app"
        private const val BRIDGE_NAME = "KidTubeBridge"
        internal val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
        private val EMBED_FRAME_ORIGINS = setOf("https://www.youtube.com", "https://www.youtube-nocookie.com")

        /** IFrame error codes that mean the video itself cannot play embedded (not a network blip). */
        val UNAVAILABLE_CODES = setOf(2, 100, 101, 150, 152, 153)

        /** Nothing leaves the embed: no youtube.com watch pages, apps or other sites. */
        internal fun isAllowedNavigation(request: WebResourceRequest?): Boolean {
            val uri = request?.url ?: return false
            if (uri.scheme != "https") return false
            val host = uri.host.orEmpty()
            val allowed = listOf("youtube.com", "youtube-nocookie.com", "googlevideo.com", "ytimg.com", "google.com")
                .any { host == it || host.endsWith(".$it") }
            return allowed && !(request.isForMainFrame && uri.path?.startsWith("/watch") == true)
        }

        /**
         * Hides YouTube's own interface inside the embed (title, channel, buttons, logo, pause and
         * end-screen suggestions, captions). `#player-controls` is the mobile embed's interface;
         * the `ytp-*` classes are the desktop one.
         */
        private val HIDE_YOUTUBE_CHROME_JS = """
            (function() {
              var css = '#player-controls,#bottom-sheet-wrapper,.ytp-chrome-top,.ytp-gradient-top,' +
                '.ytp-chrome-bottom,.ytp-gradient-bottom,.ytp-watermark,.ytp-pause-overlay,' +
                '.ytp-large-play-button,.ytp-bezel,.ytp-endscreen-content,.html5-endscreen,' +
                '.ytp-ce-element,.ytp-caption-window-container,.ytp-paid-content-overlay,' +
                '.iv-branding{display:none!important}';
              function add() {
                var root = document.head || document.documentElement;
                if (!root) return false;
                var s = document.createElement('style');
                s.textContent = css;
                root.appendChild(s);
                return true;
              }
              if (!add()) document.addEventListener('DOMContentLoaded', add);
            })();
        """.trimIndent()

        internal fun embedHtml(videoId: String, startSec: Long): String = """
            <!DOCTYPE html><html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
            <meta name="referrer" content="strict-origin-when-cross-origin">
            <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}#player{width:100%;height:100%}</style>
            </head><body><div id="player"></div>
            <script src="https://www.youtube.com/iframe_api"></script>
            <script>
            var player, ready = false, wanted = {id: '$videoId', start: $startSec};
            function currentId() { try { return (player.getVideoData() || {}).video_id || ''; } catch (x) { return ''; } }
            function noCaptions(p) { try { p.unloadModule('captions'); p.unloadModule('cc'); } catch (x) {} }
            function kidLoad(id, start) {
              wanted = {id: id, start: start};
              if (ready) player.loadVideoById({videoId: id, startSeconds: start});
            }
            function onYouTubeIframeAPIReady() {
              player = new YT.Player('player', {
                videoId: '$videoId',
                playerVars: {autoplay: 1, playsinline: 1, enablejsapi: 1, origin: '$EMBED_ORIGIN',
                  widget_referrer: '$EMBED_ORIGIN', start: $startSec, rel: 0, controls: 0, disablekb: 1,
                  fs: 0, iv_load_policy: 3, cc_load_policy: 0},
                events: {
                  onReady: function(e) {
                    noCaptions(e.target);
                    ready = true;
                    if (wanted.id !== '$videoId') { e.target.loadVideoById({videoId: wanted.id, startSeconds: wanted.start}); return; }
                    e.target.playVideo();
                  },
                  onStateChange: function(e) {
                    if (e.data === 1) noCaptions(e.target);
                    $BRIDGE_NAME.onState(e.data, currentId());
                  },
                  onError: function(e) { $BRIDGE_NAME.onError(e.data || -1); }
                }
              });
            }
            setInterval(function() {
              if (player && player.getCurrentTime && player.getDuration) {
                $BRIDGE_NAME.onTime(currentId(), player.getCurrentTime() || 0, player.getDuration() || 0);
              }
            }, 500);
            </script></body></html>
        """.trimIndent()
    }
}
