package com.snapdock.dynamic.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppRegistryEngine {

    suspend fun fetchLaunchableApps(context: Context): List<AppModel> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }

            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }

            val selfPackage = context.packageName
            val seenPackages = HashSet<String>()

            resolveInfos
                .asSequence()
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == selfPackage || !seenPackages.add(pkg)) {
                        return@mapNotNull null
                    }
                    val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                        ?: pkg
                    val icon = info.loadIcon(pm)
                    AppModel(
                        appName = label,
                        packageName = pkg,
                        appIcon = icon
                    )
                }
                .sortedBy { it.appName.lowercase() }
                .toList()
        }
}
