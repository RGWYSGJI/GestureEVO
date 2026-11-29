package io.github.lumiagg.gestureevo.gesture

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Log
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import io.github.lumiagg.gestureevo.db.getAPPDao
import io.github.lumiagg.gestureevo.gesture.EventBusManager.accessibilityActionEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.actionViewEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.freeTriggerEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.inspireEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.pinPoolEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.pointerEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.screenSearchEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.searchEventBus
import io.github.lumiagg.gestureevo.gesture.EventBusManager.sideAppIndexEventBus
import io.github.lumiagg.gestureevo.gesture.config.ActionConfig
import io.github.lumiagg.gestureevo.gesture.config.FreeTriggerConfig
import io.github.lumiagg.gestureevo.gesture.config.GestureActionItem
import io.github.lumiagg.gestureevo.gesture.config.GestureActionType
import io.github.lumiagg.gestureevo.gesture.ui.ActionView
import io.github.lumiagg.gestureevo.gesture.ui.GestureFluidAppearance
import io.github.lumiagg.gestureevo.gesture.ui.GesturePhase
import io.github.lumiagg.gestureevo.gesture.ui.GestureType
import io.github.lumiagg.gestureevo.gesture.ui.GestureTypeEvent
import io.github.lumiagg.gestureevo.gesture.ui.TriggerCallBack
import io.github.lumiagg.gestureevo.gesture.ui.TriggerView
import io.github.lumiagg.gestureevo.inspire.InspireFloating
import io.github.lumiagg.gestureevo.inspire.PictureFloating
import io.github.lumiagg.gestureevo.pointer.radar.LinkRadarOverlay
import io.github.lumiagg.gestureevo.pointer.radar.PointerLinkCapture
import io.github.lumiagg.gestureevo.pin.PinPoolFloating
import io.github.lumiagg.gestureevo.pointer.PointerFloating
import io.github.lumiagg.gestureevo.screen_search.ScreenSearchFloating
import io.github.lumiagg.gestureevo.search.AutomatePerformer
import io.github.lumiagg.gestureevo.settings.ActionViewSettingsActivity.Companion.KEY_DISABLE_ALL_WHEEL_VIBRATE
import io.github.lumiagg.gestureevo.settings.ActionViewSettingsActivity.Companion.KEY_MAIN_SHOW_VIBRATE
import io.github.lumiagg.gestureevo.pointer.radar.LinkRadarPreferences
import io.github.lumiagg.gestureevo.sideappindex.SideAppIndexFloating
import io.github.lumiagg.gestureevo.sideappindex.sideAppIndexOpensImmediately
import io.github.lumiagg.gestureevo.utils.ActionProxy
import io.github.lumiagg.gestureevo.utils.ScreenTouch
import io.github.lumiagg.gestureevo.utils.endsTouchStream
import io.github.lumiagg.gestureevo.utils.CurrentPackageProvider
import io.github.lumiagg.gestureevo.utils.RecentAppsRecorder
import io.github.lumiagg.gestureevo.utils.VibratorUtils
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class GestureManager(
    private val gestureService: GestureService, private val lifecycleScope: CoroutineScope
) {
    enum class InteractionMode {
        NORMAL,
        POINTER_DRAG_SELECT,
        INSPIRE_SELECT
    }

    private val context = gestureService.applicationContext
    private val sideAppIndex = lazy { SideAppIndexFloating(gestureService) }
    private data class TriggerTouch(
        val view: TriggerView,
        val downTime: Long,
        val side: String,
        val point: ScreenTouch,
    ) {
        fun matches(source: TriggerView, event: MotionEvent): Boolean =
            view === source && downTime == event.downTime
    }
    private var triggerTouch: TriggerTouch? = null
    private var sideIndexTouch: TriggerTouch? = null
    private var wheelOpenedSideIndex = false
    private val actionViewFloatingLazy = lazy {
        GestureMainFloating(
            gestureService,
            GestureMainFloating.SideAppIndexHandoff(::openSideAppIndexFromWheel) {
                sideAppIndex.value.handleForwardedTouch(it)
            },
        )
    }
    private val actionViewFloating: GestureMainFloating
        get() = actionViewFloatingLazy.value
    private val freeTriggerFloating =
        FreeTriggerFloating(gestureService, initTriggerTouchProxyCallBack())
    private val gestureFeedbackFloatingLazy = lazy { GestureFeedbackFloating(gestureService) }
    private val gestureFeedbackFloating: GestureFeedbackFloating
        get() = gestureFeedbackFloatingLazy.value
    private val inspireFloatingLazy = lazy { InspireFloating(gestureService) }
    private val inspireFloating: InspireFloating
        get() = inspireFloatingLazy.value
    private val pointerFloatingLazy = lazy { PointerFloating(gestureService) }
    private val pointerFloating: PointerFloating
        get() = pointerFloatingLazy.value
    private val pointerLinks = PointerLinkCapture(gestureService, lifecycleScope)
    private val screenSearchFloatingLazy = lazy { ScreenSearchFloating(gestureService) }
    private val screenSearchFloating: ScreenSearchFloating
        get() = screenSearchFloatingLazy.value
    private val linkRadarFloatingLazy = lazy {
        LinkRadarOverlay(
            gestureService,
            pointerStateProvider = {
                // The radar yields throughout drag selection.
                if (pointerFloatingLazy.isInitialized() && !pointerFloating.isPointerDragMode) {
                    pointerFloating.currentPointerSnapshot()
                } else null
            },
            triggerSideProvider = {
                if (pointerFloatingLazy.isInitialized()) pointerFloating.triggerSide else null
            },
            captureLinks = { pointerLinks.get() },
        )
    }
    private val linkRadarFloating: LinkRadarOverlay
        get() = linkRadarFloatingLazy.value
    private val automatePerformer = AutomatePerformer(gestureService)
    private var lastConfig: Configuration = Configuration(context.resources.configuration)

    @Volatile
    private var interactionMode: InteractionMode = InteractionMode.NORMAL

    init {
        actionViewFloating.preload()
        initSharedFlow()
        lifecycleScope.launch {
            GestureFluidAppearance.refresh(context)
        }
    }

    private fun initSharedFlow() {
        // Wheel / Gesture action view
        lifecycleScope.launch(Dispatchers.Main) {
            actionViewEventBus.collect {
                if (!it.show && !actionViewFloatingLazy.isInitialized()) return@collect
                with(actionViewFloating) {
                    it.workMode?.let {
                        actionView.workMode = it
                    }
                    if (it.show) {
                        val mainItemListTag =
                            it.mainItemListTag ?: actionView.state.itemsTag
                        if (it.triggerConfig != null && it.workMode == ActionView.WorkMode.ACTIVE) {
                            showActionView(mainItemListTag, it.triggerConfig, it.isMirror)
                        } else {
                            showConfigActionView(
                                tag = mainItemListTag,
                                triggerConfig = it.triggerConfig,
                                isMirror = it.isMirror,
                                subItemListTag = if (it.workMode == ActionView.WorkMode.CONFIG_SUB) {
                                    it.subItemListTag
                                } else {
                                    null
                                },
                            )
                        }
                    } else {
                        actionView.hide(true)
                    }
                }
            }
        }
        // Free trigger gesture
        lifecycleScope.launch(Dispatchers.Main) {
            freeTriggerEventBus.collect {
                Log.d(TAG, "initSharedFlow: $it")
                it.reloadWheelTag?.let { tag ->
                    if (actionViewFloatingLazy.isInitialized() && actionViewFloating.actionView.state.itemsTag == tag) {
                        actionViewFloating.reloadItemData(tag, force = true)
                    }
                }
                freeTriggerFloating.reloadTriggers()
                if (it.isEnable != null) {
                    if (it.isEnable) {
                        freeTriggerFloating.resetAllTriggerEnable()
                    } else {
                        freeTriggerFloating.disableAllTrigger()
                    }
                }
                if (it.configTrigger != null) {
                    freeTriggerFloating.exitToConfigMode()
                    freeTriggerFloating.enterToConfigMode(it.configTrigger, it.isConfig)
                } else if (it.isConfig) {
                    freeTriggerFloating.enterToConfigMode()
                } else {
                    freeTriggerFloating.exitToConfigMode()
                }
            }
        }
        // Accessibility event
        lifecycleScope.launch(Dispatchers.Main) {
            accessibilityActionEventBus.collect {
                gestureService.performGlobalAction(it.action)
            }
        }
        // Text grab / Inspire
        lifecycleScope.launch(Dispatchers.Main) {
            inspireEventBus.collect {
                Log.d(TAG, "inspireEventBus: ${it.rect}")
                when {
                    it.image != null -> PictureFloating.build(
                        gestureService,
                        it.image,
                        side = it.side
                    )

                    it.text != null -> PictureFloating.build(
                        gestureService,
                        it.text,
                        side = it.side
                    )

                    else -> {
                        if (it.rect != null) {
                            if (it.reSelect == true) {
                                inspireFloating.showByReselect(
                                    rect = it.rect,
                                    forceImageTextSelection = it.forceImageTextSelection,
                                    side = it.side
                                )
                            } else {
                                inspireFloating.show(
                                    rect = it.rect,
                                    forceImageTextSelection = it.forceImageTextSelection,
                                    side = it.side
                                )
                            }
                        } else if (it.fullscreen) {
                            inspireFloating.showFullscreen(
                                forceImageTextSelection = it.forceImageTextSelection,
                                side = it.side
                            )
                        } else {
                            inspireFloating.show(
                                forceImageTextSelection = it.forceImageTextSelection,
                                side = it.side
                            )
                        }
                    }
                }
            }
        }
        // Pointer
        lifecycleScope.launch(Dispatchers.Main) {
            pointerEventBus.collect {
                if (it.enable || pointerFloatingLazy.isInitialized()) {
                    pointerFloating.onPointerHidden = {
                        pointerLinks.stop()
                        if (linkRadarFloatingLazy.isInitialized()) linkRadarFloating.stopSession()
                    }
                    pointerFloating.onPointerPositionChanged = { snapshot ->
                        if (linkRadarFloatingLazy.isInitialized()) linkRadarFloating.onPointerPositionChanged(snapshot)
                    }
                    pointerFloating.onPointerLinkTargeted = {
                        linkRadarFloatingLazy.isInitialized() && linkRadarFloating.hasTarget()
                    }
                    pointerFloating.onPointerTapInterceptor = {
                        linkRadarFloatingLazy.isInitialized() &&
                            linkRadarFloating.onPointerTapRequested()
                    }
                    pointerFloating.needShowTouchView = it.needShowTouchView
                    if (it.enable && it.side != null) {
                        pointerFloating.triggerSide = it.side
                    }
                    if (it.enable && it.mouseMode) {
                        pointerFloating.enterMouseModeFromAction()
                    } else {
                        pointerFloating.enable = it.enable
                    }
                }
                // 链接雷达跟随普通指针会话；触摸板模式不需要链接拾取。
                if (it.enable && !it.mouseMode && pointerFloating.enable) {
                    pointerLinks.start()
                    val radarEnabled = context.settingsStore.readKey(
                        LinkRadarPreferences.KEY_ENABLED,
                        LinkRadarPreferences.DEFAULT_ENABLED
                    )
                    if (radarEnabled) {
                        linkRadarFloating.startSession()
                    } else if (linkRadarFloatingLazy.isInitialized()) {
                        linkRadarFloating.stopSession()
                    }
                } else {
                    pointerLinks.stop()
                    if (linkRadarFloatingLazy.isInitialized()) {
                        linkRadarFloating.stopSession()
                    }
                }
            }
        }
        // Search
        lifecycleScope.launch(Dispatchers.Default) {
            searchEventBus.collect {
                automatePerformer.startInjection(it.task)
            }
        }
        // Pin pool
        lifecycleScope.launch(Dispatchers.Main) {
            pinPoolEventBus.collect {
                if (it.show) {
                    PinPoolFloating.start(gestureService, side = it.side)
                } else {
                    PinPoolFloating.finishIfShowing()
                }
            }
        }
        // Screen search
        lifecycleScope.launch(Dispatchers.Main) {
            screenSearchEventBus.collect {
                if (it.show) {
                    screenSearchFloating.show()
                } else if (screenSearchFloatingLazy.isInitialized()) {
                    screenSearchFloating.hide()
                }
            }
        }
        // Side app index
        lifecycleScope.launch(Dispatchers.Main) {
            sideAppIndexEventBus.collect { side ->
                if (isTriggerActionAllowed()) openSideAppIndex(side, null)
            }
        }
        // Foreground app
        lifecycleScope.launch(Dispatchers.IO) {
            CurrentPackageProvider.currentPackageFlow.collect { foregroundPackage ->
                val packageName = foregroundPackage ?: return@collect
                Log.d(TAG, "Foreground application changed")
                freeTriggerFloating.checkTriggerPackage(packageName)
                if (packageName == context.packageName) return@collect
                val model = getAPPDao().findByPkg(pkg = packageName) ?: return@collect
                RecentAppsRecorder.recordApp(context, model)
            }
        }
    }

    private fun initTriggerTouchProxyCallBack(): TriggerCallBack =
        object : TriggerCallBack {
            private var actionExecuted = false

            suspend fun gestureIsEnable(
                gestureTypeEvent: GestureTypeEvent,
                triggerConfig: FreeTriggerConfig,
                currentActionType: GestureActionType
            ): Boolean {
                if (currentActionType != GestureActionType.NONE) return true

                gestureTypeEvent.let {
                    val rdAction =
                        triggerConfig.getGestureAction(it.toActionKey(GesturePhase.RD))
                    if (rdAction?.firstStageAction != GestureActionType.NONE) {
                        return true
                    }

                    val backAction =
                        triggerConfig.getGestureAction(it.toActionKey(GesturePhase.BACK))
                    if (backAction?.firstStageAction != GestureActionType.NONE) {
                        return true
                    }
                }
                return false
            }

            fun executeAction(
                triggerView: TriggerView,
                gestureType: GestureTypeEvent,
                event: MotionEvent,
                action: GestureActionItem?,
            ) =
                lifecycleScope.launch {
                    if (!isTriggerActionAllowed()) {
                        return@launch
                    }
                    val triggerConfig = triggerView.triggerConfig
                    val actionType = action?.firstStageAction ?: GestureActionType.SHOW_ACTION_VIEW

                    context.settingsStore.readKey(KEY_MAIN_SHOW_VIBRATE, true)
                    val disableAllWheelVibrate =
                        context.settingsStore.readKey(KEY_DISABLE_ALL_WHEEL_VIBRATE, false)
                    val isShowActionView = actionType == GestureActionType.SHOW_ACTION_VIEW
                    val allowTriggerVibration = if (isShowActionView) {
                        false
                    } else {
                        !disableAllWheelVibrate
                    }
                    if (gestureType.type != GestureType.TOUCH &&
                        gestureType.phase == GesturePhase.TD &&
                        gestureIsEnable(gestureType, triggerConfig, actionType) &&
                        allowTriggerVibration
                    ) {
                        VibratorUtils.vibrator(context, true)
                    }

                    when (actionType) {
                        GestureActionType.NONE -> Unit

                        GestureActionType.SHOW_ACTION_VIEW -> {
                            val tag = action?.firstStageUri?.getQueryParameter("actionItemsTag")
                                ?: ActionConfig.DEFAULT_TAG
                            val startPoint =
                                if (triggerConfig.getState(FreeTriggerConfig.FLAG_WHEEL_FOLLOW_TRIGGER_POINT)) {
                                    triggerView.getTouchPointOnScreen(event)
                                } else {
                                    triggerView.getViewCenterPoint()
                                }
                            actionViewFloating.showActionView(
                                tag,
                                startPoint.x,
                                startPoint.y,
                                triggerConfig,
                                triggerView.isMirror,
                                gestureType
                            )
                        }

                        GestureActionType.PAUSE_GESTURE -> {
                            ActionProxy(context, action?.firstStageLink ?: "")
                                .execute(sourceTriggerTag = triggerConfig.tag)
                        }

                        else -> {
                            ActionProxy(context, action?.firstStageLink ?: "")
                                .execute(triggerView.screenAnchor(event))
                        }
                    }
                }

            private fun forwardPointerTouchIfNeeded(
                gestureTypeEvent: GestureTypeEvent,
                event: MotionEvent
            ) {
                if (gestureTypeEvent.type == GestureType.TOUCH) {
                    pointerFloating.pointerManger.onTouchEvent(event)
                }
            }

            private fun handleTouchGesture(
                triggerView: TriggerView,
                gestureTypeEvent: GestureTypeEvent,
                currentDirection: GestureType,
                event: MotionEvent
            ) {
                if (pointerFloatingLazy.isInitialized() && pointerFloating.enable) {
                    if (pointerFloating.triggerSide == null) {
                        val sw = triggerView.resources.displayMetrics.widthPixels
                        pointerFloating.triggerSide = if (event.rawX < sw / 2f) TriggerSide.LEFT else TriggerSide.RIGHT
                    }
                }
                pointerFloating.pointerManger.onTouchEvent(event)
                if (actionViewFloatingLazy.isInitialized() &&
                    actionViewFloating.actionView.workMode == ActionView.WorkMode.ACTIVE
                ) {
                    wheelOpenedSideIndex = false
                    actionViewFloating.forwardTriggerTouch(event)
                    if (wheelOpenedSideIndex) {
                        actionExecuted = true
                        return
                    }
                }
                if (triggerView.triggerConfig.getState(FreeTriggerConfig.FLAG_FEEDBACK)) {
                    gestureFeedbackFloating.onTouchEvent(event, triggerView.triggerConfig)
                    gestureFeedbackFloating.updatePredictedActions(
                        triggerView.triggerConfig,
                        gestureTypeEvent,
                        currentDirection
                    )
                }
            }

            private fun handleActionGesture(
                triggerView: TriggerView,
                gestureTypeEvent: GestureTypeEvent,
                currentDirection: GestureType,
                event: MotionEvent
            ) {
                if (triggerView.triggerConfig.getState(FreeTriggerConfig.FLAG_FEEDBACK)) {
                    gestureFeedbackFloating.updatePredictedActions(
                        triggerView.triggerConfig,
                        gestureTypeEvent,
                        currentDirection
                    )
                }
                if (!actionExecuted) {
                    val action = triggerView.triggerConfig.getGestureAction(gestureTypeEvent.toActionKey())
                    // A disabled press phase must leave a configured release phase eligible.
                    actionExecuted = action?.firstStageAction != GestureActionType.NONE
                    if (action?.firstStageAction == GestureActionType.SIDE_APP_INDEX) {
                        val anchor = triggerView.screenAnchor()
                        val link = action.firstStageLink ?: return
                        if (sideAppIndexOpensImmediately(link)) {
                            val touch = triggerTouch
                                ?.takeIf { it.view === triggerView && event.actionMasked != MotionEvent.ACTION_UP }
                            openSideAppIndex(anchor.side(), touch, anchorY = event.rawY)
                            if (actionViewFloatingLazy.isInitialized()) actionViewFloating.hide()
                        } else {
                            lifecycleScope.launch { ActionProxy(context, link).execute(anchor) }
                        }
                        return
                    }
                    executeAction(triggerView, gestureTypeEvent, event, action)
                }
            }

            override fun onGesture(
                triggerView: TriggerView,
                gestureTypeEvent: GestureTypeEvent,
                currentDirection: GestureType,
                event: MotionEvent
            ) {
                val isRawTouch = gestureTypeEvent.type == GestureType.TOUCH
                if (isRawTouch && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    actionExecuted = false
                    if (sideIndexTouch?.view === triggerView) sideIndexTouch = null
                }
                if (sideIndexTouch?.view?.isAttachedToWindow == false) sideIndexTouch = null
                val owned = sideIndexTouch
                if (owned != null) {
                    if (isRawTouch) forwardSideIndexTouch(owned, triggerView, event)
                    return
                }
                if (isRawTouch) updateTriggerTouch(triggerView, event)
                if (!isTriggerActionAllowed()) {
                    forwardPointerTouchIfNeeded(gestureTypeEvent, event)
                    return
                }
                when (gestureTypeEvent.type) {
                    GestureType.TOUCH -> handleTouchGesture(
                        triggerView,
                        gestureTypeEvent,
                        currentDirection,
                        event
                    )

                    else -> handleActionGesture(
                        triggerView,
                        gestureTypeEvent,
                        currentDirection,
                        event
                    )
                }
            }

            private fun forwardSideIndexTouch(owned: TriggerTouch, view: TriggerView, event: MotionEvent) {
                if (!owned.matches(view, event)) return
                actionExecuted = true
                sideAppIndex.value.handleForwardedTouch(event)
                if (event.endsTouchStream) {
                    sideIndexTouch = null
                    triggerTouch = null
                }
            }
        }

    private fun updateTriggerTouch(view: TriggerView, event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            triggerTouch = TriggerTouch(
                view, event.downTime, view.screenAnchor().side(),
                ScreenTouch.from(event),
            )
            return
        }
        val touch = triggerTouch?.takeIf { it.matches(view, event) } ?: return
        triggerTouch = touch.point.update(event)?.let { touch.copy(point = it) }
    }

    private fun openSideAppIndex(
        side: String,
        touch: TriggerTouch?,
        nativeTouch: ScreenTouch? = null,
        anchorY: Float? = null,
    ) {
        sideIndexTouch = touch
        if (gestureFeedbackFloatingLazy.isInitialized()) gestureFeedbackFloating.forceHide()
        sideAppIndex.value.show(touch?.side ?: side, touch?.point ?: nativeTouch, anchorY)
    }

    private fun openSideAppIndexFromWheel(anchor: TriggerSide.Point, isUp: Boolean, nativeTouch: ScreenTouch?) {
        wheelOpenedSideIndex = true
        val touch = triggerTouch.takeIf { !isUp && nativeTouch == null }
        openSideAppIndex(anchor.side(), touch, nativeTouch, anchor.y)
    }

    private fun hideSideAppIndex() {
        sideIndexTouch = null
        if (sideAppIndex.isInitialized()) sideAppIndex.value.hide()
        if (actionViewFloatingLazy.isInitialized()) actionViewFloating.actionView.cancelNativeTouchHandoff()
    }

    private inline fun <T> Lazy<T>.ifInitialized(block: (T) -> Unit) {
        if (isInitialized()) block(value)
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        val diff = lastConfig.diff(newConfig)
        val nightChanged =
            (lastConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
                (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK)
        val orientationChanged =
            (diff and (ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE)) != 0 ||
                    lastConfig.orientation != newConfig.orientation
        lastConfig = Configuration(newConfig)

        if (orientationChanged) {
            hideSideAppIndex()
            cancelPointerLinkInteraction()
            Log.d(TAG, "Screen orientation changed")
            PictureFloating.onOrientationChanged()
            lifecycleScope.launch {
                freeTriggerFloating.reloadTriggers()
                delay(100)
                freeTriggerFloating.checkTriggerOrientation(newConfig.orientation)
            }
        }
        if (nightChanged) {
            Log.d(TAG, "UI mode changed")
            refreshOverlayThemes()
        }
    }

    fun refreshOverlayThemes() {
        if (sideAppIndex.isInitialized()) sideAppIndex.value.refreshTheme()
        actionViewFloatingLazy.ifInitialized { it.refreshTheme() }
        inspireFloatingLazy.ifInitialized { it.refreshTheme() }
        screenSearchFloatingLazy.ifInitialized { it.refreshTheme() }
        pointerFloatingLazy.ifInitialized { it.refreshTheme() }
        gestureFeedbackFloatingLazy.ifInitialized { it.refreshTheme() }
        linkRadarFloatingLazy.ifInitialized { it.refreshTheme() }
        PictureFloating.refreshAllThemes()
    }

    fun onWindowStateChanged(event: AccessibilityEvent) {
        inspireFloatingLazy.ifInitialized { it.onWindowEvent(event) }
        if (pointerLinks.active && (
                event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
                    (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                        event.packageName?.toString() != gestureService.packageName)
            )) {
            pointerLinks.invalidate()
            // Old screen coordinates must not consume a release after the page moves.
            linkRadarFloatingLazy.ifInitialized { it.stopSession() }
        }
        if (!automatePerformer.isTaskActive()) return
        val trustedWindowContext = CurrentPackageProvider.getTrustedWindowContext(event) ?: return
        val (packageName, className) = trustedWindowContext

        // Prevent missed detections
        automatePerformer.checkAndInject(
            currentPackage = packageName,
            currentActivity = className
        )
    }

    fun onAccessibilityInterrupted() {
        hideSideAppIndex()
        cancelPointerLinkInteraction()
        inspireFloatingLazy.ifInitialized { it.cancelLinkRadar() }
    }

    fun cancelPointerLinkInteraction() {
        pointerLinks.invalidate()
        linkRadarFloatingLazy.ifInitialized { it.stopSession() }
    }

    fun inactiveAllFloating() = lifecycleScope.launch(Dispatchers.Main) {
        Log.d(TAG, "inactiveAllFloating: ")
        freeTriggerFloating.disableAllTrigger()
        hideSideAppIndex()
        actionViewFloatingLazy.ifInitialized { it.hide() }
        inspireFloatingLazy.ifInitialized { it.hide() }
        pointerFloatingLazy.ifInitialized { it.hide() }
        screenSearchFloatingLazy.ifInitialized { it.hide() }
        linkRadarFloatingLazy.ifInitialized { it.stopSession() }
    }

    fun activeSomeFloating() = lifecycleScope.launch(Dispatchers.Main) {
        Log.d(TAG, "activeSomeFloating: ")
        freeTriggerFloating.resetAllTriggerEnable()
    }

    fun inactiveTriggerFloating() = lifecycleScope.launch(Dispatchers.Main) {
        freeTriggerFloating.disableAllTrigger()
    }

    fun activeTriggerFloating() = lifecycleScope.launch(Dispatchers.Main) {
        freeTriggerFloating.resetAllTriggerEnable()
    }

    fun setActionViewTouchEnabled(enabled: Boolean) {
        actionViewFloatingLazy.ifInitialized { it.setTouchEnabled(enabled) }
    }

    fun setInteractionMode(mode: InteractionMode) {
        interactionMode = mode
        if (mode != InteractionMode.NORMAL && gestureFeedbackFloatingLazy.isInitialized()) {
            gestureFeedbackFloating.forceHide()
        }
    }

    fun destroy() {
        hideSideAppIndex()
        pointerLinks.stop()
        interactionMode = InteractionMode.NORMAL
        freeTriggerFloating.destroy()
        actionViewFloatingLazy.ifInitialized { it.destroy() }
        gestureFeedbackFloatingLazy.ifInitialized { it.destroy() }
        inspireFloatingLazy.ifInitialized { it.destroy() }
        pointerFloatingLazy.ifInitialized { it.destroy() }
        screenSearchFloatingLazy.ifInitialized { it.destroy() }
        linkRadarFloatingLazy.ifInitialized { it.destroy() }
        PictureFloating.destroyAll()
        PinPoolFloating.finishIfShowing()
    }

    private fun isTriggerActionAllowed(): Boolean =
        interactionMode == InteractionMode.NORMAL

    companion object {
        const val TAG = "GestureManager"
        const val DEFAULT_PAUSE_GESTURE_SECONDS = 3
        const val MAX_PAUSE_GESTURE_SECONDS = 24 * 60 * 60
    }
}

private fun TriggerSide.Point.side(): String =
    if (x < width / 2f) TriggerSide.LEFT else TriggerSide.RIGHT

private fun TriggerView.screenAnchor(event: MotionEvent? = null): TriggerSide.Point {
    val displayMetrics = resources.displayMetrics
    val sw = displayMetrics.widthPixels
    val sh = displayMetrics.heightPixels
    return if (event != null) {
        TriggerSide.Point(event.rawX, sw, event.rawY, sh)
    } else {
        val center = getViewCenterPoint()
        TriggerSide.Point(center.x, sw, center.y, sh)
    }
}
