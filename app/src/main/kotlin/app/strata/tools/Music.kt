package app.strata.tools

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How the songs repeat. */
enum class Again { OFF, ALL, ONE }

/** Which song comes after another: the pure part of [Music], so it can be tested. */
object SongOrder {
    /** The song [by] places on from [now] in [songs], or null at an end of the list when it doesn't [wrap]. */
    fun step(songs: List<String>, now: String, by: Int, wrap: Boolean): String? {
        if (songs.isEmpty()) return null
        val to = songs.indexOf(now) + by
        return when {
            to in songs.indices -> songs[to]
            wrap -> songs[(to % songs.size + songs.size) % songs.size]
            else -> null
        }
    }

    /** What plays when a song ends: itself, the next one, or nothing at the end of the list. */
    fun after(songs: List<String>, now: String, again: Again, shuffled: (List<String>) -> String?): String? {
        if (again == Again.ONE) return now
        return shuffled(songs) ?: step(songs, now, 1, wrap = again == Again.ALL)
    }
}

/**
 * The music that is playing. It lives outside the player's screen, so a song goes on when the screen is left
 * and when Strata is put away; [MusicService] keeps Android from stopping it and shows the controls.
 */
object Music {
    /** What the player was opened with: a song (its folder plays) or a playlist. Empty when nothing is. */
    var source by mutableStateOf("")
        private set
    /** The songs that play, in order. The player's screen keeps this up to date. */
    var songs by mutableStateOf(emptyList<String>())
    var now by mutableStateOf("")
        private set
    var shuffle by mutableStateOf(false)
    var again by mutableStateOf(Again.OFF)
    var playing by mutableStateOf(false)
        private set
    /** True once the song is loaded and can be played and paused. */
    var ready by mutableStateOf(false)
        private set
    var lengthMs by mutableIntStateOf(0)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    /** The song's own title, artist and cover, once read. */
    internal var song by mutableStateOf<Song?>(null)
        private set

    private var app: Context? = null
    private var player: MediaPlayer? = null
    private var wantPlay = true
    private val scope = MainScope()
    private var loading: Job? = null
    private var ticking: Job? = null
    private var session = 0
    private var eq: Equaliser? = null
    // Paused for a call or another app's sound, to go on when that is over.
    private var pausedForOthers = false
    private var focus: AudioFocusRequest? = null

    private fun attach(context: Context) {
        if (app != null) return
        app = context.applicationContext
        session = context.getSystemService(AudioManager::class.java).generateAudioSessionId()
    }

    /** The equaliser on this music. One for as long as music is open, so it stays on every song. */
    fun equaliser(context: Context): Equaliser {
        attach(context)
        return eq ?: Equaliser(context.applicationContext, session).also { eq = it }
    }

    /**
     * The player's screen opens on [path]. When that is what plays already (the song itself, or the same
     * playlist) nothing changes, so coming back to the player doesn't start the song again.
     */
    fun open(context: Context, path: String, isList: Boolean) {
        attach(context)
        if (isList) {
            if (source == path && now.isNotEmpty()) return
            clear()
            source = path
        } else {
            if (now == path) { source = path; return }
            clear()
            source = path
            play(path)
        }
    }

    fun play(song: String) {
        wantPlay = true
        now = song
        load()
    }

    private fun load() {
        loading?.cancel()
        halt()
        problem = null
        song = null
        positionMs = 0
        lengthMs = 0
        val context = app ?: return
        val target = now
        if (target.isEmpty()) return
        loading = scope.launch {
            val file = try {
                localCopy(context, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't open this file"
                return@launch
            }
            try {
                val made = MediaPlayer()
                made.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                made.audioSessionId = session
                // With the screen off the phone would otherwise sleep in the middle of a song.
                made.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                made.setDataSource(file.path)
                made.setOnPreparedListener { p ->
                    lengthMs = p.duration.coerceAtLeast(0)
                    ready = true
                    if (wantPlay) start() else MusicService.refresh(context)
                }
                made.setOnCompletionListener { ended() }
                made.setOnErrorListener { _, _, _ ->
                    problem = "Android can't play this file. Try another app."
                    markPlaying(false)
                    true
                }
                player = made
                made.prepareAsync()
            } catch (e: Exception) {
                problem = "Android can't play this file. Try another app."
            }
            song = withContext(Dispatchers.IO) { readSong(file) }
            MusicService.refresh(context)
        }
    }

    /** Reads the song's title and cover again, after its tags were changed. */
    fun retell() {
        val context = app ?: return
        val target = now
        if (target.isEmpty()) return
        scope.launch {
            val file = runCatching { localCopy(context, target) }.getOrNull() ?: return@launch
            val read = withContext(Dispatchers.IO) { readSong(file) }
            if (now == target) { song = read; MusicService.refresh(context) }
        }
    }

    private fun ended() {
        markPlaying(false)
        val next = SongOrder.after(songs, now, again) { all -> if (shuffle && all.size > 1) all.filter { it != now }.random() else null }
        when {
            next == null -> app?.let { MusicService.refresh(it) }
            next == now -> { runCatching { player?.seekTo(0) }; start() }
            else -> play(next)
        }
    }

    private fun start() {
        val p = player ?: return
        if (!askForSound()) return
        runCatching { p.start() }
        pausedForOthers = false
        markPlaying(true)
    }

    fun pause() {
        player?.let { p -> runCatching { if (p.isPlaying) p.pause() } }
        wantPlay = false
        markPlaying(false)
    }

    fun resume() {
        if (!ready) return
        wantPlay = true
        start()
    }

    fun toggle() = if (playing) pause() else resume()

    fun seekTo(ms: Int) {
        runCatching { player?.seekTo(ms) }
        positionMs = ms
        app?.let { MusicService.refresh(it) }
    }

    fun next() {
        val to = if (shuffle && songs.size > 1) songs.filter { it != now }.random() else SongOrder.step(songs, now, 1, wrap = true)
        to?.let(::play)
    }

    /** Well into a song, Previous goes back to its start first. */
    fun previous() {
        if (positionMs > 4000) return seekTo(0)
        val to = if (shuffle && songs.size > 1) songs.filter { it != now }.random() else SongOrder.step(songs, now, -1, wrap = true)
        to?.let(::play)
    }

    /** Lets go of the song's file, as before it is deleted. What was playing stays named. */
    fun halt() {
        player?.let { p -> runCatching { p.stop() }; runCatching { p.release() } }
        player = null
        ready = false
        markPlaying(false)
    }

    /** The player's screen was left: a song that plays goes on, a paused one is put away. */
    fun left() {
        if (!playing) stop()
    }

    /** Ends the music and takes its controls away. */
    fun stop() {
        clear()
        app?.let { MusicService.refresh(it) }
    }

    private fun clear() {
        loading?.cancel()
        halt()
        now = ""
        source = ""
        songs = emptyList()
        song = null
        problem = null
        positionMs = 0
        lengthMs = 0
        eq?.release()
        eq = null
        focus?.let { f -> app?.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(f) }
        focus = null
    }

    private fun markPlaying(value: Boolean) {
        if (playing == value) return
        playing = value
        ticking?.cancel()
        if (value) ticking = scope.launch {
            while (true) {
                player?.let { p -> runCatching { positionMs = p.currentPosition } }
                delay(250)
            }
        }
        app?.let { MusicService.refresh(it) }
    }

    /** Asks Android for the sound, so a call or another player pauses this one and it goes on afterwards. */
    private fun askForSound(): Boolean {
        val context = app ?: return false
        val manager = context.getSystemService(AudioManager::class.java)
        val request = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> { pause(); pausedForOthers = false }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (playing) { pause(); pausedForOthers = true }
                    AudioManager.AUDIOFOCUS_GAIN -> if (pausedForOthers) resume()
                }
            }
            .build().also { focus = it }
        return manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
}
