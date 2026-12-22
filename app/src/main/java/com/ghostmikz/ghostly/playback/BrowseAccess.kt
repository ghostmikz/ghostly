@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package com.ghostmikz.ghostly.playback

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/**
 * Who may browse the library through the player service. Any app may connect for play, pause and
 * skip, but only Ghostly, the system and Android Auto may look through the songs; otherwise an app
 * without the music permission could read the library through Ghostly.
 */
internal object BrowseAccess {
    /** See [isGenuine] for why the name alone isn't enough. */
    private val CAR_APPS = setOf("com.google.android.projection.gearhead")

    private const val PLAY_STORE = "com.android.vending"

    fun mayBrowse(context: Context, controller: MediaSession.ControllerInfo): Boolean = decide(
        ownPackage = context.packageName,
        packageName = controller.packageName,
        trusted = controller.isTrusted,
        // Older Android doesn't always say who a controller is, but the app's user id can still confirm the
        // name.
        nameVerified = controller.isPackageNameVerified || ownsUid(context, controller.packageName, controller.uid),
        systemApp = { isSystemApp(context, it) },
        genuine = { isGenuine(context, it) },
    )

    /** [mayBrowse] without Android, for the tests. */
    internal fun decide(
        ownPackage: String,
        packageName: String,
        trusted: Boolean,
        nameVerified: Boolean,
        systemApp: (String) -> Boolean,
        genuine: (String) -> Boolean,
    ): Boolean = when {
        trusted -> true
        !nameVerified -> false
        packageName == ownPackage -> true
        systemApp(packageName) -> true
        packageName in CAR_APPS -> genuine(packageName)
        else -> false
    }

    private fun ownsUid(context: Context, packageName: String, uid: Int): Boolean = uid >= 0 &&
        runCatching { context.packageManager.getPackagesForUid(uid)?.contains(packageName) == true }.getOrDefault(
            false,
        )

    private fun isSystemApp(context: Context, packageName: String): Boolean = runCatching {
        val flags = context.packageManager.getApplicationInfo(packageName, 0).flags
        flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }.getOrDefault(false)

    /**
     * Any app can take a package name if it is installed first, so a car app that didn't come with the
     * phone has to come from the Play Store.
     */
    private fun isGenuine(context: Context, packageName: String): Boolean = runCatching {
        val packageManager = context.packageManager
        val installer = if (Build.VERSION.SDK_INT >= 30) {
            packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstallerPackageName(packageName)
        }
        installer == PLAY_STORE
    }.getOrDefault(false)
}
