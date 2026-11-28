package com.kidstv.app.data.youtube

import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Teste contra o YouTube real (usa a rede). Desligado por padrão; para rodar:
 *   KIDTUBE_LIVE_TESTS=true ./gradlew testDebugUnitTest --tests '*YouTubeServiceLiveTest*'
 */
class YouTubeServiceLiveTest {

    private val enabled = System.getenv("KIDTUBE_LIVE_TESTS") == "true"

    @Test
    fun searchReturnsVideosAndPlanIsDownloadable() = runBlocking {
        assumeTrue("testes ao vivo desligados", enabled)
        val page = YouTubeService.search("galinha pintadinha")
        println("resultados: ${page.results.size}, próxima página: ${page.nextPage != null}")
        page.results.take(3).forEach { println(" - ${it.videoId} ${it.title} (${it.channel}, ${it.durationSec}s)") }
        assertTrue(page.results.isNotEmpty())

        var plan: YouTubeDownloadPlan? = null
        for (r in page.results.take(6) + listOf(YouTubeSearchResult("jNQXAC9IVRw", "Me at the zoo", null, 19, null, 0))) {
            val p = runCatching { YouTubeService.resolveDownloadPlan(r.videoId) }
            println("plano ${r.videoId}: " + p.fold({ "ok ${it.height}p separado=${it.audioUrl != null}" }, { "ERRO ${it.javaClass.simpleName}: ${it.message}" }))
            if (plan == null) plan = p.getOrNull()
        }
        plan!!
        println("plano: ${plan.height}p vídeo=${plan.videoSizeBytes} áudio=${plan.audioSizeBytes} separado=${plan.audioUrl != null}")

        // Baixa só o primeiro pedaço para confirmar que o servidor aceita Range
        val req = Request.Builder().url(plan.videoUrl)
            .header("User-Agent", YouTubeService.USER_AGENT)
            .header("Range", "bytes=0-65535")
            .build()
        YouTubeService.httpClient.newCall(req).execute().use { resp ->
            println("range HTTP ${resp.code}, bytes=${resp.body?.bytes()?.size}")
            assertEquals(206, resp.code)
        }
    }

    @Test
    fun watchInfoHasPreviewPlaybackAndRelated() = runBlocking {
        assumeTrue("testes ao vivo desligados", enabled)
        val id = YouTubeService.search("galinha pintadinha").results.first().videoId
        val info = YouTubeService.watchInfo(id)
        println("watch ${info.videoId}: ${info.title} • ${info.viewCount} views • ${info.uploadDate}")
        println("prévia=${info.preview?.height}p reprodução=${info.playback?.height}p áudio separado=${info.playback?.audioUrl != null}")
        println("relacionados: ${info.related.size}; descrição: ${info.description.take(80)}")
        assertTrue(info.preview != null)
        assertTrue(info.playback != null)

        // A prévia precisa abrir do jeito que o ExoPlayer pede (Range aberto)
        val req = Request.Builder().url(info.preview!!.videoUrl)
            .header("User-Agent", YouTubeService.USER_AGENT)
            .header("Range", "bytes=0-")
            .build()
        val t0 = System.currentTimeMillis()
        YouTubeService.httpClient.newCall(req).execute().use { resp ->
            val src = resp.body!!.source()
            var read = 0L
            while (read < 2_000_000 && !src.exhausted()) { read += src.buffer.size; src.buffer.clear(); src.request(read + 65536) }
            val ms = System.currentTimeMillis() - t0
            println("prévia HTTP ${resp.code}: ${read / 1024} KB em ${ms} ms (${read * 8 / 1000 / ms.coerceAtLeast(1)} kbit/s)")
            assertTrue(resp.code == 200 || resp.code == 206)
        }
    }
}
