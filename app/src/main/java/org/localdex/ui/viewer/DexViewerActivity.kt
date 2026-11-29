package org.localdex.ui.viewer

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.localdex.core.scrcpy.input.InputEngine
import org.localdex.core.scrcpy.input.InputMode
import org.localdex.data.DisplayProfileRepository
import org.localdex.service.DexSessionService
import org.localdex.service.SessionState
import org.localdex.ui.foldable.DevicePosture
import org.localdex.ui.foldable.FoldablePostureTracker
import org.localdex.ui.foldable.FoldableState
import org.localdex.ui.theme.LocalDeXTheme

class DexViewerActivity : ComponentActivity(), SurfaceHolder.Callback {

    private lateinit var surfaceView: DexSurfaceView
    private lateinit var profileRepository: DisplayProfileRepository
    private var inputEngine: InputEngine? = null
    private var sessionService: DexSessionService? = null
    private var serviceBound = false
    private var surfaceReady = false
    private var attachedSurface: Surface? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            sessionService = (binder as? DexSessionService.LocalBinder)?.service
            attachViewerSurface()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            sessionService = null
            attachedSurface = null
            inputEngine = null
            finish()
        }
    }

    private val inputModeState = MutableStateFlow(InputMode.TRACKPAD)
    private val isPointerCapturedState = MutableStateFlow(false)
    private val imeHeightState = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        profileRepository = DisplayProfileRepository(this)
        lifecycleScope.launch {
            profileRepository.inputModeFlow.collect { savedMode ->
                inputModeState.value = savedMode
                inputEngine?.inputMode = savedMode
            }
        }
        lifecycleScope.launch {
            DexSessionService.sessionState.collect { state ->
                when (state) {
                    is SessionState.Running -> attachViewerSurface()
                    is SessionState.Idle, is SessionState.Error -> finish()
                    is SessionState.Starting -> Unit
                }
            }
        }

        // Keep screen on during DeX workstation use
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        // Root layout holding SurfaceView and Compose Overlay
        val rootLayout = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 1. Hardware-accelerated SurfaceView for zero-copy MediaCodec rendering
        surfaceView = DexSurfaceView(this).apply {
            onText = { inputEngine?.sendText(it) ?: false }
            onKey = { inputEngine?.onKeyEvent(it) ?: false }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            holder.addCallback(this@DexViewerActivity)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        rootLayout.addView(surfaceView)

        // 2. Compose overlay for draggable floating session pill
        val composeOverlay = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                val mode by inputModeState.collectAsState()
                val isCaptured by isPointerCapturedState.collectAsState()
                val imeHeight by imeHeightState.collectAsState()
                LocalDeXTheme {
                    SessionPillToolbar(
                        inputMode = mode,
                        isPointerCaptured = isCaptured,
                        imeBottomInset = imeHeight,
                        onToggleInputMode = {
                            val nextMode = if (mode == InputMode.TRACKPAD) InputMode.DIRECT_TOUCH else InputMode.TRACKPAD
                            inputModeState.value = nextMode
                            inputEngine?.inputMode = nextMode
                            lifecycleScope.launch {
                                profileRepository.saveInputMode(nextMode)
                            }
                        },
                        onTogglePointerCapture = {
                            if (surfaceView.hasPointerCapture()) {
                                surfaceView.releasePointerCapture()
                            } else {
                                surfaceView.requestPointerCapture()
                            }
                        },
                        onTriggerKeyboard = {
                            toggleSoftKeyboard()
                        },
                        onStopSession = {
                            stopSessionAndExit()
                        }
                    )
                }
            }
        }
        rootLayout.addView(composeOverlay)

        // Apply window insets listener to track soft keyboard height
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            imeHeightState.value = imeBottom
            insets
        }

        setContentView(rootLayout)

        // 3. System Back Navigation Forwarding: route Back key into DeX or release pointer lock
        onBackPressedDispatcher.addCallback(this) {
            if (surfaceView.hasPointerCapture()) {
                surfaceView.releasePointerCapture()
            } else {
                surfaceView.finishAndRestartInput()
                inputEngine?.sendBackGesture()
            }
        }

        // 4. Touch & Generic Motion Dispatch Interceptor (Supports S-Pen stylus, mouse, and gestures)
        surfaceView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) surfaceView.finishAndRestartInput()
            inputEngine?.onTouchEvent(
                event = event,
                viewWidth = surfaceView.width,
                viewHeight = surfaceView.height,
                isPointerCaptured = surfaceView.hasPointerCapture()
            ) ?: false
        }

        surfaceView.setOnGenericMotionListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) surfaceView.finishAndRestartInput()
            inputEngine?.onGenericMotionEvent(
                event = event,
                viewWidth = surfaceView.width,
                viewHeight = surfaceView.height,
                isPointerCaptured = surfaceView.hasPointerCapture()
            ) ?: false
        }

        surfaceView.setOnCapturedPointerListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) surfaceView.finishAndRestartInput()
            inputEngine?.handleHardwareMouseEvent(
                event = event,
                viewWidth = surfaceView.width,
                viewHeight = surfaceView.height,
                isPointerCaptured = true
            ) ?: false
        }

        // 5. Foldable Hinge & Posture Awareness: adjust layout for tabletop flex mode
        val postureTracker = FoldablePostureTracker(this)
        lifecycleScope.launch {
            postureTracker.postureFlow.collect { foldableState ->
                adjustLayoutForPosture(foldableState)
            }
        }
    }

    private fun adjustLayoutForPosture(state: FoldableState) {
        val hinge = state.hingeBounds
        val lp = surfaceView.layoutParams as? FrameLayout.LayoutParams ?: return
        if (state.posture == DevicePosture.TABLETOP && hinge != null && hinge.top > 0) {
            lp.height = hinge.top
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT
            surfaceView.layoutParams = lp
        } else {
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT
            surfaceView.layoutParams = lp
        }
    }

    private fun hideSystemBars() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onStart() {
        super.onStart()
        // The foreground service already owns the live session. A stale viewer
        // must not create a new, idle service just by binding to it.
        serviceBound = bindService(Intent(this, DexSessionService::class.java), serviceConnection, 0)
        if (!serviceBound) finish()
    }

    override fun onStop() {
        unbindSessionService()
        super.onStop()
    }

    override fun onDestroy() {
        unbindSessionService()
        super.onDestroy()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        attachViewerSurface()
    }

    private fun attachViewerSurface() {
        val service = sessionService ?: return
        if (!surfaceReady) return
        val surface = surfaceView.holder.surface
        if (!surface.isValid) return
        inputEngine = service.attachViewer(surface)?.also {
            it.inputMode = inputModeState.value
            attachedSurface = surface
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        val runningInfo = (DexSessionService.sessionState.value as? SessionState.Running)?.sessionInfo
        val profile = runningInfo?.profile ?: DexSessionService.activeProfile
        inputEngine?.updateDisplayDimensions(profile.width, profile.height)
        hideSystemBars()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        detachViewerSurface()
    }

    private fun detachViewerSurface() {
        surfaceView.finishAndRestartInput()
        attachedSurface?.let { sessionService?.detachViewer(it) }
        attachedSurface = null
        inputEngine = null
    }

    private fun unbindSessionService() {
        detachViewerSurface()
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
        }
        sessionService = null
    }

    // Back is excluded here and handled by the onBackPressedDispatcher callback above.
    @SuppressLint("GestureBackNavigation")
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_BACK) surfaceView.finishAndRestartInput()
        if (keyCode != KeyEvent.KEYCODE_BACK && inputEngine?.onKeyEvent(event) == true) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_BACK && inputEngine?.onKeyEvent(event) == true) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun toggleSoftKeyboard() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        val isImeVisible = ViewCompat.getRootWindowInsets(window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (isImeVisible) {
            surfaceView.finishAndRestartInput()
            windowInsetsController.hide(WindowInsetsCompat.Type.ime())
        } else {
            surfaceView.requestFocus()
            surfaceView.post { windowInsetsController.show(WindowInsetsCompat.Type.ime()) }
        }
    }

    private fun stopSessionAndExit() {
        val stopIntent = Intent(this, DexSessionService::class.java).apply {
            action = DexSessionService.ACTION_STOP_SESSION
        }
        startService(stopIntent)
        finish()
    }

    override fun onPointerCaptureChanged(hasCapture: Boolean) {
        super.onPointerCaptureChanged(hasCapture)
        isPointerCapturedState.value = hasCapture
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }
}
