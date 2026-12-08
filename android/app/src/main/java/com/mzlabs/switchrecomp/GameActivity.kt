package com.mzlabs.switchrecomp

import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

class GameActivity : AppCompatActivity(), SurfaceHolder.Callback {

    private lateinit var surfaceView: SurfaceView
    private var virtualPad: VirtualControllerView? = null

    private var touchButtons = 0L
    private var touchLx = 0
    private var touchLy = 0
    private var touchRx = 0
    private var touchRy = 0

    private var hwButtons = 0L
    private var hwLx = 0
    private var hwLy = 0
    private var hwRx = 0
    private var hwRy = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        surfaceView = SurfaceView(this).apply {
            holder.addCallback(this@GameActivity)
        }
        root.addView(surfaceView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val showTouch = intent.getBooleanExtra("show_touch", true)
        if (showTouch) {
            virtualPad = VirtualControllerView(this).apply {
                onStateChanged = { b, lx, ly, rx, ry ->
                    touchButtons = b
                    touchLx = lx
                    touchLy = ly
                    touchRx = rx
                    touchRy = ry
                    pushPadState()
                }
            }
            root.addView(virtualPad, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }

        setContentView(root)
        hideSystemUi()

        val exePath = intent.getStringExtra("exe_path") ?: ""
        val codeSo = intent.getStringExtra("code_so") ?: ""
        val dataDir = intent.getStringExtra("data_dir") ?: ""
        val docked = if (intent.getBooleanExtra("docked", true)) 1 else 0
        val fpsLimit = intent.getIntExtra("fps_limit", 60)

        if (!NativeBridge.nativeIsRunning()) {
            NativeBridge.nativeStartGame(exePath, codeSo, dataDir, docked, fpsLimit)
        }
    }

    private fun hideSystemUi() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.let { c ->
                c.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                )
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        NativeBridge.nativeSetSurface(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        NativeBridge.nativeSurfaceChanged(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        NativeBridge.nativeDestroySurface()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            NativeBridge.nativeStopGame()
        }
    }

    private fun pushPadState() {
        val b = touchButtons or hwButtons
        val lx = if (abs(hwLx) > abs(touchLx)) hwLx else touchLx
        val ly = if (abs(hwLy) > abs(touchLy)) hwLy else touchLy
        val rx = if (abs(hwRx) > abs(touchRx)) hwRx else touchRx
        val ry = if (abs(hwRy) > abs(touchRy)) hwRy else touchRy
        NativeBridge.nativeSetPadState(b, lx, ly, rx, ry)
    }

    private fun mapKeyCode(keyCode: Int): Long = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ENTER -> VirtualControllerView.BTN_A
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_SPACE -> VirtualControllerView.BTN_B
        KeyEvent.KEYCODE_BUTTON_Y -> VirtualControllerView.BTN_X
        KeyEvent.KEYCODE_BUTTON_X -> VirtualControllerView.BTN_Y
        KeyEvent.KEYCODE_BUTTON_L1 -> VirtualControllerView.BTN_L
        KeyEvent.KEYCODE_BUTTON_R1 -> VirtualControllerView.BTN_R
        KeyEvent.KEYCODE_BUTTON_L2 -> VirtualControllerView.BTN_ZL
        KeyEvent.KEYCODE_BUTTON_R2 -> VirtualControllerView.BTN_ZR
        KeyEvent.KEYCODE_BUTTON_THUMBL -> VirtualControllerView.BTN_L3
        KeyEvent.KEYCODE_BUTTON_THUMBR -> VirtualControllerView.BTN_R3
        KeyEvent.KEYCODE_BUTTON_START -> VirtualControllerView.BTN_PLUS
        KeyEvent.KEYCODE_BUTTON_SELECT -> VirtualControllerView.BTN_MINUS
        KeyEvent.KEYCODE_DPAD_LEFT -> VirtualControllerView.BTN_DLEFT
        KeyEvent.KEYCODE_DPAD_UP -> VirtualControllerView.BTN_DUP
        KeyEvent.KEYCODE_DPAD_RIGHT -> VirtualControllerView.BTN_DRIGHT
        KeyEvent.KEYCODE_DPAD_DOWN -> VirtualControllerView.BTN_DDOWN
        else -> 0L
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val m = mapKeyCode(keyCode)
        if (m != 0L) {
            hwButtons = hwButtons or m
            pushPadState()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val m = mapKeyCode(keyCode)
        if (m != 0L) {
            hwButtons = hwButtons and m.inv()
            pushPadState()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            fun dz(v: Float): Int = if (abs(v) < 0.15f) 0 else (v * 32767f).toInt().coerceIn(-32767, 32767)
            hwLx = dz(event.getAxisValue(MotionEvent.AXIS_X))
            hwLy = dz(-event.getAxisValue(MotionEvent.AXIS_Y))
            hwRx = dz(event.getAxisValue(MotionEvent.AXIS_Z))
            hwRy = dz(-event.getAxisValue(MotionEvent.AXIS_RZ))

            val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            var dpad = 0L
            if (hx < -0.5f) dpad = dpad or VirtualControllerView.BTN_DLEFT
            if (hx > 0.5f) dpad = dpad or VirtualControllerView.BTN_DRIGHT
            if (hy < -0.5f) dpad = dpad or VirtualControllerView.BTN_DUP
            if (hy > 0.5f) dpad = dpad or VirtualControllerView.BTN_DDOWN
            val dpadMask = VirtualControllerView.BTN_DLEFT or VirtualControllerView.BTN_DRIGHT or
                VirtualControllerView.BTN_DUP or VirtualControllerView.BTN_DDOWN
            hwButtons = (hwButtons and dpadMask.inv()) or dpad

            if (event.getAxisValue(MotionEvent.AXIS_LTRIGGER) > 0.5f) hwButtons = hwButtons or VirtualControllerView.BTN_ZL
            else hwButtons = hwButtons and VirtualControllerView.BTN_ZL.inv()

            if (event.getAxisValue(MotionEvent.AXIS_RTRIGGER) > 0.5f) hwButtons = hwButtons or VirtualControllerView.BTN_ZR
            else hwButtons = hwButtons and VirtualControllerView.BTN_ZR.inv()

            pushPadState()
            return true
        }
        return super.onGenericMotionEvent(event)
    }
}
