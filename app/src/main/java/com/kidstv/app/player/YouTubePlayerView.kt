package com.kidstv.app.player

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import coil3.compose.AsyncImage
import com.kidstv.app.data.db.VideoEntity
import kotlinx.coroutines.delay

/**
 * Ponte JS -> Kotlin. Os métodos @JavascriptInterface rodam numa thread do WebView,
 * então tudo é repassado para a thread principal. O [listener] é trocado a cada vídeo
 * (a ponte é registrada uma vez só no WebView).
 */
class YouTubeJsBridge {
    interface Listener {
        fun onProgress(posMs: Long, durationMs: Long)
        fun onStateChanged(isPlaying: Boolean)
        fun onError(errorCode: Int)
        fun onEnded()
    }

    @Volatile
    var listener: Listener? = null

    /**
     * Vídeo que a tela espera. O player fica vivo entre um vídeo e outro, então um evento
     * atrasado do vídeo anterior (progresso, pausa, fim) não pode cair no vídeo novo.
     */
    @Volatile
    var videoId: String? = null
    private val main = Handler(Looper.getMainLooper())

    private fun isCurrent(eventVideoId: String?) =
        eventVideoId.isNullOrEmpty() || eventVideoId == videoId

    @JavascriptInterface
    fun onPlayerState(stateCode: Int, eventVideoId: String?) {
        main.post {
            if (!isCurrent(eventVideoId)) return@post
            val l = listener ?: return@post
            when (stateCode) {
                1 -> l.onStateChanged(true)
                2, -1 -> l.onStateChanged(false)
                0 -> {
                    l.onStateChanged(false)
                    l.onEnded()
                }
            }
        }
    }

    @JavascriptInterface
    fun onTimeUpdate(eventVideoId: String?, currentSec: Double, durationSec: Double) {
        main.post {
            if (!isCurrent(eventVideoId)) return@post
            listener?.onProgress((currentSec * 1000.0).toLong(), (durationSec * 1000.0).toLong())
        }
    }

    @JavascriptInterface
    fun onPlayerError(code: Int) {
        main.post { listener?.onError(code) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerView(
    youtubeId: String,
    initialPositionMs: Long = 0L,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onNextVideo: () -> Unit,
    onProgress: (posMs: Long, durationMs: Long) -> Unit,
    onEnded: () -> Unit,
    currentVideoId: Long?,
    title: String?,
    queue: List<VideoEntity>,
    onSelectVideo: (VideoEntity) -> Unit,
    togglePlayRequests: Flow<Unit>?,
    onPlayingChanged: (Boolean) -> Unit,
    compact: Boolean,
    autoSkipOnError: Boolean = false,
    modifier: Modifier = Modifier
) {
    var playing by remember(youtubeId, initialPositionMs) { mutableStateOf(true) }
    var currentMs by remember(youtubeId, initialPositionMs) { mutableLongStateOf(initialPositionMs) }
    var totalMs by remember(youtubeId, initialPositionMs) { mutableLongStateOf(0L) }
    var lastReportMs by remember(youtubeId, initialPositionMs) { mutableLongStateOf(0L) }
    var playerErrorCode by remember(youtubeId, initialPositionMs) { mutableStateOf<Int?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    // A página do player é carregada uma vez só; trocar de vídeo é um loadVideoById nela.
    val page = remember { EmbedPageState() }
    // O YouTube mostra título/botões por ~2,5 s ao começar e ao voltar da pausa (mesmo com
    // controls:0). Com [chromeHidden] essa interface é escondida por CSS dentro do embed e o
    // vídeo aparece junto com o áudio. Sem suporte no WebView, cobrimos o vídeo enquanto ela
    // está na tela: na abertura com a capa, depois com fundo escuro.
    val chromeHidden = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }
    var started by remember(youtubeId, initialPositionMs, reloadNonce) { mutableStateOf(false) }
    var covered by remember(youtubeId, initialPositionMs, reloadNonce) { mutableStateOf(true) }
    var reportedPlaying by remember(youtubeId, initialPositionMs, reloadNonce) { mutableStateOf(false) }
    LaunchedEffect(reportedPlaying) {
        if (reportedPlaying && chromeHidden) {
            covered = false
            started = true
        } else if (reportedPlaying) {
            covered = true
            // Na retomada a barra do YouTube demora mais para sumir do que na abertura
            delay(if (started) 4200 else 2800)
            covered = false
            started = true
        }
    }
    // Se o vídeo não começar sozinho (autoplay barrado), mostra o botão de tocar
    LaunchedEffect(youtubeId, initialPositionMs, reloadNonce) {
        delay(6000)
        if (!started && !reportedPlaying) playing = false
    }
    val startSeconds = remember(youtubeId, initialPositionMs) {
        (initialPositionMs / 1000L).toInt().coerceAtLeast(0)
    }

    // Sempre chama a versão mais recente dos callbacks (antes ficavam presos ao 1º vídeo,
    // e o progresso do 2º vídeo era gravado no id do 1º).
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnEnded by rememberUpdatedState(onEnded)
    val bridge = remember { YouTubeJsBridge() }
    DisposableEffect(bridge, youtubeId, initialPositionMs) {
        var endedFired = false
        var hasPlayed = false
        bridge.videoId = youtubeId
        bridge.listener = object : YouTubeJsBridge.Listener {
            override fun onProgress(posMs: Long, durationMs: Long) {
                currentMs = posMs
                totalMs = durationMs
                // A barra atualiza a cada 0,5 s; o histórico continua a cada ~1,5 s
                if (kotlin.math.abs(posMs - lastReportMs) >= 1500L) {
                    lastReportMs = posMs
                    latestOnProgress(posMs, durationMs)
                }
            }
            override fun onStateChanged(isPlaying: Boolean) {
                // Antes de começar a tocar, "parado" é só o carregamento (ou resto do vídeo
                // anterior): não é pausa, então não abre os controles de pausa.
                if (isPlaying) hasPlayed = true else if (!hasPlayed) return
                playing = isPlaying
                reportedPlaying = isPlaying
            }
            override fun onError(errorCode: Int) { playerErrorCode = errorCode }
            override fun onEnded() {
                if (!endedFired) {
                    endedFired = true
                    latestOnEnded()
                }
            }
        }
        onDispose { bridge.listener = null }
    }

    val togglePlay: () -> Unit = {
        val cmd = if (playing) "pauseVideo()" else "playVideo()"
        webViewRef?.evaluateJavascript("if(player){player.$cmd;}", null)
    }
    val latestToggle by rememberUpdatedState(togglePlay)
    LaunchedEffect(togglePlayRequests) {
        togglePlayRequests?.collect { latestToggle() }
    }
    val latestOnNext by rememberUpdatedState(onNextVideo)
    LaunchedEffect(playerErrorCode, autoSkipOnError) {
        if (autoSkipOnError && playerErrorCode != null) {
            delay(4000)
            latestOnNext()
        }
    }
    val latestOnPlayingChanged by rememberUpdatedState(onPlayingChanged)
    LaunchedEffect(playing) { latestOnPlayingChanged(playing) }

    LaunchedEffect(youtubeId, startSeconds, reloadNonce, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        playerErrorCode = null
        if (page.ready && page.nonce == reloadNonce) {
            // Página e player já prontos: só troca o vídeo (bem mais rápido que recarregar tudo)
            wv.evaluateJavascript("kidLoad('$youtubeId',$startSeconds);", null)
        } else {
            page.ready = false
            page.nonce = reloadNonce
            wv.loadDataWithBaseURL(
                EMBED_ORIGIN,
                buildYouTubeIframeHtml(youtubeId, startSeconds),
                "text/html",
                "utf-8",
                null
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                // Nunca recebe toque/foco: a criança só usa os controles do KidTube por cima
                object : WebView(ctx) {
                    override fun dispatchTouchEvent(event: android.view.MotionEvent?): Boolean = false
                }.apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    isFocusable = false
                    isFocusableInTouchMode = false
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }
                    webChromeClient = WebChromeClient()
                    if (chromeHidden) {
                        WebViewCompat.addDocumentStartJavaScript(this, HIDE_YOUTUBE_CHROME_JS, EMBED_FRAME_ORIGINS)
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url?.startsWith(EMBED_ORIGIN) == true) page.ready = true
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url
                            val host = request?.url?.host.orEmpty()
                            if (uri?.scheme == "intent") {
                                return true
                            }
                            val allowed = host == "youtube.com" || host.endsWith(".youtube.com") ||
                                host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") ||
                                host == "googlevideo.com" || host.endsWith(".googlevideo.com")
                            if (!allowed) return true
                            // Keep the top-level player embedded while allowing the iframe itself to play.
                            return request?.isForMainFrame == true && uri?.path?.startsWith("/watch") == true
                        }
                    }
                    addJavascriptInterface(bridge, "KidsTvBridge")
                    webViewRef = this
                }
            }
        )

        if (playerErrorCode == null && (covered || !started)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (started) 0.9f else 1f))) {
                if (!started) {
                    AsyncImage(
                        model = "https://i.ytimg.com/vi/$youtubeId/hqdefault.jpg",
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 4.dp,
                        modifier = Modifier.align(Alignment.Center).size(48.dp)
                    )
                }
            }
        }

        if (playerErrorCode != null && compact) {
            Box(Modifier.fillMaxSize().background(Color(0xE60B0F17)), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = "Vídeo indisponível",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(24.dp)
                )
            }
        } else if (playerErrorCode != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xE60B0F17))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (playerErrorCode == 101 || playerErrorCode == 150 || playerErrorCode == 153) {
                            "Este vídeo bloqueou reprodução fora do YouTube (código $playerErrorCode)."
                        } else {
                            "Não foi possível carregar o vídeo do YouTube (código $playerErrorCode)."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    if (autoSkipOnError) {
                        Text("Indo para o próximo vídeo...", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { reloadNonce++ }) {
                            Text("Tentar de novo", color = Color.White)
                        }
                        Button(onClick = onNextVideo) {
                            Text("Próximo")
                        }
                    }
                }
            }
        } else {
            KidPlayerOverlay(
                playing = playing,
                positionMs = currentMs,
                durationMs = totalMs,
                onTogglePlay = togglePlay,
                currentVideoId = currentVideoId,
                title = title,
                queue = queue,
                onSelectVideo = onSelectVideo,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                enabled = !compact
            )
        }
    }
}

/**
 * Origem da página que hospeda o player. O YouTube recusa (erro 152/153) embeds sem um
 * Referer/origem válido; para apps, a orientação é usar https://<id do pacote>.
 */
private const val EMBED_ORIGIN = "https://com.kidstv.app"

/** O que já foi carregado no WebView: a página do player e de qual "tentar de novo" ela é. */
private class EmbedPageState {
    var ready = false
    var nonce = -1
}

/** Origens do iframe do player, onde o CSS abaixo é injetado. */
private val EMBED_FRAME_ORIGINS = setOf("https://www.youtube.com", "https://www.youtube-nocookie.com")

/**
 * Esconde a interface do próprio YouTube dentro do embed (título, canal, botões, logo,
 * sugestões na pausa e no fim, legendas). A criança só usa os controles do KidTube, e sem
 * essa interface não é preciso cobrir o vídeo enquanto ela some.
 * `#player-controls` é a interface do embed no celular; as classes `ytp-*` são as do desktop.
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

private fun buildYouTubeIframeHtml(videoId: String, startSeconds: Int): String = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>
  html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
  #player { width: 100%; height: 100%; }
</style>
</head>
<body>
<div id="player"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
  var player;
  var ready = false;
  var wanted = { id: '$videoId', start: $startSeconds };
  function currentId() {
    try { return (player.getVideoData() || {}).video_id || ''; } catch (x) { return ''; }
  }
  // Troca de vídeo sem recarregar a página (chamado pelo app)
  function kidLoad(id, start) {
    wanted = { id: id, start: start };
    if (ready) player.loadVideoById({ videoId: id, startSeconds: start });
  }
  function onYouTubeIframeAPIReady() {
    player = new YT.Player('player', {
      videoId: '$videoId',
      playerVars: {
        autoplay: 1,
        playsinline: 1,
        enablejsapi: 1,
        origin: '$EMBED_ORIGIN',
        widget_referrer: '$EMBED_ORIGIN',
        start: $startSeconds,
        rel: 0,
        controls: 0,
        disablekb: 1,
        modestbranding: 1,
        fs: 0,
        iv_load_policy: 3,
        cc_load_policy: 0
      },
      events: {
        onReady: function(e) {
          try { e.target.unloadModule('captions'); e.target.unloadModule('cc'); } catch (x) {}
          ready = true;
          if (wanted.id !== '$videoId') {
            // Pediram outro vídeo enquanto o player ainda carregava
            e.target.loadVideoById({ videoId: wanted.id, startSeconds: wanted.start });
            return;
          }
          if (wanted.start > 0) e.target.seekTo(wanted.start, true);
          e.target.playVideo();
        },
        onStateChange: function(e) {
          if (e.data === 1) { try { e.target.unloadModule('captions'); e.target.unloadModule('cc'); } catch (x) {} }
          if (window.KidsTvBridge) window.KidsTvBridge.onPlayerState(e.data, currentId());
        },
        onError: function(e) {
          if (window.KidsTvBridge) window.KidsTvBridge.onPlayerError(e.data || -1);
        }
      }
    });
  }
  setInterval(function() {
    if (player && player.getCurrentTime && player.getDuration && window.KidsTvBridge) {
      window.KidsTvBridge.onTimeUpdate(currentId(), player.getCurrentTime() || 0, player.getDuration() || 0);
    }
  }, 500);
</script>
</body>
</html>
""".trimIndent()
