package io.github.lumiagg.gestureevo.pin

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.ui.ActionTextMenuItem
import io.github.lumiagg.gestureevo.ui.ActionTextMenuPopup
import io.github.lumiagg.gestureevo.utils.CurrentPackageProvider.resolveCurrentPackageName
import io.github.lumiagg.gestureevo.utils.ToastHelper
import io.github.lumiagg.gestureevo.utils.dp2px
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PinPoolShareController(
    private val activity: AppCompatActivity,
    private val rootView: View,
    private val cardBlurEnabled: () -> Boolean,
    private val backgroundBlurEnabled: () -> Boolean,
    private val imageUriProvider: (String) -> Uri?,
) {
    fun showPinActionsMenu(anchorView: View, item: PinPoolItem) {
        activity.lifecycleScope.launch(Dispatchers.Main) {
            val currentPackage = withContext(Dispatchers.IO) { resolveCurrentPackageName() }
            if (currentPackage.isNullOrEmpty()) {
                ToastHelper.showInUIThread(
                    activity,
                    activity.getString(R.string.pin_pool_share_no_recent_app)
                )
                return@launch
            }
            val shareActivities = withContext(Dispatchers.IO) {
                queryCurrentAppShareActivities(currentPackage, item)
            }
            showPinActionsPopup(anchorView, item, shareActivities)
        }
    }

    private fun queryCurrentAppShareActivities(
        currentPackage: String,
        item: PinPoolItem
    ): List<ShareActivityItem> {
        val type = if (item.type == PinType.TEXT) "text/plain" else "image/*"
        val intent = Intent(Intent.ACTION_SEND).apply { this.type = type }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
        return resolveInfos.mapNotNull { resolveInfo ->
            val info = resolveInfo.activityInfo ?: return@mapNotNull null
            if (info.packageName != currentPackage) return@mapNotNull null
            val label = resolveInfo.loadLabel(activity.packageManager)
                ?.takeIf { it.isNotBlank() }
                ?: runCatching { activity.packageManager.getApplicationLabel(info.applicationInfo) }
                    .getOrNull()
                ?: info.name
            ShareActivityItem(
                packageName = info.packageName,
                activityName = info.name,
                label = label,
                icon = runCatching { info.loadIcon(activity.packageManager) }.getOrNull()
            )
        }.sortedBy { it.label.toString() }
    }

    private fun showPinActionsPopup(
        anchorView: View,
        item: PinPoolItem,
        shareActivities: List<ShareActivityItem>
    ) {
        val shareFallback = ContextCompat.getDrawable(activity, R.drawable.ic_baseline_share_24)
        val actions = buildList {
            shareActivities.forEach { target ->
                add(
                    ActionTextMenuItem(
                        label = target.label,
                        icon = target.icon ?: shareFallback
                    ) {
                        shareToCurrentAppActivity(target, item)
                    }
                )
            }
        }
        ActionTextMenuPopup(
            activity,
            rootView,
            minWidth = 180.dp2px.toInt(),
            cardBlurEnabled = cardBlurEnabled(),
            backgroundBlurEnabled = backgroundBlurEnabled(),
        ).show(anchorView, actions)
    }

    private fun shareToCurrentAppActivity(target: ShareActivityItem, item: PinPoolItem) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            component = ComponentName(target.packageName, target.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        when (item.type) {
            PinType.TEXT -> {
                val content = item.text?.trim().orEmpty()
                if (content.isEmpty()) {
                    ToastHelper.showInUIThread(
                        activity,
                        activity.getString(R.string.pin_pool_text_not_found)
                    )
                    return
                }
                intent.type = "text/plain"
                intent.putExtra(Intent.EXTRA_TEXT, content)
            }

            PinType.IMAGE -> {
                val path = item.imagePath
                val imageUri = path?.let(imageUriProvider)
                if (imageUri == null) {
                    ToastHelper.showInUIThread(
                        activity,
                        activity.getString(R.string.pin_pool_share_missing_image)
                    )
                    return
                }
                intent.type = "image/*"
                intent.putExtra(Intent.EXTRA_STREAM, imageUri)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            ToastHelper.showInUIThread(activity, activity.getString(R.string.pin_pool_share_failed))
        }
    }
}

private data class ShareActivityItem(
    val packageName: String,
    val activityName: String,
    val label: CharSequence,
    val icon: android.graphics.drawable.Drawable?,
)
