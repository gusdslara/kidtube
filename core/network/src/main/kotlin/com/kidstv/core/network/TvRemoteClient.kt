package com.kidstv.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.kidstv.core.common.di.Dispatcher
import com.kidstv.core.common.di.KidDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class DiscoveredTv(val name: String, val baseUrl: String)

/** The phone side of "Watch on TV": finds KidTube TVs on the network (NSD) and sends videos. */
@Singleton
class TvRemoteClient @Inject constructor(
    @param:ApplicationContext private val context: Context,
    http: OkHttpClient,
    @param:Dispatcher(KidDispatchers.IO) private val io: CoroutineDispatcher,
) {
    private val client = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
    private var nsd: NsdManager? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var sessionToken: String? = null

    private val _discovered = MutableStateFlow<List<DiscoveredTv>>(emptyList())
    val discovered: StateFlow<List<DiscoveredTv>> = _discovered.asStateFlow()

    fun startDiscovery() {
        stopDiscovery()
        val manager = context.getSystemService(NsdManager::class.java) ?: return
        nsd = manager
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains(SERVICE_TYPE_NAME)) return
                @Suppress("DEPRECATION")
                manager.resolveService(
                    service,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = serviceInfo.host?.hostAddress ?: return
                            val tv = DiscoveredTv(serviceInfo.serviceName, "http://$host:${serviceInfo.port}")
                            _discovered.update { list -> if (list.any { it.baseUrl == tv.baseUrl }) list else list + tv }
                        }
                    },
                )
            }
        }
        discovery = listener
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stopDiscovery() {
        runCatching { discovery?.let { nsd?.stopServiceDiscovery(it) } }
        discovery = null
    }

    suspend fun authenticate(baseUrl: String, pin: String): Result<String> = withContext(io) {
        runCatching {
            val request = Request.Builder().url("${baseUrl.trimEnd('/')}/api/auth/login")
                .post(JSONObject().put("pin", pin).toString().toRequestBody(JSON)).build()
            client.newCall(request).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body.string()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Falha ao autenticar na TV"))
                json.optString("sessionToken").also { sessionToken = it }
            }
        }
    }

    suspend fun playYouTubeOnTv(baseUrl: String, youtubeUrl: String, title: String?): Result<Unit> = withContext(io) {
        runCatching {
            val token = sessionToken ?: error("Conecte-se à TV de novo (Pais › Conectar TV) para enviar vídeos.")
            val payload = JSONObject().put("youtubeUrl", youtubeUrl).apply { if (!title.isNullOrBlank()) put("title", title) }
            val request = Request.Builder().url("${baseUrl.trimEnd('/')}/api/tv/play")
                .header("X-Session-Token", token)
                .post(payload.toString().toRequestBody(JSON)).build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Erro ao enviar para a TV (HTTP ${resp.code})")
            }
        }
    }

    companion object {
        private const val SERVICE_TYPE_NAME = "_kidstv._tcp"
        private const val SERVICE_TYPE = "_kidstv._tcp."
        private val JSON = "application/json".toMediaType()
    }
}
