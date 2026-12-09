package io.github.lumiagg.gestureevo.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import io.github.lumiagg.gestureevo.db.APPModel
import io.github.lumiagg.gestureevo.db.getAPPDao
import io.github.lumiagg.gestureevo.db.updateDB
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RecentAppsRecorder {
    fun getLauncherPackages(context: Context): List<String> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }

        return context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .distinct()
    }

    suspend fun isLauncherPackage(packageName: String?): Boolean = withContext(Dispatchers.IO) {
        if (packageName.isNullOrBlank()) return@withContext false
        val model = getAPPDao().findByPkg(pkg = packageName) ?: return@withContext false
        model.getState(APPModel.FLAG_HOME)
    }

    suspend fun initLauncherPackagesInDB(context: Context) = withContext(Dispatchers.IO) {
        val launcherPkgs = getLauncherPackages(context = context)
        launcherPkgs.forEach {
            getAPPDao().findByPkg(pkg = it)?.let { model ->
                model.setState(APPModel.FLAG_HOME, true)
                updateDB(model)
            }
        }
    }
}
