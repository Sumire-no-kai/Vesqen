package io.github.sumirenokai.vesqen.playback

import android.media.AudioTrack
import android.os.SystemClock
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAudioTrack

/**
 * Plays at the track's sample rate on the test clock. Robolectric reports audio as played once it is
 * written, so a player runs through its buffer at once and rebuffers until the loader catches up.
 * Instrument androidx.media3.common.util as well: Media3 otherwise extrapolates the position with the
 * computer's clock.
 */
@Implements(AudioTrack::class)
class ClockedAudioTrackShadow : ShadowAudioTrack() {
    @RealObject private lateinit var track: AudioTrack
    private var playedFrames = 0.0
    private var updatedAtMs = 0L

    @Implementation
    override fun play() {
        getPlaybackHeadPosition()
        super.play()
    }

    @Implementation
    override fun getPlaybackHeadPosition(): Int {
        val now = SystemClock.elapsedRealtime()
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) playedFrames += (now - updatedAtMs) * track.sampleRate / 1_000.0
        updatedAtMs = now
        playedFrames = playedFrames.coerceAtMost(super.getPlaybackHeadPosition().toDouble())
        return playedFrames.toInt()
    }

    @Implementation
    override fun flush() {
        super.flush()
        playedFrames = 0.0
    }
}
