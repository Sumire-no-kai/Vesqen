package io.github.sumirenokai.vesqen.premium

import android.content.Context
import android.util.AtomicFile
import io.github.sumirenokai.vesqen.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.security.PublicKey
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

internal fun createLicenseAccess(context: Context, scope: CoroutineScope, onChanged: () -> Unit): LicenseAccess? {
    if (!BuildConfig.DEBUG && !BuildConfig.PREMIUM_ENFORCED) return null
    val transport = BuildConfig.LICENSE_API_BASE_URL.takeIf(String::isNotEmpty)?.let { HttpsLicenseTransport(it) }
    return LicenseBook(
        scope = scope,
        store = AndroidLicenseStore(context),
        key = AndroidInstallationKey(),
        verifier = LicenseVerifier(LicenseKeys.trusted(BuildConfig.LICENSE_TEST_KEY)),
        redemption = transport?.let { HttpLicenseRedemption(it, BuildConfig.VERSION_NAME) },
        bundledRevocations = LicenseRevocations(), // No production licenses exist yet.
        onChanged = onChanged,
        revocationStore = AndroidRevocationStore(context),
        fetchRevocations = transport?.let { it::fetchRevocations },
    )
}

internal object LicenseKeys {
    /** From app/license-production-keys.txt; the build rejects an entry that is not a P-256 key. */
    private val production = parse(BuildConfig.LICENSE_PRODUCTION_KEYS)

    fun trusted(testConfig: String): Map<Int, PublicKey> {
        val id = testConfig.substringBefore(':').toIntOrNull()?.takeIf { it in 1..255 } ?: return production
        val key = LicenseCrypto.canonicalBase64(testConfig.substringAfter(':', ""))
            ?.let(LicenseCrypto::publicKey) ?: return production
        return if (id in production) production else production + (id to key)
    }

    /** `<key id>:<base64 SPKI>` entries joined with `;`, as the build writes them. */
    internal fun parse(entries: String): Map<Int, PublicKey> = entries.split(';').filter(String::isNotEmpty).associate { entry ->
        val id = entry.substringBefore(':').toInt()
        id to checkNotNull(LicenseCrypto.canonicalBase64(entry.substringAfter(':'))?.let(LicenseCrypto::publicKey)) {
            "Invalid production license key $id"
        }
    }
}

internal data class KeptLicense(val code: String, val license: String, val remaining: Int)

internal interface LicenseStore {
    fun read(): KeptLicense?
    fun write(license: KeptLicense)
}

private class AndroidLicenseStore(context: Context) : LicenseStore {
    private val file by lazy { AtomicFile(File(context.noBackupFilesDir, "license.json")) }

    override fun read(): KeptLicense? {
        val bytes = file.readPrivateBytes(1024) ?: return null
        val json = LicenseHttpResponse(200, bytes.toString(Charsets.UTF_8)).json() ?: return null
        val code = (json.opt("code") as? String)?.let(PurchaseCode::normalize) ?: return null
        val license = json.opt("license") as? String ?: return null
        val remaining = (json.opt("remaining") as? Int)?.takeIf { it in 0..5 } ?: return null
        return KeptLicense(code, license, remaining)
    }

    override fun write(license: KeptLicense) {
        val bytes = JSONObject().put("code", license.code).put("license", license.license)
            .put("remaining", license.remaining).toString().toByteArray(Charsets.UTF_8)
        file.writePrivateBytes(bytes)
        // AtomicFile reports some replacement failures through the file system, not an exception.
        if (read() != license) throw IOException("License write did not persist")
    }
}

internal fun AtomicFile.readPrivateBytes(maxBytes: Int): ByteArray? {
    val input = try {
        openRead()
    } catch (failure: FileNotFoundException) {
        // FileInputStream also throws this for denied access. AtomicFile may have a legacy backup.
        if (!Files.notExists(baseFile.toPath()) || !Files.notExists(File(baseFile.path + ".bak").toPath())) {
            throw failure
        }
        return null
    }
    return input.use {
        val buffer = ByteArray(4096)
        val output = ByteArrayOutputStream()
        while (true) {
            val count = it.read(buffer)
            if (count < 0) break
            if (count > maxBytes - output.size()) return null
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
}

internal fun AtomicFile.writePrivateBytes(bytes: ByteArray) {
    val stream = startWrite()
    try {
        stream.write(bytes)
        stream.fd.sync()
    } catch (failure: IOException) {
        failWrite(stream)
        throw failure
    }
    finishWrite(stream)
}
