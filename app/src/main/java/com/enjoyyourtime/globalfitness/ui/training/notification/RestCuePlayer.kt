package com.enjoyyourtime.globalfitness.ui.training.notification

import android.app.Activity
import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import androidx.core.os.HandlerCompat
import com.enjoyyourtime.globalfitness.R
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plays [RestCues] with Fortia on screen. The sounds of `res/raw` (made by
 * `tools/sounds/rest_tones.py`) play at media volume ([TONE_ATTRIBUTES]: over music, through
 * headphones too, also with the ringer on vibrate or silent) while other audio is lowered
 * (transient audio focus that lets it duck, released once the last sound has played). The
 * vibration is the "rest over" notification's pattern (none in Android's silent mode, as for a
 * notification); with the alert off, the two light haptic pulses of the app's screen.
 *
 * No sound during a call, with the media volume at 0 or when Android refuses the audio focus
 * (another app holds it exclusively); a call or another app taking the focus meanwhile stops it.
 * Each sound is a short static [AudioTrack], built and released on a thread of its own, released
 * once its playback head reached the end (a timeout if Android never says so).
 */
class RestCuePlayer(private val context: Context) : RestCues.Player {
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** The audio work runs here, off the main thread; every field below is used on it only. */
    private val worker: Handler by lazy { Handler(HandlerThread("RestCues").apply { start() }.looper) }
    private val playing = HashMap<AudioTrack, Long>()
    private val sounds = HashMap<Int, Wav.Pcm?>()
    private var focus: AudioFocusRequest? = null
    private val abandonFocus = Runnable { releaseFocus() }
    private val focusChanges = AudioManager.OnAudioFocusChangeListener { change ->
        // A call or another app took the audio over: no more sound.
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopNow()
    }

    /** The activity in front (main thread), whose screen gives the haptic pulses. */
    private var resumed: WeakReference<Activity>? = null

    init {
        (context.applicationContext as? Application)?.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    resumed = WeakReference(activity)
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumed?.get() === activity) resumed = null
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    override fun prepare() {
        worker.post { if (soundAllowed() && requestFocus()) holdFocus(PREPARE_HOLD_MS) }
    }

    override fun beep() {
        worker.post { play(R.raw.rest_beep, holdAfterMs = BEEP_HOLD_MS) }
    }

    override fun end(tone: Boolean) {
        vibrate()
        worker.post { if (tone) play(R.raw.rest_end, holdAfterMs = END_HOLD_MS) else stopNow() }
    }

    override fun pulses() {
        haptic()
        main.postDelayed(::haptic, PULSE_GAP_MS)
    }

    override fun stop() {
        worker.post { stopNow() }
    }

    // ---- on the worker thread --------------------------------------------------------------

    private fun stopNow() {
        worker.removeCallbacks(abandonFocus)
        playing.keys.toList().forEach(::release)
        releaseFocus()
    }

    private fun play(sound: Int, holdAfterMs: Long) {
        val pcm = pcm(sound)
        val track = pcm?.takeIf { soundAllowed() && requestFocus() }?.let(::start)
        if (pcm == null || track == null) {
            // Skipped: nothing should hold other audio down for it.
            if (playing.isEmpty()) stopNow()
            return
        }
        // Held while it plays, and a moment after.
        worker.removeCallbacks(abandonFocus)
        playing[track] = holdAfterMs
        HandlerCompat.postDelayed(worker, { finished(track) }, track, pcm.durationMs + FINISH_TIMEOUT_MS)
    }

    /** A static track of [pcm], playing, that reports its end; null when Android gives none. */
    private fun start(pcm: Wav.Pcm): AudioTrack? {
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(TONE_ATTRIBUTES)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(pcm.sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.samples.size * 2)
                .build()
        } catch (e: RuntimeException) {
            // No audio track for now (too many open, audio server restarting): no tone.
            return null
        }
        return try {
            track.write(pcm.samples, 0, pcm.samples.size)
            if (track.state != AudioTrack.STATE_INITIALIZED) throw IllegalStateException("audio track not initialized")
            // The playback head reaches the last frame once the sound has played (later than its
            // length when the output wakes up from standby or goes to Bluetooth).
            track.setNotificationMarkerPosition(pcm.samples.size)
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(t: AudioTrack) = finished(t)

                    override fun onPeriodicNotification(t: AudioTrack) = Unit
                },
                worker,
            )
            track.play()
            track
        } catch (e: RuntimeException) {
            track.release()
            null
        }
    }

    /** [track] has played: released; other audio comes back once the last one has. */
    private fun finished(track: AudioTrack) {
        val holdAfter = playing[track] ?: return
        release(track)
        if (playing.isEmpty()) holdFocus(holdAfter)
    }

    private fun release(track: AudioTrack) {
        playing.remove(track)
        worker.removeCallbacksAndMessages(track)
        track.setPlaybackPositionUpdateListener(null)
        try {
            track.stop()
        } catch (e: IllegalStateException) {
            // Already stopped.
        }
        track.release()
    }

    private fun pcm(sound: Int): Wav.Pcm? = sounds.getOrPut(sound) {
        try {
            context.resources.openRawResource(sound).use { Wav.parse(it.readBytes()) }
        } catch (e: Exception) {
            null
        }
    }

    private fun soundAllowed(): Boolean {
        val audio = audio ?: return false
        return RestCues.soundAllowed(audio.mode, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    /** The focus is held (true), asked for now and granted, or refused (false: no sound). */
    private fun requestFocus(): Boolean {
        if (focus != null) return true
        val audio = audio ?: return false
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(TONE_ATTRIBUTES)
            .setOnAudioFocusChangeListener(focusChanges, worker)
            .build()
        val granted = try {
            audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (e: RuntimeException) {
            false
        }
        if (granted) focus = request
        return granted
    }

    /** Other audio goes back up [ms] from now, unless a sound starts meanwhile. */
    private fun holdFocus(ms: Long) {
        worker.removeCallbacks(abandonFocus)
        worker.postDelayed(abandonFocus, ms)
    }

    private fun releaseFocus() {
        val request = focus ?: return
        focus = null
        audio?.abandonAudioFocusRequest(request)
    }

    // ---- on the main thread ----------------------------------------------------------------

    private fun vibrate() {
        if (!RestCues.vibrationAllowed(audio?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL)) return
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
        if (vibrator == null || !vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(WorkoutNotifications.REST_VIBRATION, -1)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    effect,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
            }
        } catch (e: RuntimeException) {
            // No vibration (a vibrator service that refuses it): the tone, if on, still plays.
        }
    }

    /** One long-press haptic pulse on the screen in front, as the app's screens gave before (the system's haptic setting applies). */
    private fun haptic() {
        resumed?.get()?.window?.decorView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    companion object {
        /** Media volume and routing (headphones, Bluetooth). */
        val TONE_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        /** Prepared ahead of the first sound: released if none comes meanwhile. */
        private const val PREPARE_HOLD_MS = RestCues.FOCUS_LEAD_MS + 1_000L

        /** After a beep: until a little after the next one would start (the music stays down through the countdown). */
        private const val BEEP_HOLD_MS = 1_200L

        /** After the end tone has played: other audio comes back right away. */
        private const val END_HOLD_MS = 100L

        /** A track that never reports its end is released this long after its length. */
        private const val FINISH_TIMEOUT_MS = 1_500L

        /** Between the two haptic pulses with the alert off (as before). */
        private const val PULSE_GAP_MS = 180L
    }
}

/** 16-bit mono PCM WAV files, as `tools/sounds/rest_tones.py` writes them. Pure. */
object Wav {
    class Pcm(val sampleRate: Int, val samples: ShortArray) {
        val durationMs: Long get() = samples.size * 1000L / sampleRate
    }

    /** The samples of [bytes], or null for anything else than a 16-bit mono PCM WAV file. */
    fun parse(bytes: ByteArray): Pcm? {
        if (bytes.size < 12 || tag(bytes, 0) != "RIFF" || tag(bytes, 8) != "WAVE") return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var rate = 0
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val size = buffer.getInt(pos + 4)
            val body = pos + 8
            if (size < 0 || body + size > bytes.size) return null
            when (tag(bytes, pos)) {
                "fmt " -> {
                    if (size < 16) return null
                    val format = buffer.getShort(body).toInt()
                    val channels = buffer.getShort(body + 2).toInt()
                    val bits = buffer.getShort(body + 14).toInt()
                    rate = buffer.getInt(body + 4)
                    if (format != 1 || channels != 1 || bits != 16 || rate <= 0) return null
                }
                "data" -> {
                    if (rate == 0) return null
                    return Pcm(rate, ShortArray(size / 2) { buffer.getShort(body + it * 2) })
                }
            }
            // Chunks are padded to an even size.
            pos = body + size + (size and 1)
        }
        return null
    }

    private fun tag(bytes: ByteArray, at: Int): String = String(bytes, at, 4, Charsets.US_ASCII)
}
