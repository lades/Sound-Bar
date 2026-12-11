package com.canett.soundbar.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataRenderer
import com.canett.soundbar.bar.BarStreamer
import com.canett.soundbar.bar.MonoConverter
import java.nio.ByteBuffer

/**
 * Radio en direct ou fichiers du téléphone, décodés par ExoPlayer (MP3, AAC, HLS, Ogg, FLAC…).
 * Le lecteur joue normalement, volume à zéro, ce qui règle le rythme sur le temps réel ;
 * une dérivation (TeeAudioProcessor) recopie le son décodé vers la BusyBar.
 */
@OptIn(UnstableApi::class)
class PlayerSource(
    private val context: Context,
    private val items: List<MediaItem>,
    private val live: Boolean,
    private val listenOnPhone: Boolean,
    private val shuffle: Boolean,
    private val repeat: Boolean,
    private val streamer: BarStreamer,
    private val events: Events,
) : Source {

    interface Events {
        fun onTitle(title: String)
        fun onProblem(message: String)
        fun onPlaying()
        fun onEnded()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var retries = 0
    private var lastTitle = ""
    private val converter = MonoConverter { pcm, n -> streamer.push(pcm, n) }

    @Volatile private var floatPcm = false
    @Volatile private var pcmOk = true

    private val tee = TeeAudioProcessor(object : TeeAudioProcessor.AudioBufferSink {
        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            floatPcm = encoding == C.ENCODING_PCM_FLOAT
            pcmOk = floatPcm || encoding == C.ENCODING_PCM_16BIT
            converter.configure(sampleRateHz, channelCount)
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            if (!pcmOk) return
            if (floatPcm) converter.feedFloat(buffer) else converter.feedPcm16(buffer)
        }
    })

    private val listener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            publishTitle()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            publishTitle()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                retries = 0
                events.onPlaying()
            }
            if (playbackState == Player.STATE_ENDED && !live) {
                streamer.flush()
                events.onEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            retries++
            if (live) {
                if (retries > 8) {
                    events.onProblem("La radio ne répond plus (${error.errorCodeName})")
                    return
                }
                events.onProblem("Flux interrompu, nouvel essai… (${error.errorCodeName})")
                handler.postDelayed({
                    player?.let {
                        it.prepare()
                        it.play()
                    }
                }, 3000L * retries.coerceAtMost(4))
            } else {
                events.onProblem("Morceau illisible, on passe au suivant (${error.errorCodeName})")
                if (p.hasNextMediaItem() && retries < 20) {
                    p.seekToNextMediaItem()
                    p.prepare()
                    p.play()
                } else {
                    streamer.flush()
                    events.onEnded()
                }
            }
        }
    }

    override fun start() {
        val factory = RenderersFactory { eventHandler, _, audioListener, _, metadataOutput ->
            val sink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf<AudioProcessor>(tee))
                .build()
            arrayOf<Renderer>(
                MediaCodecAudioRenderer(context, MediaCodecSelector.DEFAULT, eventHandler, audioListener, sink),
                MetadataRenderer(metadataOutput, eventHandler.looper),
            )
        }
        val p = ExoPlayer.Builder(context, factory).build()
        p.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            listenOnPhone,
        )
        p.volume = if (listenOnPhone) 1f else 0f
        p.addListener(listener)
        p.setMediaItems(items)
        p.shuffleModeEnabled = shuffle
        p.repeatMode = if (repeat) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        p.playWhenReady = true
        p.prepare()
        player = p
    }

    override fun next() {
        val p = player ?: return
        if (p.hasNextMediaItem()) p.seekToNextMediaItem()
    }

    override fun stop() {
        handler.removeCallbacksAndMessages(null)
        player?.let {
            it.removeListener(listener)
            it.release()
        }
        player = null
    }

    private fun publishTitle() {
        val p = player ?: return
        val md = p.mediaMetadata
        val title = md.title?.toString()?.trim().orEmpty()
        val artist = (md.artist ?: md.albumArtist)?.toString()?.trim().orEmpty()
        val text = when {
            title.isNotEmpty() && artist.isNotEmpty() && !title.contains(artist, true) -> "$artist - $title"
            title.isNotEmpty() -> title
            !live -> p.currentMediaItem?.mediaId.orEmpty()
            else -> ""
        }
        if (text.isNotEmpty() && text != lastTitle) {
            lastTitle = text
            events.onTitle(text)
        }
    }
}
