package io.github.sumirenokai.vesqen.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbOutputStrategyResolverTest {
    private val resolver = UsbOutputStrategyResolver()
    private val device = UsbOutputDevice(id = 7, name = "USB DAC")
    private val source24 = SourcePcmFormat(sampleRateHz = 96_000, bitDepth = 24, channelCount = 2)
    private val float96 = PlatformPcmFormat(
        sampleRateHz = 96_000,
        encoding = 4,
        channelMask = 12,
        channelCount = 2,
    )
    private val floatProfile = MixerProfile(float96, bitPerfect = true)

    @Test
    fun `only explicit play and mode changes can launch a permission prompt`() {
        assertEquals(
            listOf(UsbOutputFailureOrigin.USER_PLAYBACK, UsbOutputFailureOrigin.USER_MODE_CHANGE),
            UsbOutputFailureOrigin.entries.filter { it.mayRequestUsbPermission() },
        )
    }

    @Test
    fun `a cold output that has started distinguishes route loss from a refused next item`() {
        for (origin in UsbOutputFailureOrigin.entries) {
            val cold = origin == UsbOutputFailureOrigin.SERVICE_START || origin == UsbOutputFailureOrigin.QUEUE_RESTORE
            assertEquals(origin, directFailureOrigin(origin, UsbOutputFailure.PLATFORM_ERROR, false, false))
            assertEquals(
                if (cold) UsbOutputFailureOrigin.ROUTE_CHANGE else origin,
                directFailureOrigin(origin, UsbOutputFailure.PLATFORM_ERROR, true, false),
            )
            assertEquals(
                UsbOutputFailureOrigin.ROUTE_CHANGE,
                directFailureOrigin(origin, UsbOutputFailure.DEVICE_DISCONNECTED, false, false),
            )
            assertEquals(
                UsbOutputFailureOrigin.TRACK_TRANSITION,
                directFailureOrigin(origin, UsbOutputFailure.SOURCE_FORMAT_UNSUPPORTED, true, true),
            )
        }
    }

    @Test
    fun `official mixer API availability follows runtime API level`() {
        assertFalse(MixerBitPerfectAdapterFactory.isPlatformApiAvailable(33))
        assertTrue(MixerBitPerfectAdapterFactory.isPlatformApiAvailable(34))
    }

    @Test
    fun `system mode never evaluates unavailable strict requirements`() {
        assertEquals(
            UsbOutputDecision.System,
            resolver.resolve(
                mode = UsbOutputMode.SYSTEM,
                apiLevel = 26,
                usbHostSupported = false,
                modifyAudioSettingsGranted = false,
                devices = emptyList(),
                source = null,
                mixerProfiles = null,
            ),
        )
    }

    @Test
    fun `strict mode rejects old Android before touching mixer capability`() {
        assertRejected(
            UsbOutputFailure.UNSUPPORTED_ANDROID_VERSION,
            resolver.resolve(
                mode = UsbOutputMode.STRICT_BIT_PERFECT,
                apiLevel = 33,
                usbHostSupported = true,
                modifyAudioSettingsGranted = true,
                devices = listOf(device),
                source = source24,
                mixerProfiles = null,
            ),
        )
    }

    @Test
    fun `strict prerequisites fail with a specific reason`() {
        assertRejected(
            UsbOutputFailure.USB_HOST_UNAVAILABLE,
            resolve(usbHostSupported = false),
        )
        assertRejected(
            UsbOutputFailure.MODIFY_AUDIO_SETTINGS_DENIED,
            resolve(modifyAudioSettingsGranted = false),
        )
        assertRejected(
            UsbOutputFailure.NO_USB_AUDIO_DEVICE,
            resolve(devices = emptyList()),
        )
        assertRejected(
            UsbOutputFailure.SOURCE_FORMAT_UNKNOWN,
            resolve(source = null),
        )
    }

    @Test
    fun `a compatible profile is availability and not active output`() {
        val decision = resolve(mixerProfiles = listOf(floatProfile))
        assertTrue(decision is UsbOutputDecision.Candidate)
        decision as UsbOutputDecision.Candidate
        assertEquals(device, decision.device)
        assertEquals(floatProfile, decision.mixerProfile)
        assertEquals("strict_usb.bit_perfect_available", decision.code)
    }

    @Test
    fun `actual AudioTrack request must exactly match advertised mixer format`() {
        val exact = resolve(
            mixerProfiles = listOf(floatProfile),
            audioTrackFormat = float96,
        ) as UsbOutputDecision.Candidate
        assertEquals(floatProfile, exact.mixerProfile)
        assertEquals("strict_usb.audio_track_matches_mixer", exact.code)

        assertRejected(
            UsbOutputFailure.AUDIO_TRACK_FORMAT_MISMATCH,
            resolve(
                mixerProfiles = listOf(floatProfile),
                audioTrackFormat = float96.copy(sampleRateHz = 48_000),
            ),
        )
    }

    @Test
    fun `actual AudioTrack profile must remain compatible with the source`() {
        val resampledProfile = MixerProfile(
            format = float96.copy(sampleRateHz = 48_000),
            bitPerfect = true,
        )

        assertRejected(
            UsbOutputFailure.AUDIO_TRACK_FORMAT_MISMATCH,
            resolve(
                mixerProfiles = listOf(floatProfile, resampledProfile),
                audioTrackFormat = resampledProfile.format,
            ),
        )
    }

    @Test
    fun `an unavailable active route fails closed while initial route discovery may wait`() {
        assertNull(strictRouteUnavailableFailure(UsbOutputPhase.APPLYING))
        assertEquals(
            UsbOutputFailure.ROUTE_UNAVAILABLE,
            strictRouteUnavailableFailure(UsbOutputPhase.ACTIVE),
        )
    }

    @Test
    fun `default mixer behavior cannot satisfy strict mode`() {
        val decision = resolve(mixerProfiles = listOf(floatProfile.copy(bitPerfect = false)))
        assertRejected(UsbOutputFailure.NO_MATCHING_MIXER_ATTRIBUTE, decision)
        // #35: no bit-perfect mixer at all reads as the phone's path, not as the DAC's formats.
        assertEquals(NO_BIT_PERFECT_MIXER_CODE, (decision as UsbOutputDecision.Rejected).code)
    }

    @Test
    fun `32 bit integer source does not accept float conversion`() {
        val decision = resolve(
            source = source24.copy(bitDepth = 32),
            mixerProfiles = listOf(floatProfile),
        )
        assertRejected(UsbOutputFailure.NO_MATCHING_MIXER_ATTRIBUTE, decision)
        // A bit-perfect mixer exists, just not for this format: that is the DAC's side.
        assertEquals("strict_usb.no_matching_mixer_attribute", (decision as UsbOutputDecision.Rejected).code)
    }

    @Test
    fun `status declaration follows phase without a second mutable truth`() {
        val active = UsbOutputStatus(
            mode = UsbOutputMode.STRICT_BIT_PERFECT,
            phase = UsbOutputPhase.ACTIVE,
            decisionCode = "strict_usb.active",
        )
        assertEquals(OutputDeclaration.BIT_PERFECT_ACTIVE, active.declaration)
        assertEquals(OutputDeclaration.BIT_PERFECT_ACTIVE, PlaybackSnapshot(usbOutputStatus = active).declaration)
        assertNull(active.failure)
    }

    @Test
    fun `state repository ignores duplicate and older generations`() {
        val repository = UsbOutputStateRepository()
        val observed = mutableListOf<Long>()
        repository.addListener { observed += it.generation }

        repository.publish(UsbOutputStatus(generation = 2, decisionCode = "system.new"))
        repository.publish(UsbOutputStatus(generation = 1, decisionCode = "system.old"))
        repository.publish(UsbOutputStatus(generation = 2, decisionCode = "system.duplicate"))

        assertEquals(2, repository.snapshot().generation)
        assertEquals("system.new", repository.snapshot().decisionCode)
        assertEquals(listOf(0L, 2L), observed)
    }

    /** #249: strict output never converts DSD, so the reason does not wait for a DAC. */
    @Test
    fun `a DSD source is refused with its own reason, with or without a DAC`() {
        val dsd = SourcePcmFormat(sampleRateHz = 2_822_400, bitDepth = 1, channelCount = 2)
        for (devices in listOf(listOf(device), emptyList())) {
            val decision = resolve(devices = devices, source = dsd)
            assertRejected(UsbOutputFailure.SOURCE_FORMAT_UNSUPPORTED, decision)
            assertEquals(DSD_SOURCE_CODE, (decision as UsbOutputDecision.Rejected).code)
        }
    }

    private fun resolve(
        usbHostSupported: Boolean = true,
        modifyAudioSettingsGranted: Boolean = true,
        devices: List<UsbOutputDevice> = listOf(device),
        source: SourcePcmFormat? = source24,
        mixerProfiles: List<MixerProfile>? = null,
        audioTrackFormat: PlatformPcmFormat? = null,
    ): UsbOutputDecision = resolver.resolve(
        mode = UsbOutputMode.STRICT_BIT_PERFECT,
        apiLevel = 34,
        usbHostSupported = usbHostSupported,
        modifyAudioSettingsGranted = modifyAudioSettingsGranted,
        devices = devices,
        source = source,
        mixerProfiles = mixerProfiles,
        audioTrackFormat = audioTrackFormat,
    )

    private fun assertRejected(expected: UsbOutputFailure, decision: UsbOutputDecision) {
        assertTrue(decision is UsbOutputDecision.Rejected)
        assertEquals(expected, (decision as UsbOutputDecision.Rejected).failure)
    }
}
