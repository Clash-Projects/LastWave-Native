package com.lastwave.app.data.connect

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.JellyfinSession
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume
import javax.inject.Inject
import javax.inject.Singleton

/** A device (another JellyWave, Jellyfin's web or TV app, ...) that can be controlled through the server. */
data class RemoteSession(
    val id: String,
    val deviceId: String,
    val name: String,
    val client: String,
    val title: String?,
    val artist: String?,
    val cover: String?,
    val itemId: String?,
    val positionMs: Long,
    val durationMs: Long,
    val paused: Boolean,
    val queueIds: List<String>,
    /** Playing a film or show rather than music. */
    val video: Boolean = false,
)

/**
 * Tiny seam the player calls before acting. When another device is being controlled, taps on the player's own controls
 * go to that device instead. With no handler or nothing selected, every call passes straight through.
 */
object RemoteHook {
    enum class Cmd { TOGGLE, PLAY, PAUSE, NEXT, PREVIOUS, SEEK }
    interface Handler {
        fun control(cmd: Cmd, arg: Long): Boolean
        fun playTracks(tracks: List<PlayableTrack>, start: Int, mode: String): Boolean
    }

    @Volatile var bypass = false
    @Volatile var handler: Handler? = null
    /** True while another device is the one playing. */
    val active = MutableStateFlow(false)

    fun intercept(cmd: Cmd, arg: Long = 0L): Boolean = !bypass && active.value && handler?.control(cmd, arg) == true
    fun interceptPlay(tracks: List<PlayableTrack>, start: Int, mode: String): Boolean =
        !bypass && active.value && handler?.playTracks(tracks, start, mode) == true
}

/**
 * Jelly Connect: this app shows up in Jellyfin as a controllable device, tells the server what it plays, obeys remote
 * commands, and can take over other devices. Everything goes through Jellyfin's own sessions, so no extra server is needed.
 */
@Singleton
class JellyConnect @Inject constructor(
    @ApplicationContext private val context: Context,
    private val jelly: JellyfinRepository,
    private val player: MusicPlayer,
    private val scope: CoroutineScope,
) : RemoteHook.Handler {
    private val main = Handler(Looper.getMainLooper())
    private val _sessions = MutableStateFlow<List<RemoteSession>>(emptyList())
    val sessions: StateFlow<List<RemoteSession>> = _sessions.asStateFlow()
    private val _target = MutableStateFlow<String?>(null)
    val target: StateFlow<String?> = _target.asStateFlow()
    private val _targetSession = MutableStateFlow<RemoteSession?>(null)
    /** The controlled device with its latest state, or null when playing here. */
    val targetSession: StateFlow<RemoteSession?> = _targetSession.asStateFlow()
    /** The song the controlled device is on, as a playable track, so Now Playing can show it. */
    val remoteTrack = MutableStateFlow<PlayableTrack?>(null)
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    @Volatile private var started = false
    @Volatile private var socket: WebSocket? = null
    @Volatile private var mySession: JellyfinSession? = null
    @Volatile private var watching = false
    @Volatile private var watchFast = false
    private var autoTarget = false
    @Volatile private var noAutoUntil = 0L
    private var idle = 0
    private var lastSentQueue: List<String> = emptyList()
    private var missing = 0
    private val playSessionId = UUID.randomUUID().toString()

    fun start() {
        if (started) return
        started = true
        RemoteHook.handler = this
        scope.launch { jelly.session.collect { s -> mySession = s; if (s == null) close() } }
        scope.launch { socketLoop() }
        scope.launch { reportLoop() }
    }

    private fun toast(msg: String) = main.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }

    // ---- connection --------------------------------------------------------------------------------------

    private fun close() { socket?.close(1000, null); socket = null; _connected.value = false }

    private suspend fun socketLoop() {
        var backoff = 3_000L
        while (scope.isActive) {
            val s = mySession
            if (s == null) { delay(3_000); continue }
            val ok = try { runSocket(s) } catch (e: CancellationException) { throw e } catch (e: Exception) { false }
            backoff = if (ok) 3_000L else (backoff * 2).coerceAtMost(60_000L)
            delay(backoff)
        }
    }

    /** Returns true if the socket was up for a while (so the next retry is quick). */
    private suspend fun runSocket(s: JellyfinSession): Boolean = suspendCancellableCoroutine { cont ->
        var openedAt = 0L
        var keepAlive: Job? = null
        val ws = jelly.api().newSocket(s, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                openedAt = System.currentTimeMillis()
                socket = webSocket
                _connected.value = true
                scope.launch { runCatching { register(s) }; if (watching) sendSessionsStart() }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (msg.optString("MessageType")) {
                    "ForceKeepAlive" -> {
                        val every = (msg.optLong("Data", 60L) * 500L).coerceIn(5_000L, 60_000L)
                        keepAlive?.cancel()
                        keepAlive = scope.launch { while (isActive) { webSocket.send("{\"MessageType\":\"KeepAlive\"}"); delay(every) } }
                    }
                    "Sessions" -> onSessions(msg.optJSONArray("Data"))
                    "Play" -> onPlay(msg.optJSONObject("Data") ?: return)
                    "Playstate" -> onPlaystate(msg.optJSONObject("Data") ?: return)
                    "GeneralCommand" -> onGeneral(msg.optJSONObject("Data") ?: return)
                }
            }

            private fun finish() {
                keepAlive?.cancel(); socket = null; _connected.value = false
                if (cont.isActive) cont.resume(System.currentTimeMillis() - openedAt > 20_000L)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish()
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish()
        })
        cont.invokeOnCancellation { ws.cancel() }
    }

    /** Tells the server this device can be played on and controlled. */
    private suspend fun register(s: JellyfinSession) {
        val caps = JSONObject()
            .put("PlayableMediaTypes", JSONArray().put("Audio"))
            .put("SupportedCommands", JSONArray().put("SetVolume"))
            .put("SupportsMediaControl", true)
            .put("SupportsPersistentIdentifier", true)
        jelly.api().rawPost(s, "Sessions/Capabilities/Full", json = caps.toString())
    }

    /** Called while the device list or a controlled device is on screen. */
    private fun applyWatch() {
        val want = foreground || _target.value != null
        val fast = sheetOpen || _target.value != null
        if (want == watching && fast == watchFast) return
        watching = want; watchFast = fast
        if (want) sendSessionsStart() else socket?.send("{\"MessageType\":\"SessionsStop\"}")
    }

    /** The app is on screen: keep an eye on other devices (slowly) so one that is playing shows up by itself. */
    @Volatile var foreground = true
        set(v) { field = v; applyWatch() }

    private fun sendSessionsStart() {
        socket?.send("{\"MessageType\":\"SessionsStart\",\"Data\":\"0,${if (watchFast) 2000 else 6000}\"}")
        // One immediate read so the list isn't empty until the first push.
        scope.launch {
            val s = mySession ?: return@launch
            runCatching { onSessions(JSONArray(jelly.api().rawGet(s, "Sessions", mapOf("controllableByUserId" to s.userId)))) }
        }
    }

    // ---- other devices -----------------------------------------------------------------------------------

    private fun onSessions(arr: JSONArray?) {
        arr ?: return
        val s = mySession ?: return
        val list = (0 until arr.length()).mapNotNull { parse(s, arr.optJSONObject(it)) }
            .filter { it.deviceId != s.deviceId }
        _sessions.value = list
        val t = _target.value
        if (t == null) {
            // Something is playing on another device while we are quiet: show and control that.
            val p = list.firstOrNull { it.itemId != null && !it.video && !it.paused }
            if (p != null && !player.state.value.isPlaying && System.currentTimeMillis() > noAutoUntil) { autoTarget = true; setTarget(p.id); _targetSession.value = p }
        } else {
            val cur = list.firstOrNull { it.id == t }
            if (cur != null && (autoTarget || cur.video)) { idle = if (cur.video || (autoTarget && cur.itemId == null)) idle + 1 else 0; if (idle >= 3) { setTarget(null); return } }
            if (cur != null) { missing = 0; _targetSession.value = cur }
            else if (++missing >= 5) { toast("Lost connection to ${_targetSession.value?.name ?: "the device"}"); setTarget(null) }
        }
    }

    private fun parse(s: JellyfinSession, o: JSONObject?): RemoteSession? {
        o ?: return null
        if (!o.optBoolean("SupportsRemoteControl", false)) return null
        val item = o.optJSONObject("NowPlayingItem")
        val ps = o.optJSONObject("PlayState")
        val artists = item?.optJSONArray("Artists")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val cover = item?.let {
            val tag = it.optJSONObject("ImageTags")?.optString("Primary").orEmpty()
            val albumTag = it.optString("AlbumPrimaryImageTag")
            when {
                tag.isNotBlank() -> jelly.api().imageUrl(s, it.optString("Id"), tag, 160)
                albumTag.isNotBlank() && it.optString("AlbumId").isNotBlank() -> jelly.api().imageUrl(s, it.optString("AlbumId"), albumTag, 160)
                else -> null
            }
        }
        val queue = o.optJSONArray("NowPlayingQueue")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("Id") } }.orEmpty()
        val video = item != null && (item.optString("MediaType").equals("Video", true) || item.optString("Type") in setOf("Movie", "Episode", "Video"))
        return RemoteSession(
            id = o.optString("Id"), deviceId = o.optString("DeviceId"),
            name = o.optString("DeviceName").ifBlank { o.optString("Client") }, client = o.optString("Client"),
            title = if (video) null else item?.optString("Name")?.ifBlank { null }, artist = if (video) null else artists.joinToString(", ").ifBlank { null },
            cover = if (video) null else cover, itemId = if (video) null else item?.optString("Id")?.ifBlank { null },
            positionMs = (ps?.optLong("PositionTicks") ?: 0L) / 10_000L, durationMs = (item?.optLong("RunTimeTicks") ?: 0L) / 10_000L,
            paused = ps?.optBoolean("IsPaused", false) ?: false, queueIds = queue,
            video = video,
        )
    }

    private fun setTarget(id: String?) {
        _target.value = id
        missing = 0
        if (id == null) _targetSession.value = null
        RemoteHook.active.value = id != null
        if (id == null) autoTarget = false
        idle = 0
        applyWatch()
    }

    @Volatile var sheetOpen = false
        set(v) { field = v; applyWatch() }

    // ---- controlling another device ----------------------------------------------------------------------

    private suspend fun post(path: String, query: Map<String, String> = emptyMap()) {
        val s = mySession ?: return
        try { jelly.api().rawPost(s, path, query) } catch (e: CancellationException) { throw e } catch (e: Exception) { toast("That device didn't respond") }
    }

    /** Moves playback to [device]: its queue becomes ours, from the same spot, and this device goes quiet. */
    fun playOn(device: RemoteSession) {
        scope.launch {
            val st = player.state.value
            val queue = st.queue.mapNotNull { it.jellyfinItemIdOrNull() }.distinct()
            val curId = st.current?.jellyfinItemIdOrNull()
            val prev = _target.value
            if (prev != null && prev != device.id) post("Sessions/$prev/Playing/Stop")
            // That device is already playing and we aren't: just take over its controls instead of replacing its song.
            if (device.itemId != null && !device.video && !st.isPlaying && prev != device.id) {
                setTarget(device.id)
                _targetSession.value = device
                return@launch
            }
            RemoteHook.bypass = true
            try { player.pause() } finally { RemoteHook.bypass = false }
            setTarget(device.id)
            _targetSession.value = device
            if (queue.isNotEmpty() && curId != null) {
                lastSentQueue = queue
                post("Sessions/${device.id}/Playing", mapOf(
                    "playCommand" to "PlayNow", "itemIds" to queue.take(300).joinToString(","),
                    "startIndex" to queue.indexOf(curId).coerceAtLeast(0).toString(),
                    "startPositionTicks" to (st.positionMs * 10_000L).toString(),
                ))
            } else toast("Nothing is playing here yet. Pick a song to play on ${device.name}")
        }
    }

    /** True while this phone still has its own queue (it is kept, paused, while another device plays). */
    val phoneHasQueue: StateFlow<Boolean> = player.state.map { it.current != null }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Goes back to the phone's own queue where it was left, and pauses the other device. */
    fun backToPhone() {
        scope.launch {
            noAutoUntil = System.currentTimeMillis() + 8_000L
            val remoteId = _target.value
            setTarget(null)
            if (remoteId != null) post("Sessions/$remoteId/Playing/Pause")
            main.post { player.resume() }
        }
    }

    /** Brings playback back to this device from where the other one is. */
    fun playHere() {
        val t = _targetSession.value ?: run { setTarget(null); return }
        scope.launch {
            val ids = t.queueIds.ifEmpty { lastSentQueue }
            noAutoUntil = System.currentTimeMillis() + 8_000L
            setTarget(null)
            post("Sessions/${t.id}/Playing/Stop")
            val tracks = jelly.tracksByIds(ids.take(300))
            if (tracks.isNotEmpty()) {
                val idx = tracks.indexOfFirst { it.jellyfinItemIdOrNull() == t.itemId }.coerceAtLeast(0)
                RemoteHook.bypass = true
                try {
                    main.post { player.playQueue(tracks, idx, "Jelly Connect", false) }
                    if (t.positionMs > 0) { delay(800); main.post { player.seekTo(t.positionMs) } }
                } finally { delay(900); RemoteHook.bypass = false }
            }
        }
    }

    override fun control(cmd: RemoteHook.Cmd, arg: Long): Boolean {
        val id = _target.value ?: return false
        scope.launch {
            when (cmd) {
                RemoteHook.Cmd.TOGGLE -> post("Sessions/$id/Playing/PlayPause")
                RemoteHook.Cmd.PLAY -> post("Sessions/$id/Playing/Unpause")
                RemoteHook.Cmd.PAUSE -> post("Sessions/$id/Playing/Pause")
                RemoteHook.Cmd.NEXT -> post("Sessions/$id/Playing/NextTrack")
                RemoteHook.Cmd.PREVIOUS -> post("Sessions/$id/Playing/PreviousTrack")
                RemoteHook.Cmd.SEEK -> post("Sessions/$id/Playing/Seek", mapOf("seekPositionTicks" to (arg * 10_000L).toString()))
            }
        }
        return true
    }

    /** Songs played while another device is selected go to that device. Only server songs can. */
    override fun playTracks(tracks: List<PlayableTrack>, start: Int, mode: String): Boolean {
        val id = _target.value ?: return false
        val name = _targetSession.value?.name ?: "that device"
        val ids = tracks.mapNotNull { it.jellyfinItemIdOrNull() }
        if (ids.size != tracks.size || ids.isEmpty()) { toast("Only songs from your server can play on $name"); return true }
        scope.launch {
            post("Sessions/$id/Playing", mapOf(
                "playCommand" to mode.let { if (it == "NEXT") "PlayNext" else if (it == "LAST") "PlayLast" else "PlayNow" },
                "itemIds" to ids.take(300).joinToString(","), "startIndex" to start.coerceIn(0, ids.lastIndex).toString(),
            ))
            if (mode == "NOW") lastSentQueue = ids
        }
        return true
    }

    // ---- being controlled --------------------------------------------------------------------------------

    private fun onPlay(d: JSONObject) {
        if (_target.value != null) return
        val ids = d.optJSONArray("ItemIds")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        if (ids.isEmpty()) return
        val mode = d.optString("PlayCommand", "PlayNow")
        val start = d.optInt("StartIndex", 0)
        val posMs = d.optLong("StartPositionTicks", 0L) / 10_000L
        scope.launch {
            val tracks = jelly.tracksByIds(ids)
            if (tracks.isEmpty()) return@launch
            main.post {
                when (mode) {
                    "PlayNext" -> tracks.reversed().forEach { player.playNext(it) }
                    "PlayLast" -> tracks.forEach { player.addToQueue(it) }
                    else -> {
                        player.playQueue(tracks, start.coerceIn(0, tracks.lastIndex), "Jelly Connect", false)
                        if (posMs > 0) main.postDelayed({ player.seekTo(posMs) }, 800)
                    }
                }
            }
        }
    }

    private fun onPlaystate(d: JSONObject) {
        if (_target.value != null) return
        main.post {
            when (d.optString("Command")) {
                "Pause", "Stop" -> player.pause()
                "Unpause" -> player.resume()
                "PlayPause" -> player.togglePlayPause()
                "NextTrack" -> player.next()
                "PreviousTrack" -> player.previous()
                "Seek" -> player.seekTo(d.optLong("SeekPositionTicks", 0L) / 10_000L)
            }
        }
    }

    private fun onGeneral(d: JSONObject) {
        if (d.optString("Name") == "SetVolume") {
            val v = d.optJSONObject("Arguments")?.optString("Volume")?.toFloatOrNull() ?: return
            main.post { player.setAppVolume((v / 100f).coerceIn(0f, 1f)) }
        }
    }

    // ---- telling the server what this device plays --------------------------------------------------------

    private suspend fun reportLoop() {
        var lastId: String? = null
        var lastPaused = true
        var tick = 0
        player.state.map { Triple(it.current?.jellyfinItemIdOrNull(), it.isPlaying, it.current != null) }.distinctUntilChanged().collect { (id, playing, _) ->
            val s = mySession ?: return@collect
            if (_target.value != null) return@collect
            try {
                if (id != lastId) {
                    lastId?.let { report(s, "Sessions/Playing/Stopped", it, true) }
                    if (id != null) report(s, "Sessions/Playing", id, !playing)
                } else if (id != null && playing != lastPaused.not()) {
                    report(s, "Sessions/Playing/Progress", id, !playing)
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { }
            lastId = id; lastPaused = !playing
        }
    }

    private suspend fun report(s: JellyfinSession, path: String, itemId: String, paused: Boolean) {
        val pos = player.state.value.positionMs
        val body = JSONObject().put("ItemId", itemId).put("MediaSourceId", itemId).put("PositionTicks", pos * 10_000L)
            .put("IsPaused", paused).put("CanSeek", true).put("PlayMethod", "DirectPlay").put("PlaySessionId", playSessionId)
            .put("QueueableMediaTypes", JSONArray().put("Audio"))
        jelly.api().rawPost(s, path, json = body.toString())
    }

    init {
        scope.launch {
            _targetSession.map { t -> t?.itemId }.distinctUntilChanged().collect { id ->
                remoteTrack.value = if (id == null) null else runCatching { jelly.tracksByIds(listOf(id)).firstOrNull() }.getOrNull()
            }
        }
        // A heartbeat so other devices see our position (every 10 s while playing here).
        scope.launch {
            while (isActive) {
                delay(10_000)
                val s = mySession ?: continue
                val st = player.state.value
                val id = st.current?.jellyfinItemIdOrNull() ?: continue
                if (_target.value == null && st.isPlaying && started) runCatching { report(s, "Sessions/Playing/Progress", id, false) }
            }
        }
    }
}
