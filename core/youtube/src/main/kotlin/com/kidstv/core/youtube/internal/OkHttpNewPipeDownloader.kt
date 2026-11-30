package com.kidstv.core.youtube.internal

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/** NewPipeExtractor's HTTP bridge over OkHttp, with a short retry for flaky networks. */
internal class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .url(request.url())
            .header("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        val call = builder.build()
        var attempt = 0
        while (true) {
            try {
                client.newCall(call).execute().use { resp ->
                    if (resp.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                    return Response(resp.code, resp.message, resp.headers.toMultimap(), resp.body.string(), resp.request.url.toString())
                }
            } catch (e: IOException) {
                if (++attempt >= RETRIES) throw e
                Thread.sleep(BACKOFF_MS * attempt)
            }
        }
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        private const val RETRIES = 3
        private const val BACKOFF_MS = 700L
    }
}
