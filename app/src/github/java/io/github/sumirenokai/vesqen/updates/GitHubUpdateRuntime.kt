package io.github.sumirenokai.vesqen.updates

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.storage.StorageManager
import io.github.sumirenokai.vesqen.BuildConfig
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Returns the concrete type, so GitHub-only code reads `VesqenApplication.updateRuntime` without a
 * cast. Nullable like the Play build's factory, because shared code treats the runtime as optional.
 */
internal fun createUpdateRuntime(application: Application, scope: CoroutineScope, onCheckStarted: () -> Unit): GitHubUpdateRuntime? =
    GitHubUpdateRuntime(application, scope, onCheckStarted)

/** The GitHub flavor's update composition root. */
class GitHubUpdateRuntime(
    application: Application,
    scope: CoroutineScope,
    onCheckStarted: () -> Unit,
) : UpdateRuntime {
    internal val installer = AndroidUpdateInstaller(application)
    private val source = installationSource(application)
    private val directory = File(application.noBackupFilesDir, "updates")
    private val engine = GitHubAppUpdater(scope = CoroutineScope(scope.coroutineContext + Dispatchers.IO),
        preferences = AndroidUpdatePreferences(application, source.first == UpdateInstallationSource.DIRECT),
        transport = HttpsUpdateTransport(allocatableBytes = { path ->
            val storage = application.getSystemService(StorageManager::class.java)
            storage.getAllocatableBytes(storage.getUuidForPath(path))
        }), installer = installer, installed = installer.installedIdentity(),
        androidApi = Build.VERSION.SDK_INT, directory = directory,
        endpoint = BuildConfig.UPDATE_MANIFEST_BASE_URL + defaultUpdateChannel(BuildConfig.VERSION_NAME).name.lowercase() + ".json",
        channel = defaultUpdateChannel(BuildConfig.VERSION_NAME), source = source.first, installerPackage = source.second,
        onCheckStarted = onCheckStarted)
    override val updater: AppUpdater get() = engine

    override fun onForeground(usageRequestExpected: Boolean) {
        endStaleInstallation()
        engine.onForeground(usageRequestExpected)
    }
    override fun acceptUsageResponse(manifest: String) = engine.acceptUsageResponse(manifest)
    override fun checkWithoutUsageResponse() = engine.onForeground(usageRequestExpected = false)
    /** The system install result arrived but could not be recorded (storage or a damaged record). */
    internal fun reportInstallFailure(reason: UpdateFailure) = engine.initializationFailure(reason)

    init {
        installer.onResult = engine::installationResult
        try {
            installer.savedRelease()?.let { release ->
                when {
                    installer.staleSession() -> installer.finish(UpdateFailure.INSTALL_CANCELLED)
                    installer.activeSession() -> engine.restoreInstallation(release)
                    else -> installer.finish(if (installer.installedIdentity().versionCode >= release.versionCode) null
                        else UpdateFailure.INSTALL_FAILED)
                }
            }
        } catch (failure: UpdateOperationException) { engine.initializationFailure(failure.reason) }
    }

    /** A confirmation closed without a decision leaves "Installing" with nothing to press; end it so Retry works. */
    private fun endStaleInstallation() {
        try {
            if (installer.savedRelease() != null && installer.staleSession()) installer.finish(UpdateFailure.INSTALL_CANCELLED)
        } catch (failure: UpdateOperationException) { engine.initializationFailure(failure.reason) }
    }
}

internal fun installationSource(context: Context): Pair<UpdateInstallationSource, String?> = try {
    val installer = if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        else { @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName) }
    classifyInstaller(installer, context.packageName) to installer
} catch (_: PackageManager.NameNotFoundException) { UpdateInstallationSource.DIRECT to null }
  catch (_: SecurityException) { UpdateInstallationSource.DIRECT to null }

internal fun classifyInstaller(installer: String?, ownPackage: String? = null): UpdateInstallationSource = when (installer) {
    ownPackage, null -> UpdateInstallationSource.DIRECT
    "com.android.vending" -> UpdateInstallationSource.GOOGLE_PLAY
    "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid",
    "dev.imranr.obtainium", "dev.imranr.obtainium.fdroid", "com.aurora.store" -> UpdateInstallationSource.OTHER_UPDATER
    // An installer can open an APK without taking responsibility for future updates.
    else -> UpdateInstallationSource.DIRECT
}

private class AndroidUpdatePreferences(context: Context, private val defaultAutomatic: Boolean) : UpdatePreferencesStore {
    private val preferences = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    override fun read() = UpdatePreferences(preferences.getBoolean("automatic", defaultAutomatic),
        preferences.getLong("skipped", -1).takeIf { it > 0 }, preferences.getLong("success", -1).takeIf { it >= 0 },
        preferences.getLong("attempt", -1).takeIf { it >= 0 })
    override fun write(value: UpdatePreferences) {
        if (!preferences.edit().putBoolean("automatic", value.automatic).putLong("skipped", value.skippedVersion ?: -1)
                .putLong("success", value.lastSuccess ?: -1).putLong("attempt", value.lastAutomaticAttempt ?: -1).commit())
            throw UpdateOperationException(UpdateFailure.STORAGE_UNAVAILABLE)
    }
}
