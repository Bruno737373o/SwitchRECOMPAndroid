package com.mzlabs.switchrecomp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

class VirtualControllerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    companion object {
        const val BTN_A = 1L shl 0
        const val BTN_B = 1L shl 1
        const val BTN_X = 1L shl 2
        const val BTN_Y = 1L shl 3
        const val BTN_L3 = 1L shl 4
        const val BTN_R3 = 1L shl 5
        const val BTN_L = 1L shl 6
        const val BTN_R = 1L shl 7
        const val BTN_ZL = 1L shl 8
        const val BTN_ZR = 1L shl 9
        const val BTN_PLUS = 1L shl 10
        const val BTN_MINUS = 1L shl 11
        const val BTN_DLEFT = 1L shl 12
        const val BTN_DUP = 1L shl 13
        const val BTN_DRIGHT = 1L shl 14
        const val BTN_DDOWN = 1L shl 15
    }

    var onStateChanged: ((buttons: Long, lx: Int, ly: Int, rx: Int, ry: Int) -> Unit)? = null

    private data class PadButton(val label: String, val mask: Long, var cx: Float = 0f, var cy: Float = 0f, var r: Float = 0f)
    private data class Stick(var cx: Float = 0f, var cy: Float = 0f, var r: Float = 0f, var pointerId: Int = -1, var dx: Float = 0f, var dy: Float = 0f)

    private val buttons = listOf(
        PadButton("A", BTN_A),
        PadButton("B", BTN_B),
        PadButton("X", BTN_X),
        PadButton("Y", BTN_Y),
        PadButton("L", BTN_L),
        PadButton("R", BTN_R),
        PadButton("ZL", BTN_ZL),
        PadButton("ZR", BTN_ZR),
        PadButton("+", BTN_PLUS),
        PadButton("-", BTN_MINUS),
        PadButton("◀", BTN_DLEFT),
        PadButton("▲", BTN_DUP),
        PadButton("▶", BTN_DRIGHT),
        PadButton("▼", BTN_DDOWN)
    )

    private val leftStick = Stick()
    private val rightStick = Stick()
    private val pointerButtons = HashMap<Int, Long>()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 20, 26, 36)
        style = Paint.Style.FILL
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 0, 229, 255)
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val u = min(w, h) * 0.065f
        textPaint.textSize = u * 0.65f

        // Left side: D-Pad + Left Stick + L/ZL + Minus
        val dpadX = w * 0.12f
        val dpadY = h * 0.48f
        val dpadOff = u * 1.45f
        setBtn(BTN_DUP, dpadX, dpadY - dpadOff, u * 0.72f)
        setBtn(BTN_DDOWN, dpadX, dpadY + dpadOff, u * 0.72f)
        setBtn(BTN_DLEFT, dpadX - dpadOff, dpadY, u * 0.72f)
        setBtn(BTN_DRIGHT, dpadX + dpadOff, dpadY, u * 0.72f)

        leftStick.cx = w * 0.22f
        leftStick.cy = h * 0.78f
        leftStick.r = u * 1.55f

        setBtn(BTN_L, w * 0.09f, h * 0.22f, u * 0.85f)
        setBtn(BTN_ZL, w * 0.09f, h * 0.10f, u * 0.85f)
        setBtn(BTN_MINUS, w * 0.36f, h * 0.14f, u * 0.60f)

        // Right side: ABXY + Right Stick + R/ZR + Plus
        val abxyX = w * 0.88f
        val abxyY = h * 0.48f
        setBtn(BTN_X, abxyX, abxyY - dpadOff, u * 0.75f)
        setBtn(BTN_B, abxyX, abxyY + dpadOff, u * 0.75f)
        setBtn(BTN_Y, abxyX - dpadOff, abxyY, u * 0.75f)
        setBtn(BTN_A, abxyX + dpadOff, abxyY, u * 0.75f)

        rightStick.cx = w * 0.78f
        rightStick.cy = h * 0.78f
        rightStick.r = u * 1.55f

        setBtn(BTN_R, w * 0.91f, h * 0.22f, u * 0.85f)
        setBtn(BTN_ZR, w * 0.91f, h * 0.10f, u * 0.85f)
        setBtn(BTN_PLUS, w * 0.64f, h * 0.14f, u * 0.60f)
    }

    private fun setBtn(mask: Long, cx: Float, cy: Float, r: Float) {
        buttons.firstOrNull { it.mask == mask }?.let {
            it.cx = cx
            it.cy = cy
            it.r = r
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pressedMask = currentButtons()

        for (b in buttons) {
            val active = (pressedMask and b.mask) != 0L
            canvas.drawCircle(b.cx, b.cy, b.r, if (active) activePaint else fillPaint)
            canvas.drawCircle(b.cx, b.cy, b.r, strokePaint)
            val ty = b.cy - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(b.label, b.cx, ty, textPaint)
        }

        drawStick(canvas, leftStick)
        drawStick(canvas, rightStick)
    }

    private fun drawStick(canvas: Canvas, s: Stick) {
        canvas.drawCircle(s.cx, s.cy, s.r, fillPaint)
        canvas.drawCircle(s.cx, s.cy, s.r, strokePaint)
        val knobX = s.cx + s.dx * s.r * 0.65f
        val knobY = s.cy - s.dy * s.r * 0.65f
        canvas.drawCircle(knobX, knobY, s.r * 0.45f, if (s.pointerId != -1) activePaint else strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val pid = event.getPointerId(idx)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(idx)
                val y = event.getY(idx)
                if (hitStick(leftStick, x, y, pid)) {
                    updateStick(leftStick, x, y)
                } else if (hitStick(rightStick, x, y, pid)) {
                    updateStick(rightStick, x, y)
                } else {
                    pointerButtons[pid] = hitButtons(x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val x = event.getX(i)
                    val y = event.getY(i)
                    when (id) {
                        leftStick.pointerId -> updateStick(leftStick, x, y)
                        rightStick.pointerId -> updateStick(rightStick, x, y)
                        else -> pointerButtons[id] = hitButtons(x, y)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (action == MotionEvent.ACTION_CANCEL) {
                    pointerButtons.clear()
                    resetStick(leftStick)
                    resetStick(rightStick)
                } else {
                    pointerButtons.remove(pid)
                    if (leftStick.pointerId == pid) resetStick(leftStick)
                    if (rightStick.pointerId == pid) resetStick(rightStick)
                }
            }
        }

        notifyState()
        invalidate()
        return true
    }

    private fun hitStick(s: Stick, x: Float, y: Float, pid: Int): Boolean {
        if (s.pointerId == -1 && hypot((x - s.cx).toDouble(), (y - s.cy).toDouble()) <= s.r * 1.25) {
            s.pointerId = pid
            return true
        }
        return false
    }

    private fun updateStick(s: Stick, x: Float, y: Float) {
        val maxR = s.r * 0.8f
        var nx = (x - s.cx) / maxR
        var ny = (s.cy - y) / maxR
        val len = hypot(nx.toDouble(), ny.toDouble()).toFloat()
        if (len > 1f) {
            nx /= len
            ny /= len
        }
        s.dx = nx
        s.dy = ny
    }

    private fun resetStick(s: Stick) {
        s.pointerId = -1
        s.dx = 0f
        s.dy = 0f
    }

    private fun hitButtons(x: Float, y: Float): Long {
        var mask = 0L
        for (b in buttons) {
            if (hypot((x - b.cx).toDouble(), (y - b.cy).toDouble()) <= b.r * 1.25) {
                mask = mask or b.mask
            }
        }
        return mask
    }

    private fun currentButtons(): Long {
        var m = 0L
        for (v in pointerButtons.values) m = m or v
        return m
    }

    private fun notifyState() {
        onStateChanged?.invoke(
            currentButtons(),
            (leftStick.dx * 32767f).toInt().coerceIn(-32767, 32767),
            (leftStick.dy * 32767f).toInt().coerceIn(-32767, 32767),
            (rightStick.dx * 32767f).toInt().coerceIn(-32767, 32767),
            (rightStick.dy * 32767f).toInt().coerceIn(-32767, 32767)
        )
    }
}
