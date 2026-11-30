package com.kidstv.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.common.displayName
import com.kidstv.core.data.repository.ChannelRepository
import com.kidstv.core.data.repository.KnownYouTubeMetadata
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.repository.StorageRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.storage.DeviceStorageManager
import com.kidstv.core.data.sync.LibrarySync
import com.kidstv.core.data.sync.SyncJson
import com.kidstv.core.data.sync.SyncSummary
import com.kidstv.core.model.AddedFrom
import com.kidstv.core.model.Video
import com.kidstv.core.youtube.YouTubeClient
import dagger.hilt.android.qualifiers.ApplicationContext
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/** A phone copying its library to this TV ("Copy library to the TV"), for the TV's setup screen. */
sealed interface TvSyncState {
    data object Idle : TvSyncState
    data class Receiving(val sourceDevice: String) : TvSyncState
    data class Done(val summary: SyncSummary) : TvSyncState
    data class Failed(val message: String) : TvSyncState
}

sealed interface TvRemoteCommand {
    data class PlayVideo(val videoId: Long) : TvRemoteCommand
    data class PlayYouTubeUrl(val url: String, val title: String?) : TvRemoteCommand
}

/**
 * The TV's local web server: the Parents' panel opened from the QR code (add/upload videos,
 * channels, quota), the phone's "play on TV" endpoint and "copy the phone's library to the TV".
 * PIN-protected sessions, throttled login.
 */
@Singleton
class TvLocalServer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val videos: VideoRepository,
    private val channels: ChannelRepository,
    private val parental: ParentalRepository,
    private val storage: StorageRepository,
    private val storageManager: DeviceStorageManager,
    private val youtube: YouTubeClient,
    private val librarySync: LibrarySync
) : NanoHTTPD(DEFAULT_PORT) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeSessions = ConcurrentHashMap.newKeySet<String>()
    private data class LoginAttempts(var failures: Int = 0, var lockedUntilMs: Long = 0L)
    private val loginAttempts = ConcurrentHashMap<String, LoginAttempts>()
    val pairToken: String = UUID.randomUUID().toString().take(8)

    private val _remoteCommands = MutableSharedFlow<TvRemoteCommand>(extraBufferCapacity = 16)
    val remoteCommands: SharedFlow<TvRemoteCommand> = _remoteCommands.asSharedFlow()

    private val _syncState = MutableStateFlow<TvSyncState>(TvSyncState.Idle)
    val syncState: StateFlow<TvSyncState> = _syncState.asStateFlow()

    /** Shown on phones that find this TV ("KidTube - Sala"). */
    val deviceName: String by lazy { DeviceInfo.displayName(context) }

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    fun startServerAndRegister(): String? {
        if (!isAlive) {
            start(SOCKET_READ_TIMEOUT, false)
        }
        registerNsdService(listeningPort)
        val ip = LocalNetwork.ipv4Address() ?: return null
        return "http://$ip:$listeningPort/?pair=$pairToken"
    }

    fun stopServer() {
        unregisterNsdService()
        if (isAlive) stop()
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val method = session.method

        return try {
            when {
                method == Method.GET && uri == "/" -> {
                    newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", TvWebPortalHtml.buildHtml())
                }

                method == Method.GET && uri == "/api/status" -> {
                    val authed = isAuthenticated(session)
                    val json = JSONObject().apply {
                        put("hasPinConfigured", parental.settings.value.hasPinConfigured)
                        put("authenticated", authed)
                        put("appName", "KidTube")
                        put("deviceName", deviceName)
                        put("syncFormat", com.kidstv.core.data.sync.LibrarySnapshot.FORMAT)
                    }
                    jsonResponse(Response.Status.OK, json)
                }

                method == Method.POST && uri == "/api/auth/setup" -> handleAuthSetup(session)

                method == Method.POST && uri == "/api/auth/login" -> handleAuthLogin(session)

                // Authenticated Parent Endpoints
                method == Method.GET && uri == "/api/catalog" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    handleGetCatalog()
                }

                method == Method.POST && uri == "/api/videos/youtube" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    handleAddYouTube(session)
                }

                method == Method.GET && uri == "/api/youtube/search" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val q = session.parameters["q"]?.firstOrNull()?.trim().orEmpty()
                    if (q.isEmpty()) return errorResponse(Response.Status.BAD_REQUEST, "Digite o que buscar.")
                    handleYouTubeSearch(q)
                }

                method == Method.POST && uri == "/api/videos/download" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val id = session.parameters["id"]?.firstOrNull()?.toLongOrNull()
                        ?: return errorResponse(Response.Status.BAD_REQUEST, "ID inválido.")
                    videos.download(id)
                    jsonResponse(Response.Status.OK, JSONObject().put("queued", true))
                }

                method == Method.POST && uri == "/api/videos/upload" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    handleUploadVideo(session)
                }

                method == Method.DELETE && uri == "/api/videos" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val id = session.parameters["id"]?.firstOrNull()?.toLongOrNull()
                        ?: return errorResponse(Response.Status.BAD_REQUEST, "ID inválido.")
                    runBlocking { videos.delete(id) }
                    jsonResponse(Response.Status.OK, JSONObject().put("deleted", true))
                }

                method == Method.POST && uri == "/api/playlists" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val body = readJsonBody(session)
                    val name = body.optString("name").trim()
                    if (name.isEmpty()) return errorResponse(Response.Status.BAD_REQUEST, "Nome obrigatório.")
                    val chNum = if (body.has("channelNumber")) body.optInt("channelNumber", 0).takeIf { it > 0 } else null
                    val iconKey = body.optString("iconKey", "tv").ifBlank { "tv" }
                    val id = runBlocking {
                        channels.create(name = name, channelNumber = chNum, iconKey = iconKey)
                    }
                    jsonResponse(Response.Status.OK, JSONObject().put("id", id))
                }

                method == Method.DELETE && uri == "/api/playlists" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val id = session.parameters["id"]?.firstOrNull()?.toLongOrNull()
                        ?: return errorResponse(Response.Status.BAD_REQUEST, "ID inválido.")
                    runBlocking { channels.delete(id) }
                    jsonResponse(Response.Status.OK, JSONObject().put("deleted", true))
                }

                method == Method.POST && uri == "/api/storage/quota" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val body = readJsonBody(session)
                    val quotaMb = body.optInt("quotaMb", 4096)
                    runBlocking { parental.setStorageQuotaMb(quotaMb) }
                    jsonResponse(Response.Status.OK, JSONObject().put("quotaMb", quotaMb))
                }

                method == Method.POST && uri == "/api/sync/import" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    handleSyncImport(session)
                }

                method == Method.POST && uri == "/api/tv/play" -> {
                    if (!isAuthenticated(session)) return unauthorized()
                    val body = readJsonBody(session)
                    val videoId = body.optLong("videoId", -1L)
                    val ytUrl = body.optString("youtubeUrl").takeIf { it.isNotBlank() }
                    val title = body.optString("title").takeIf { it.isNotBlank() }
                    when {
                        videoId > 0L -> _remoteCommands.tryEmit(TvRemoteCommand.PlayVideo(videoId))
                        ytUrl != null -> _remoteCommands.tryEmit(TvRemoteCommand.PlayYouTubeUrl(ytUrl, title))
                        else -> return errorResponse(Response.Status.BAD_REQUEST, "Informe videoId ou youtubeUrl.")
                    }
                    jsonResponse(Response.Status.OK, JSONObject().put("dispatched", true))
                }

                else -> errorResponse(Response.Status.NOT_FOUND, "Rota não encontrada.")
            }
        } catch (e: Exception) {
            errorResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Erro interno")
        }
    }

    private fun handleSyncImport(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
        if (length > MAX_SYNC_BYTES) return errorResponse(Response.Status.PAYLOAD_TOO_LARGE, "Biblioteca grande demais para copiar de uma vez.")
        val body = HashMap<String, String>().also { session.parseBody(it) }["postData"].orEmpty()
        val request = runCatching { SyncJson.decodeRequest(body) }.getOrElse {
            val message = (it as? IllegalArgumentException)?.message?.takeIf { m -> m.startsWith("Atualize") }
                ?: "Não foi possível ler a biblioteca enviada pelo celular."
            _syncState.value = TvSyncState.Failed(message)
            return errorResponse(Response.Status.BAD_REQUEST, message)
        }
        _syncState.value = TvSyncState.Receiving(request.snapshot.sourceDevice.ifBlank { "celular" })
        return runCatching { runBlocking { librarySync.import(request) } }.fold(
            onSuccess = { summary ->
                _syncState.value = TvSyncState.Done(summary)
                newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", SyncJson.encodeSummary(summary))
            },
            onFailure = {
                val message = "Falha ao copiar a biblioteca: ${it.message ?: "erro interno"}"
                _syncState.value = TvSyncState.Failed(message)
                errorResponse(Response.Status.INTERNAL_ERROR, message)
            }
        )
    }

    private fun handleAuthSetup(session: IHTTPSession): Response {
        if (session.headers["x-pair-token"] != pairToken) {
            return errorResponse(Response.Status.FORBIDDEN, "Abra o QR Code exibido na TV para configurar a senha.")
        }
        if (parental.settings.value.hasPinConfigured) {
            return errorResponse(Response.Status.FORBIDDEN, "A senha já foi configurada anteriormente.")
        }
        val body = readJsonBody(session)
        val pin = body.optString("pin").trim()
        if (!runBlocking { parental.setPin(pin) }) {
            return errorResponse(Response.Status.BAD_REQUEST, "A senha precisa ter pelo menos 4 caracteres.")
        }
        val token = UUID.randomUUID().toString()
        activeSessions.add(token)
        return jsonResponse(Response.Status.OK, JSONObject().put("sessionToken", token))
    }

    private fun handleAuthLogin(session: IHTTPSession): Response {
        if (!parental.settings.value.hasPinConfigured) {
            return errorResponse(Response.Status.BAD_REQUEST, "Configure a senha primeiro.")
        }
        val remoteAddress = session.remoteIpAddress ?: "unknown"
        val attempts = loginAttempts.computeIfAbsent(remoteAddress) { LoginAttempts() }
        val now = System.currentTimeMillis()
        synchronized(attempts) {
            if (now < attempts.lockedUntilMs) {
                return errorResponse(Response.Status.FORBIDDEN, "Muitas tentativas. Aguarde 30 segundos e tente novamente.")
            }
        }
        val body = readJsonBody(session)
        val pin = body.optString("pin").trim()
        if (!runBlocking { parental.verifyPin(pin) }) {
            synchronized(attempts) {
                attempts.failures++
                if (attempts.failures >= MAX_PIN_ATTEMPTS) {
                    attempts.failures = 0
                    attempts.lockedUntilMs = System.currentTimeMillis() + PIN_LOCKOUT_MS
                }
            }
            return errorResponse(Response.Status.UNAUTHORIZED, "Senha incorreta.")
        }
        loginAttempts.remove(remoteAddress, attempts)
        val token = UUID.randomUUID().toString()
        activeSessions.add(token)
        return jsonResponse(Response.Status.OK, JSONObject().put("sessionToken", token))
    }

    private fun handleGetCatalog(): Response {
        val videos = runBlocking { videos.getAll() }
        val playlists = runBlocking { channels.getAll() }
        val storage = runBlocking { storage.current() }

        val videosArr = JSONArray().apply {
            videos.forEach { put(videoToJson(it)) }
        }
        val playlistsArr = JSONArray().apply {
            playlists.forEach { pwv ->
                put(
                    JSONObject().apply {
                        put("id", pwv.channel.id)
                        put("name", pwv.channel.name)
                        put("channelNumber", pwv.channel.channelNumber)
                        put("iconKey", pwv.channel.iconKey)
                        put("videoCount", pwv.videos.size)
                    }
                )
            }
        }
        val storageObj = JSONObject().apply {
            put("totalDeviceBytes", storage.totalDeviceBytes)
            put("freeDeviceBytes", storage.freeDeviceBytes)
            put("appVideosBytes", storage.appVideosBytes)
            put("quotaBytes", storage.quotaBytes)
            put("remainingAllowedBytes", storage.remainingAllowedBytes)
            put("usedRatioOfQuota", storage.usedRatioOfQuota.toDouble())
        }
        val root = JSONObject().apply {
            put("videos", videosArr)
            put("playlists", playlistsArr)
            put("storage", storageObj)
        }
        return jsonResponse(Response.Status.OK, root)
    }

    private fun handleAddYouTube(session: IHTTPSession): Response {
        val body = readJsonBody(session)
        val url = body.optString("url")
        val title = body.optString("title").takeIf { it.isNotBlank() }
        val playlistId = if (body.isNull("playlistId")) null else body.optLong("playlistId", -1L).takeIf { it > 0L }
        val download = body.optBoolean("download", false)
        val fromSearch = body.has("durationSec")
        val result = runBlocking {
            videos.addYouTube(
                rawUrl = url,
                customTitle = if (fromSearch) null else title,
                channelId = playlistId,
                addedFrom = AddedFrom.TV_QR_WEB,
                download = download,
                known = if (fromSearch && title != null) {
                    KnownYouTubeMetadata(
                        title = title,
                        channel = body.optString("channel").takeIf { it.isNotBlank() },
                        thumbnailUrl = body.optString("thumbnailUrl").takeIf { it.startsWith("https://") },
                        durationMs = body.optLong("durationSec", 0L) * 1000L
                    )
                } else {
                    null
                }
            )
        }
        return result.fold(
            onSuccess = { jsonResponse(Response.Status.OK, videoToJson(it)) },
            onFailure = { errorResponse(Response.Status.BAD_REQUEST, it.message ?: "URL inválida") }
        )
    }

    private fun handleYouTubeSearch(query: String): Response {
        val page = runBlocking { youtube.search(query) }
        val arr = JSONArray()
        runBlocking {
            page.results.forEach { r ->
                val existing = videos.getByYoutubeId(r.videoId)
                arr.put(
                    JSONObject().apply {
                        put("videoId", r.videoId)
                        put("title", r.title)
                        put("channel", r.channel ?: JSONObject.NULL)
                        put("durationSec", r.durationSec)
                        put("thumbnailUrl", r.thumbnailUrl ?: JSONObject.NULL)
                        put("inCatalog", existing != null)
                        put("downloaded", existing?.isDownloadedYouTube == true)
                    }
                )
            }
        }
        return jsonResponse(Response.Status.OK, JSONObject().put("results", arr))
    }

    private fun handleUploadVideo(session: IHTTPSession): Response {
        val contentLength = session.headers["content-length"]?.toLongOrNull() ?: 0L
        if (contentLength > 0L) {
            val (fits, reason) = storageManager.canFitNewFile(contentLength, parental.settings.value.storageQuotaMb)
            if (!fits) {
                return errorResponse(Response.Status.PAYLOAD_TOO_LARGE, reason ?: "Sem espaço na TV.")
            }
        }

        val files = HashMap<String, String>()
        session.parseBody(files)

        val tempPath = files["file"]
            ?: return errorResponse(Response.Status.BAD_REQUEST, "Arquivo não enviado.")
        val tempFile = File(tempPath)
        val originalName = session.parameters["file"]?.firstOrNull() ?: "video.mp4"
        val customTitle = session.parameters["title"]?.firstOrNull()?.takeIf { it.isNotBlank() }
        val playlistId = session.parameters["playlistId"]?.firstOrNull()?.toLongOrNull()

        val result = runBlocking {
            videos.addUploadedFile(tempFile, originalName, customTitle, playlistId)
        }
        return result.fold(
            onSuccess = { jsonResponse(Response.Status.OK, videoToJson(it)) },
            onFailure = { errorResponse(Response.Status.BAD_REQUEST, it.message ?: "Falha ao salvar vídeo.") }
        )
    }

    private fun isAuthenticated(session: IHTTPSession): Boolean {
        val headerToken = session.headers["x-session-token"]
        return headerToken != null && activeSessions.contains(headerToken)
    }

    private fun readJsonBody(session: IHTTPSession): JSONObject {
        val map = HashMap<String, String>()
        session.parseBody(map)
        val raw = map["postData"] ?: "{}"
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun videoToJson(v: Video): JSONObject = JSONObject().apply {
        put("id", v.id)
        put("title", v.title)
        put("sourceType", v.sourceType.name)
        put("youtubeId", v.youtubeId)
        put("fileSizeBytes", v.fileSizeBytes)
        put("durationMs", v.durationMs)
        put("downloadStatus", v.downloadStatus.name)
    }

    private fun unauthorized(): Response =
        errorResponse(Response.Status.UNAUTHORIZED, "401 Autenticação necessária")

    private fun jsonResponse(status: Response.Status, obj: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", obj.toString())

    private fun errorResponse(status: Response.Status, message: String): Response =
        jsonResponse(status, JSONObject().put("error", message))

    private fun registerNsdService(port: Int) {
        try {
            unregisterNsdService()
            val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = manager
            val info = NsdServiceInfo().apply {
                serviceName = "KidTube - $deviceName".take(63)
                serviceType = "_kidstv._tcp."
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun unregisterNsdService() {
        try {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        } catch (_: Exception) {
        } finally {
            registrationListener = null
        }
    }

    companion object {
        const val DEFAULT_PORT = 8787
        private const val MAX_PIN_ATTEMPTS = 5
        private const val PIN_LOCKOUT_MS = 30_000L
        private const val MAX_SYNC_BYTES = 8L * 1024 * 1024
    }
}
