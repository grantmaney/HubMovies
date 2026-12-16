package com.grant.freestreaminghub.data

import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import com.grant.freestreaminghub.BuildConfig
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.MainActivity
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A title a paired phone asked this TV to play. */
data class PlayRequest(val mediaType: String, val id: Int, val season: Int, val episode: Int, val startMs: Long)

/**
 * The link to Reaper for iPhone and iPad, on the home Wi-Fi.
 *
 * The TV announces itself on the network (Bonjour/NSD "_reaper._tcp", the way Chromecast and
 * AirPlay devices do) and answers a few small requests on a local port:
 * - GET /info: the TV's name (so the phone can list it)
 * - POST /pair: with the 6-digit code shown in Settings › Phones & tablets, the phone gets a key
 *   of its own plus what it needs to work by itself (the TMDB token and the stream site), so
 *   it browses and plays without the TV after that
 * - POST /play: with that key, the TV opens the player for a title (Send to TV)
 *
 * Pairing only works while the code is on screen, and wrong codes make a new one, so nobody on
 * the network can guess their way in. Nothing here is ever logged.
 */
object PhoneLink {
    const val supported = true
    private const val SERVICE = "_reaper._tcp"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val random = SecureRandom()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "phone-link").apply { isDaemon = true } }
    private var server: ServerSocket? = null
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null

    private val _pairCode = MutableStateFlow<String?>(null)
    /** The code on screen while Settings › Phones & tablets is open (null otherwise). */
    val pairCode: StateFlow<String?> = _pairCode
    private var wrongTries = 0

    private val _play = MutableSharedFlow<PlayRequest>(extraBufferCapacity = 4)
    /** Titles phones asked to play (the TV's pages open the player for each). */
    val playRequests: SharedFlow<PlayRequest> = _play

    /** The names of the paired phones and tablets. */
    val devices: Flow<List<String>> get() = HubApp.settings.phoneKeys.map { it.keys.sorted() }

    @Serializable private data class Info(val app: String = "reaper", val name: String, val version: String)
    @Serializable private data class PairBody(val code: String = "", val device: String = "")
    @Serializable private data class PairReply(val key: String, val tmdbToken: String, val siteUrl: String, val playerOrigin: String?, val name: String)
    @Serializable private data class PlayBody(val mediaType: String = "movie", val id: Int = 0, val season: Int = 0, val episode: Int = 0, val startMs: Long = 0)

    /** Starts the server and the announcement (once, when the app starts). */
    fun start(context: Context) {
        if (server != null) return
        pool.execute {
            runCatching {
                // A fixed port when free (easy to test), any port otherwise (the phone finds it either way).
                val s = runCatching { ServerSocket(47821) }.getOrElse { ServerSocket(0) }
                server = s
                advertise(context, s.localPort)
                while (!s.isClosed) {
                    val c = s.accept()
                    pool.execute { runCatching { c.use { handle(it, context) } } }
                }
            }
        }
    }

    /** Shows a fresh pairing code (Settings › Phones & tablets is open). */
    fun startPairing() {
        wrongTries = 0
        _pairCode.value = newCode()
    }

    fun stopPairing() {
        _pairCode.value = null
    }

    /** Removes a paired phone (it can no longer send titles; it keeps what it already has). */
    fun forget(device: String) {
        HubApp.appScope.launch { HubApp.settings.removePhoneKey(device) }
    }

    private fun newCode() = (random.nextInt(900_000) + 100_000).toString()

    private fun tvName(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "TV"

    private fun advertise(context: Context, port: Int) {
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "Reaper on ${tvName(context)}"
            serviceType = SERVICE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
        }
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        nsd = manager
        registration = listener
    }

    // A very small HTTP/1.1 server: one request per connection, JSON in and out.
    private fun handle(socket: Socket, context: Context) {
        socket.soTimeout = 8_000
        val input = BufferedInputStream(socket.getInputStream())
        val head = readHead(input) ?: return
        val lines = head.split("\r\n")
        val (method, path) = lines.first().split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 16_384) ?: 0
        val body = ByteArray(length).also { var r = 0; while (r < length) { val n = input.read(it, r, length - r); if (n < 0) break; r += n } }.decodeToString()

        val (status, reply) = when {
            method == "GET" && path == "/info" ->
                200 to json.encodeToString(Info.serializer(), Info(name = tvName(context), version = BuildConfig.VERSION_NAME))
            method == "POST" && path == "/pair" -> pair(body, context)
            method == "POST" && path == "/play" -> play(headers["x-reaper-key"], body, context)
            else -> 404 to """{"error":"not found"}"""
        }
        val bytes = reply.encodeToByteArray()
        val out = socket.getOutputStream()
        out.write(("HTTP/1.1 $status ${if (status == 200) "OK" else "Error"}\r\nContent-Type: application/json\r\n" +
            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").encodeToByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun readHead(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        var last4 = 0
        while (buf.size() < 8_192) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) return buf.toString(Charsets.UTF_8.name()).trimEnd()
        }
        return null
    }

    @Synchronized
    private fun pair(body: String, context: Context): Pair<Int, String> {
        val req = runCatching { json.decodeFromString(PairBody.serializer(), body) }.getOrNull() ?: return 400 to """{"error":"bad request"}"""
        val code = _pairCode.value ?: return 403 to """{"error":"Open Settings › Phones & tablets on the TV to see the code."}"""
        if (req.code.trim() != code) {
            // A few wrong tries and the code changes, so it can't be guessed.
            if (++wrongTries >= 5) { wrongTries = 0; _pairCode.value = newCode() }
            return 403 to """{"error":"That code doesn't match the one on the TV."}"""
        }
        val key = ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val device = req.device.trim().take(40).ifBlank { "Phone" }
        runBlocking { HubApp.settings.addPhoneKey(device, key) }
        _pairCode.value = newCode()
        val origin = runBlocking { HubApp.settings.embedOrigin.first() }
        return 200 to json.encodeToString(
            PairReply.serializer(),
            PairReply(key, BuildConfig.TMDB_READ_TOKEN, BuildConfig.STREAM_SITE_URL, origin, tvName(context)),
        )
    }

    private fun play(key: String?, body: String, context: Context): Pair<Int, String> {
        val keys = runBlocking { HubApp.settings.phoneKeys.first() }
        if (key.isNullOrBlank() || key !in keys.values) return 403 to """{"error":"Pair this phone with the TV again."}"""
        val req = runCatching { json.decodeFromString(PlayBody.serializer(), body) }.getOrNull() ?: return 400 to """{"error":"bad request"}"""
        if (req.id <= 0) return 400 to """{"error":"bad request"}"""
        val request = PlayRequest(req.mediaType, req.id, req.season, req.episode, req.startMs.coerceAtLeast(0))
        val onScreen = MainActivity.current?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) == true
        if (!onScreen) {
            // Android doesn't let an app in the background bring itself up (it's tried anyway);
            // the request waits and plays as soon as Reaper is opened on the TV.
            runCatching {
                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
        }
        pending = request
        pendingAt = System.currentTimeMillis()
        _play.tryEmit(request)
        return 200 to """{"ok":true,"onScreen":$onScreen}"""
    }

    @Volatile private var pending: PlayRequest? = null
    @Volatile private var pendingAt = 0L

    /**
     * The title a phone asked for, once (null if none is waiting). [playRequests] only signals;
     * pages take the request here, so one that arrived while the app was starting isn't lost
     * and none plays twice.
     */
    @Synchronized
    fun take(): PlayRequest? = pending.takeIf { System.currentTimeMillis() - pendingAt < 10 * 60_000 }.also { pending = null }
}
