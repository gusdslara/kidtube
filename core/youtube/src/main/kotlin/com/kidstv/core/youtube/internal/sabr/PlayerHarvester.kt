package com.kidstv.core.youtube.internal.sabr

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** What YouTube's own player used for one video's SABR stream. */
internal data class HarvestedSession(
    /** Streaming URL with the n challenge already solved by the player. */
    val url: String,
    val ustreamerConfig: ByteArray,
    /** StreamerContext.ClientInfo exactly as the player sent it. */
    val clientInfo: ByteArray,
    /** The content-bound PO token (not the short cold-start one). */
    val poToken: ByteArray,
    /** The player response JSON (formats, expiry). */
    val playerResponse: String,
    /** The WebView's User-Agent, which the streaming URL was issued to. */
    val userAgent: String
) {
    override fun equals(other: Any?) = this === other

    override fun hashCode() = url.hashCode()
}

internal fun interface SessionHarvester {
    suspend fun harvest(videoId: String): HarvestedSession
}

/**
 * Opens YouTube's mobile watch page for a video in a hidden, muted WebView and copies what its
 * player sends to googlevideo: the SABR URL, the PO token BotGuard minted for it, the client info
 * and the player response. Then the page is closed and KidTube's own SABR client ([SabrMedia])
 * streams the video. Tokens KidTube mints itself are rejected by googlevideo's attestation; the
 * ones YouTube's player mints in a real WebView are accepted.
 */
@Singleton
internal class PlayerHarvester @Inject constructor(@param:ApplicationContext private val context: Context) : SessionHarvester {
    private val mutex = Mutex()

    override suspend fun harvest(videoId: String): HarvestedSession = mutex.withLock {
        withContext(Dispatchers.Main) {
            val host = Host()
            val view = createView(host)
            try {
                view.loadUrl("https://m.youtube.com/watch?v=$videoId")
                withTimeout(TIMEOUT_MS) { host.done.await() }.copy(userAgent = view.settings.userAgentString)
            } catch (e: Exception) {
                throw IOException("YouTube player did not start streaming $videoId: ${e.message}", e)
            } finally {
                withContext(NonCancellable) {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.destroy()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createView(host: Host): WebView {
        val script = context.assets.open(SCRIPT).bufferedReader().use { it.readText() }
        val documentStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        return WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString = phoneUserAgent(WebSettings.getDefaultUserAgent(context))
            addJavascriptInterface(host, "KidTubeHarvest")
            if (documentStart) WebViewCompat.addDocumentStartJavaScript(this, script, setOf("https://m.youtube.com"))
            webViewClient = object : WebViewClient() {
                // Older WebViews (some TV boxes) have no document-start scripts: inject as the page
                // starts instead, before YouTube's player code loads. harvest.js installs once.
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    if (!documentStart && url?.startsWith("https://m.youtube.com/") == true) view.evaluateJavascript(script, null)
                }

                override fun onPageCommitVisible(view: WebView, url: String?) {
                    if (!documentStart && url?.startsWith("https://m.youtube.com/") == true) view.evaluateJavascript(script, null)
                }
            }
            layout(0, 0, 1280, 720) // a size, so the player picks real formats; never attached to a window
        }
    }

    /** Receives reports from harvest.js (on the JS bridge thread). */
    private class Host {
        val done = CompletableDeferred<HarvestedSession>()
        private var playerResponse: String? = null
        private var url: String? = null
        private var body: ByteArray? = null

        @JavascriptInterface
        fun report(kind: String, value: String) = synchronized(this) {
            when (kind) {
                "player_response" -> playerResponse = value

                "sabr_url" -> url = value

                "sabr_body" -> {
                    val bytes = runCatching { Base64.decode(value, Base64.DEFAULT) }.getOrNull() ?: return@synchronized
                    // The first request carries a short cold-start token; wait for a real one.
                    if ((tokenOf(bytes)?.size ?: 0) >= MIN_TOKEN_BYTES) body = bytes
                }
            }
            val b = body
            val u = url
            val pr = playerResponse
            if (b != null && u != null && pr != null && !done.isCompleted) {
                val streamer = field(b, 19) ?: return@synchronized
                done.complete(
                    HarvestedSession(
                        url = u,
                        ustreamerConfig = field(b, 5) ?: return@synchronized,
                        clientInfo = field(streamer, 1) ?: return@synchronized,
                        poToken = field(streamer, 2) ?: return@synchronized,
                        playerResponse = pr,
                        userAgent = ""
                    )
                )
            }
        }
    }

    companion object {
        private const val SCRIPT = "kidtube/harvest.js"
        private const val TIMEOUT_MS = 30_000L
        private const val MIN_TOKEN_BYTES = 32

        /** First length-delimited [number] field of a protobuf message. */
        internal fun field(message: ByteArray, number: Int): ByteArray? {
            val r = ProtoReader(message)
            while (true) {
                val f = runCatching { r.next() }.getOrNull() ?: return null
                if (f.number == number && f.wireType == 2) return f.bytes
            }
        }

        /**
         * The WebView's own User-Agent as a phone's: TVs and tablets leave out "Mobile", and then
         * m.youtube.com may serve something else than its mobile player. Engine and version stay real.
         */
        internal fun phoneUserAgent(default: String): String = when {
            default.contains(" Mobile") -> default
            default.contains(" Safari/") -> default.replaceFirst(" Safari/", " Mobile Safari/")
            else -> "$default Mobile"
        }

        internal fun tokenOf(body: ByteArray): ByteArray? = field(body, 19)?.let { field(it, 2) }
    }
}
