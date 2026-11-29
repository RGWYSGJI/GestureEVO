package io.github.lumiagg.gestureevo.sideappindex

import android.os.Build
import android.view.MotionEvent
import android.view.WindowManager
import androidx.core.view.doOnPreDraw
import io.github.lumiagg.gestureevo.db.APPModel
import io.github.lumiagg.gestureevo.db.getAPPDao
import io.github.lumiagg.gestureevo.db.getHiddenSearchResultDao
import io.github.lumiagg.gestureevo.floating.BaseFloatingWindow
import io.github.lumiagg.gestureevo.gesture.GestureService
import io.github.lumiagg.gestureevo.gesture.TriggerSide
import io.github.lumiagg.gestureevo.gesture.config.GestureActionType
import io.github.lumiagg.gestureevo.utils.ActionProxy
import io.github.lumiagg.gestureevo.utils.Rom
import io.github.lumiagg.gestureevo.utils.app.AShell
import io.github.lumiagg.gestureevo.utils.app.AShizuku
import io.github.lumiagg.gestureevo.utils.ScreenTouch
import io.github.lumiagg.gestureevo.utils.ioResult
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import io.github.lumiagg.gestureevo.utils.uriBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class SideAppIndexFloating(private val service: GestureService) :
    BaseFloatingWindow(service, service, "SideAppIndex") {
    private var panel: SideAppIndexView? = null
    private val exit = SideAppIndexExit<SideAppIndexView>()
    private var sessionJob: Job? = null
    private val originOs = Rom.isOriginOS()
    private var backgroundBlurRadius = 0

    fun show(side: String, touch: ScreenTouch?, anchorY: Float? = null) {
        hide()
        val job = Job(service.coroutineContext[Job])
        sessionJob = job
        val scope = CoroutineScope(service.coroutineContext + job)
        val view = SideAppIndexView(
            service, side == TriggerSide.LEFT, touch?.y ?: anchorY, scope,
            onOpen = { app, freeform -> openApp(app, side, freeform) },
            onDismiss = { dismiss() },
        )
        panel = view
        val params = WindowManager.LayoutParams().apply {
            configureAccessibilityOverlay(
                flags = WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                title = "GestureEVO:SideAppIndex",
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
        }
        if (!attachViewSafely(view, params, onAttached = {
                view.requestFocus()
                view.doOnPreDraw { if (panel === view) view.playEnter() }
            })
        ) {
            hide()
            return
        }
        observeAppearance(scope, view, params)
        scope.launch(Dispatchers.Main.immediate) {
            val reverseLetters = service.settingsStore.readKey(KEY_SIDE_APP_INDEX_REVERSE_LETTERS, false)
            val dismissOnRelease = service.settingsStore.readKey(KEY_SIDE_APP_INDEX_DISMISS_ON_RELEASE, false)
            val haptics = service.settingsStore.readKey(KEY_SIDE_APP_INDEX_HAPTICS, true)
            val apps = ioResult { loadAppsBySection() }
            if (panel === view) {
                view.dismissOnUntouchedRelease = dismissOnRelease
                view.hapticsEnabled = haptics
                touch?.let(view::beginTracking)
                view.showApps(apps, reverseLetters)
            }
        }
    }

    private fun observeAppearance(
        scope: CoroutineScope,
        view: SideAppIndexView,
        params: WindowManager.LayoutParams,
    ) = scope.launch(Dispatchers.Main.immediate) {
        service.settingsStore.data.map { SideAppIndexAppearance.from(it) }.distinctUntilChanged()
            .collect { appearance ->
                val blurChanged = view.backgroundBlurEnabled != appearance.backgroundBlur
                view.applyAppearance(appearance)
                if (blurChanged) applyBackgroundBlur(view, params, appearance.backgroundBlur)
            }
    }

    private fun applyBackgroundBlur(
        view: SideAppIndexView,
        params: WindowManager.LayoutParams,
        enabled: Boolean,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val radius = if (enabled) 72 else 0
        if (!view.isAttachedToWindow || (originOs && !view.isLaidOut)) {
            view.doOnPreDraw {
                if (panel !== view || view.backgroundBlurEnabled != enabled) return@doOnPreDraw
                updateBackgroundBlurRadius(view, params, radius)
            }
            return
        }
        updateBackgroundBlurRadius(view, params, radius)
    }

    private fun updateBackgroundBlurRadius(view: SideAppIndexView, params: WindowManager.LayoutParams, radius: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || backgroundBlurRadius == radius) return
        backgroundBlurRadius = radius
        applyOverlayBlur(view, params, radius, originOs, fallbackToWindow = true)
    }

    private suspend fun loadAppsBySection(): Map<Char, List<APPModel>> {
        val hiddenAppKeys: Set<String> = runCatching {
            getHiddenSearchResultDao().getKeys()
                .asSequence()
                .filter { it.startsWith("app:") }
                .toHashSet()
        }.getOrElse { emptySet() }

        return getAPPDao().getAll(APPModel.FLAG_LAUNCHER)
            .asSequence()
            .filterNot { it.isRemove || it.pkgName.isBlank() }
            .filterNot { "app:${it.userId}:${it.pkgName}" in hiddenAppKeys }
            .distinctBy { it.pkgName to it.userId }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { app: APPModel -> app.pinyinFK }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                .thenBy { it.pkgName }
                .thenBy { it.userId })
            .groupBy { appIndexLetter(it.name, it.pinyinFK) }
    }

    private fun openApp(app: APPModel, side: String, freeform: Boolean) {
        dismiss {
            service.launch {
                if (launchWithShizuku(app, freeform)) return@launch

                val link = uriBuilder(GestureActionType.OPEN_APP)
                    .appendQueryParameter("pkg", app.pkgName)
                    .appendQueryParameter("userId", app.userId.toString())
                    .appendQueryParameter("freeform", freeform.toString())
                    .build()
                ActionProxy(service, link.toString()).execute(side = side)
            }
        }
    }

    /**
     * The side panel is an accessibility overlay, so the app has no visible activity and
     * Android blocks its background activity launch. Launching through Shizuku (shell UID)
     * bypasses that restriction; freeform mode is passed to the shell `am start` command.
     */
    private suspend fun launchWithShizuku(app: APPModel, freeform: Boolean): Boolean {
        if (!AShizuku.checkPermission(service)) return false
        if (!AShizuku.ensureAppEnabledIfFrozen(app.pkgName, service)) return false

        val userArgument = if (app.userId > 0) " --user ${app.userId}" else ""
        val windowingArgument = if (freeform) " --windowingMode 5" else ""
        val command = "am start$userArgument$windowingArgument " +
            "-W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p '${app.pkgName}'"
        val (success, output) = AShell.doCmd(service, command)
        return success &&
            !output.contains("Error:") &&
            !output.contains("Exception") &&
            !output.contains("Permission Denial")
    }

    fun handleForwardedTouch(event: MotionEvent) {
        panel?.handleTracking(event)
    }

    fun refreshTheme() {
        panel?.refreshTheme()
    }

    fun hide() {
        exit.cancel()?.let { detachViewSafely(it) }
        takeActivePanel()?.let { detachViewSafely(it) }
        backgroundBlurRadius = 0
    }

    private fun dismiss(onClosed: () -> Unit = {}) {
        val view = takeActivePanel() ?: return
        exit.begin(view, onClosed)
        val params = view.layoutParams as? WindowManager.LayoutParams
        val startRadius = backgroundBlurRadius
        view.playExit(onProgress = { remaining ->
            if (params != null) updateBackgroundBlurRadius(view, params, (startRadius * remaining).toInt())
        }) { finished ->
            val complete = exit.complete(view) ?: return@playExit
            backgroundBlurRadius = 0
            detachViewSafely(view)
            if (finished) complete()
        }
    }

    private fun takeActivePanel(): SideAppIndexView? {
        sessionJob?.cancel()
        sessionJob = null
        return panel.also { panel = null }
    }
}
