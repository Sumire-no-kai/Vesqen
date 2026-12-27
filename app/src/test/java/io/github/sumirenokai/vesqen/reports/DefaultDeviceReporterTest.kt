package io.github.sumirenokai.vesqen.reports

import java.io.IOException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DefaultDeviceReporterTest {
    @Test fun `preview system share email and uploader receive the same immutable bytes with one capture`() = runBlocking {
        val delivered = mutableListOf<Pair<Boolean, ByteArray>>()
        val uploader = FakeDeviceReportUploader()
        var captures = 0
        val reporter = DefaultDeviceReporter(CoroutineScope(coroutineContext + Dispatchers.Unconfined),
            capture = { captures++; reportData() },
            sharer = DeviceReportSharer { artifact, email -> delivered += email to artifact.copyBytes(); null }, uploader = uploader)
        reporter.generate()
        val preview = (reporter.snapshot.value.state as DeviceReportState.Preview).report
        val expected = preview.previewText.toByteArray(Charsets.UTF_8)
        preview.copyBytes().fill(0)
        reporter.send(DeviceReportDelivery.SHARE)
        assertEquals(DeviceReportState.Sent(preview, DeviceReportDelivery.SHARE), reporter.snapshot.value.state)
        reporter.send(DeviceReportDelivery.EMAIL)
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(DeviceReportState.Sent(preview, DeviceReportDelivery.UPLOAD), reporter.snapshot.value.state)
        assertEquals(listOf(uploader.reportId), reporter.snapshot.value.receipts)
        assertEquals(1, captures)
        assertEquals(listOf(false, true), delivered.map { it.first })
        delivered.forEach { assertArrayEquals(expected, it.second) }
        assertArrayEquals(expected, uploader.uploads.single())
        assertSame(preview, (reporter.snapshot.value.state as DeviceReportState.Sent).report)
        uploader.uploads.single().fill(0)
        assertArrayEquals(expected, uploader.uploads.single())
    }

    @Test fun `artifact does not retain mutable input or expose writable storage`() {
        val input = "你好\n".toByteArray()
        val artifact = DeviceReportArtifact(input)
        input.fill(0)
        artifact.copyBytes().fill(0)
        assertEquals("你好\n", artifact.previewText)
        assertArrayEquals("你好\n".toByteArray(), artifact.copyBytes())
        assertEquals(DeviceReportArtifact("你好\n".toByteArray()).sha256, artifact.sha256)
    }

    @Test fun `invalid utf8 cannot create a preview that differs from the sent payload`() {
        assertThrows(java.nio.charset.CharacterCodingException::class.java) { DeviceReportArtifact(byteArrayOf(0xc3.toByte())) }
    }

    @Test fun `selection change cancels pending generation and invalidates previous preview`() = runBlocking {
        val release = CompletableDeferred<Unit>()
        var captures = 0
        var sends = 0
        val reporter = DefaultDeviceReporter(CoroutineScope(coroutineContext + Dispatchers.Unconfined), {
            captures++
            release.await()
            reportData()
        }, DeviceReportSharer { _, _ -> sends++; null })
        reporter.generate()
        reporter.generate()
        assertEquals(DeviceReportState.Generating, reporter.snapshot.value.state)
        assertEquals(1, captures)
        reporter.setOptions(DeviceReportOptions(includeFileNames = true))
        release.complete(Unit)
        yield()
        assertEquals(DeviceReportState.Editing, reporter.snapshot.value.state)
        reporter.send(DeviceReportDelivery.SHARE)
        assertEquals(0, sends)
        reporter.generate()
        assertTrue(reporter.snapshot.value.state is DeviceReportState.Preview)
        reporter.setOptions(DeviceReportOptions())
        assertEquals(DeviceReportState.Editing, reporter.snapshot.value.state)
    }

    @Test fun `a late receipt after discard cannot retire records or replace the next preview`() = runBlocking {
        val receipt = CompletableDeferred<Unit>()
        var retired = 0
        val submissions = mutableListOf<ByteArray>()
        val uploader = object : DeviceReportUploader {
            override suspend fun upload(report: DeviceReportArtifact): DeviceReportUploadResult {
                submissions += report.copyBytes()
                // Model an I/O completion that races with cancellation.
                if (submissions.size == 1) withContext(NonCancellable) { receipt.await() }
                return DeviceReportUploadResult.Uploaded("receipt")
            }
        }
        val reporter = DefaultDeviceReporter(
            CoroutineScope(coroutineContext + Dispatchers.Unconfined), { reportData() },
            DeviceReportSharer { _, _ -> null }, uploader, delivered = { retired++ },
        )
        reporter.setOptions(DeviceReportOptions(crashes = true))
        reporter.generate()
        val first = (reporter.snapshot.value.state as DeviceReportState.Preview).report
        reporter.send(DeviceReportDelivery.UPLOAD)
        reporter.discard()
        reporter.setOptions(DeviceReportOptions())
        reporter.send(DeviceReportDelivery.UPLOAD)
        reporter.generate()
        val next = reporter.snapshot.value.state as DeviceReportState.Preview
        receipt.complete(Unit)
        yield()
        assertSame(next, reporter.snapshot.value.state)
        assertArrayEquals(first.copyBytes(), submissions.single())
        assertEquals(0, retired)
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertArrayEquals(next.report.copyBytes(), submissions.last())
        assertEquals(2, submissions.size)
        assertEquals(1, retired)
    }

    @Test fun `every receipt of a report outlives the next send and goes with the report`() = runBlocking {
        val uploader = FakeDeviceReportUploader()
        var shareFailure: DeviceReportFailure? = null
        val reporter = DefaultDeviceReporter(CoroutineScope(coroutineContext + Dispatchers.Unconfined),
            { reportData() }, DeviceReportSharer { _, _ -> shareFailure }, uploader)
        fun receipts() = reporter.snapshot.value.receipts
        reporter.generate()
        uploader.reportId = "first"
        reporter.send(DeviceReportDelivery.UPLOAD)
        // The page asks for the receipt by email, and its Email button is the obvious way to send one.
        reporter.send(DeviceReportDelivery.EMAIL)
        assertEquals(DeviceReportDelivery.EMAIL, (reporter.snapshot.value.state as DeviceReportState.Sent).delivery)
        assertEquals(listOf("first"), receipts())
        shareFailure = DeviceReportFailure.NO_SHARE_APPLICATION
        reporter.send(DeviceReportDelivery.SHARE)
        assertTrue(reporter.snapshot.value.state is DeviceReportState.Failed)
        assertEquals(listOf("first"), receipts())
        // Both uploads are on the server, so both receipts stay.
        uploader.reportId = "second"
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(listOf("first", "second"), receipts())
        uploader.failure = DeviceReportFailure.UPLOAD_FAILED
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(listOf("first", "second"), receipts())

        reporter.generate()
        assertEquals(emptyList<String>(), receipts())
        uploader.failure = null
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(listOf("second"), receipts())
        reporter.discard()
        assertEquals(DeviceReportSnapshot(), reporter.snapshot.value)
    }

    @Test fun `delivery failure retains preview and retry never recaptures`() = runBlocking {
        var captures = 0
        var fail = true
        val reporter = DefaultDeviceReporter(CoroutineScope(coroutineContext + Dispatchers.Unconfined), { captures++; reportData() },
            DeviceReportSharer { _, _ -> if (fail) throw IOException("private-path") else null })
        reporter.generate()
        val preview = (reporter.snapshot.value.state as DeviceReportState.Preview).report
        reporter.send(DeviceReportDelivery.EMAIL)
        val failed = reporter.snapshot.value.state as DeviceReportState.Failed
        assertEquals(DeviceReportFailure.SHARE_FAILED, failed.reason)
        assertSame(preview, failed.report)
        fail = false
        reporter.send(DeviceReportDelivery.EMAIL)
        assertSame(preview, (reporter.snapshot.value.state as DeviceReportState.Sent).report)
        assertEquals(1, captures)
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(DeviceReportFailure.UPLOAD_NOT_CONFIGURED, (reporter.snapshot.value.state as DeviceReportState.Failed).reason)
        reporter.discard()
        assertEquals(DeviceReportState.Editing, reporter.snapshot.value.state)
    }

    @Test fun `duplicate sends are ignored while sending and generation failures use codes only`() = runBlocking {
        val pending = CompletableDeferred<Unit>()
        var calls = 0
        val reporter = DefaultDeviceReporter(CoroutineScope(coroutineContext + Dispatchers.Unconfined), { reportData() }, DeviceReportSharer { _, _ ->
            calls++; pending.await(); null
        })
        reporter.generate()
        reporter.send(DeviceReportDelivery.SHARE)
        reporter.send(DeviceReportDelivery.EMAIL)
        assertTrue(reporter.snapshot.value.state is DeviceReportState.Sending)
        assertEquals(1, calls)
        reporter.discard()
        pending.complete(Unit)
        yield()
        assertEquals(DeviceReportState.Editing, reporter.snapshot.value.state)
        val failing = DefaultDeviceReporter(this, { throw IOException("/private/track.flac") }, DeviceReportSharer { _, _ -> null })
        failing.generate()
        yield()
        assertEquals(DeviceReportState.Failed(DeviceReportFailure.GENERATION_FAILED), failing.snapshot.value.state)
    }

    @Test fun `only an uploaded report hands over the data it was made from`() = runBlocking {
        val delivered = mutableListOf<DeviceReportData>()
        val captured = reportData()
        val uploader = FakeDeviceReportUploader().apply { failure = DeviceReportFailure.UPLOAD_FAILED }
        val reporter = DefaultDeviceReporter(CoroutineScope(coroutineContext + Dispatchers.Unconfined), { captured },
            DeviceReportSharer { _, _ -> null }, uploader = uploader, delivered = delivered::add)
        reporter.setOptions(DeviceReportOptions(crashes = true))
        reporter.generate()
        // The person can still back out of the share sheet or the mail draft.
        reporter.send(DeviceReportDelivery.SHARE)
        reporter.send(DeviceReportDelivery.EMAIL)
        assertTrue(reporter.snapshot.value.state is DeviceReportState.Sent)
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertTrue(reporter.snapshot.value.state is DeviceReportState.Failed)
        assertTrue(delivered.isEmpty())
        uploader.failure = null
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(listOf(captured), delivered)
        // Starting over drops the report, so nothing more is handed over.
        reporter.discard()
        reporter.send(DeviceReportDelivery.UPLOAD)
        assertEquals(1, delivered.size)
    }

    @Test fun `debug fake lets UI drive preview and errors without IO`() {
        val fake = FakeDeviceReporter()
        fake.setOptions(DeviceReportOptions(recentErrors = true))
        fake.generate()
        assertEquals(DeviceReportState.Generating, fake.snapshot.value.state)
        val report = DeviceReportGenerator.generate(reportData(), fake.snapshot.value.options)
        fake.emit(DeviceReportState.Preview(report))
        fake.send(DeviceReportDelivery.EMAIL)
        assertEquals(DeviceReportState.Sending(report, DeviceReportDelivery.EMAIL), fake.snapshot.value.state)
        fake.emit(DeviceReportState.Failed(DeviceReportFailure.NO_SHARE_APPLICATION, report))
        fake.discard()
        assertEquals(DeviceReportState.Editing, fake.snapshot.value.state)
    }
}
