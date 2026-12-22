package com.nova.aakif.accessibility

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

class NovaOverlayManager(private val context: Context, private val isAccessibilityOverlay: Boolean) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var numbersRootView: FrameLayout? = null
    private var bannerView: TextView? = null
    private val hideBannerRunnable = Runnable { clearBannerInternal() }

    private fun overlayWindowType(): Int {
        return if (isAccessibilityOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }
    }

    private fun canRenderOverlay(): Boolean {
        return isAccessibilityOverlay || Settings.canDrawOverlays(context)
    }

    fun showNumberBadges(nodes: List<NumberedNode>) {
        mainHandler.post {
            clearNumbersInternal()
            if (!canRenderOverlay() || nodes.isEmpty()) return@post

            val container = FrameLayout(context)
            val density = context.resources.displayMetrics.density
            val badgeSizePx = (24 * density).toInt()

            for (item in nodes.take(60)) {
                val badge = TextView(context).apply {
                    text = item.number.toString()
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    gravity = Gravity.CENTER
                    setPadding((4 * density).toInt(), 0, (4 * density).toInt(), 0)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.argb(230, 0, 145, 195))
                        setStroke((1.5f * density).toInt(), Color.WHITE)
                    }
                    elevation = 6f * density
                }
                val lp = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    badgeSizePx
                ).apply {
                    leftMargin = (item.bounds.left).coerceAtLeast(0)
                    topMargin = (item.bounds.top).coerceAtLeast(0)
                }
                badge.minWidth = badgeSizePx
                container.addView(badge, lp)
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            runCatching {
                windowManager.addView(container, params)
                numbersRootView = container
            }
        }
    }

    fun clearNumberBadges() {
        mainHandler.post { clearNumbersInternal() }
    }

    fun showTransientBanner(message: String, durationMs: Long = 3500L) {
        if (message.isBlank()) return
        mainHandler.post {
            clearBannerInternal()
            if (!canRenderOverlay()) return@post
            val density = context.resources.displayMetrics.density
            val tv = TextView(context).apply {
                text = "Nova: $message"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(
                    (16 * density).toInt(),
                    (10 * density).toInt(),
                    (16 * density).toInt(),
                    (10 * density).toInt()
                )
                background = GradientDrawable().apply {
                    cornerRadius = 20 * density
                    setColor(Color.argb(235, 13, 30, 48))
                    setStroke((1 * density).toInt(), Color.argb(200, 0, 229, 255))
                }
                elevation = 8f * density
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (48 * density).toInt()
            }
            runCatching {
                windowManager.addView(tv, params)
                bannerView = tv
                mainHandler.postDelayed(hideBannerRunnable, durationMs)
            }
        }
    }

    private fun clearNumbersInternal() {
        val view: View? = numbersRootView
        numbersRootView = null
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private fun clearBannerInternal() {
        mainHandler.removeCallbacks(hideBannerRunnable)
        val view: View? = bannerView
        bannerView = null
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
    }

    fun destroy() {
        mainHandler.post {
            clearNumbersInternal()
            clearBannerInternal()
        }
    }
}
