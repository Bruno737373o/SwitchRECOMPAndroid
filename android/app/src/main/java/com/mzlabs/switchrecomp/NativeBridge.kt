package com.mzlabs.switchrecomp

import android.view.Surface

object NativeBridge {
    init {
        System.loadLibrary("switchrecomp")
    }

    external fun nativeSetSurface(surface: Surface?)
    external fun nativeSurfaceChanged(width: Int, height: Int)
    external fun nativeDestroySurface()

    external fun nativeStartGame(
        exePath: String,
        codeSoPath: String,
        dataDir: String,
        docked: Int,
        fpsLimit: Int
    ): Boolean

    external fun nativeStopGame()
    external fun nativeSetPadState(buttons: Long, lx: Int, ly: Int, rx: Int, ry: Int)
    external fun nativeIsRunning(): Boolean
}
