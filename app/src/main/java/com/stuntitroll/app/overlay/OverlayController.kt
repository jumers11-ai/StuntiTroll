package com.stuntitroll.app.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import com.stuntitroll.app.model.Clip

/**
 * The mobile stand-in for the original's global hotkeys: a small draggable
 * bubble (like a chat head) that sits on top of whatever app is in front -
 * a game included - and expands into a row of clip buttons when tapped.
 * Plain views, not Compose: a floating WindowManager window isn't backed by
 * an Activity, so it doesn't have the lifecycle/ViewModelStore machinery
 * Compose normally relies on.
 */
class OverlayController(private val context: Context) {

    fun interface Listener {
        fun onClipTapped(clip: Clip)
    }

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: View? = null
    private var expanded = false

    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = rootView != null

    fun show(
        clips: List<Clip>,
        onClip: Listener,
        onClipNow: () -> Unit,
        onRandom: () -> Unit,
        onStop: () -> Unit
    ) {
        if (rootView != null || !hasPermission()) return

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 200
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val bubble = makeCircleButton("ST", 0x6D00C1)
        container.addView(bubble)

        val panel = buildPanel(clips, onClip, onClipNow, onRandom, onStop)
        panel.visibility = View.GONE
        container.addView(panel)

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        bubble.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    windowManager.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        expanded = !expanded
                        panel.visibility = if (expanded) View.VISIBLE else View.GONE
                    }
                    v.performClick()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(container, params)
        rootView = container
    }

    fun hide() {
        rootView?.let {
            try { windowManager.removeView(it) } catch (_: IllegalArgumentException) {}
        }
        rootView = null
        expanded = false
    }

    private fun buildPanel(
        clips: List<Clip>,
        onClip: Listener,
        onClipNow: () -> Unit,
        onRandom: () -> Unit,
        onStop: () -> Unit
    ): View {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            background = roundedBackground(0xE6221133.toInt())
        }

        val grid = GridLayout(context).apply {
            columnCount = 3
        }
        clips.take(9).forEachIndexed { index, clip ->
            val b = Button(context).apply {
                text = (index + 1).toString()
                setOnClickListener { onClip.onClipTapped(clip) }
            }
            grid.addView(b)
        }
        panel.addView(grid)

        val controls = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(context).apply { text = "\u25CF"; setOnClickListener { onClipNow() } }) // record dot
        controls.addView(Button(context).apply { text = "\u2680"; setOnClickListener { onRandom() } }) // random die
        controls.addView(Button(context).apply { text = "\u25A0"; setOnClickListener { onStop() } }) // stop square
        panel.addView(controls)

        return panel
    }

    private fun makeCircleButton(label: String, color: Int): View = Button(context).apply {
        text = label
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun roundedBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 24f
        setColor(color)
    }
}
