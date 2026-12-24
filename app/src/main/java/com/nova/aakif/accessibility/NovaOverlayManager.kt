package com.nova.aakif.accessibility

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class NovaOverlayManager(private val context: Context, private val isAccessibilityOverlay: Boolean) {

    private val windowManager: WindowManager? = context.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var numbersRootView: FrameLayout? = null
    private var bannerView: TextView? = null
    private var micContainerView: LinearLayout? = null
    private var mutePillView: TextView? = null
    private var micPillView: TextView? = null
    private var captionView: TextView? = null
    private var confirmRowView: LinearLayout? = null
    private var confirmLabelView: TextView? = null
    private var lastPillText: String = ""
    private var lastPillBgColor: Int = 0
    private var lastPillStrokeColor: Int = 0
    private var lastMuteText: String = ""
    private var lastMuteBgColor: Int = 0
    private var lastMuteStrokeColor: Int = 0
    private var lastCaptionText: String = ""
    private var lastConfirmText: String = ""
    @Volatile
    private var pillTapListener: (() -> Unit)? = null
    @Volatile
    private var muteTapListener: (() -> Unit)? = null
    @Volatile
    private var confirmTapListener: (() -> Unit)? = null
    @Volatile
    private var cancelTapListener: (() -> Unit)? = null
    private val hideBannerRunnable = Runnable { clearBannerInternal() }

    fun hasActiveOverlay(): Boolean =
        numbersRootView != null || micContainerView != null || bannerView != null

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
                windowManager?.addView(container, params)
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
                windowManager?.addView(tv, params)
                bannerView = tv
                mainHandler.postDelayed(hideBannerRunnable, durationMs)
            }
        }
    }

    /**
     * Interactive floating overlay shown over other apps during continuous listening sessions:
     * - Mic pill: tap to pause or end the active session.
     * - Live caption pill: shows partial transcript text in real time.
     * - Confirm / Cancel row: quick action buttons for risky pending confirmations.
     *
     * Uses FLAG_NOT_FOCUSABLE so keyboard focus stays in the active app (WhatsApp, Chrome, etc.),
     * and only occupies the small wrapped bounds of the pill so all other taps pass through.
     */
    fun showMicIndicator(
        label: String = "Listening",
        isActiveSession: Boolean = true,
        isPaused: Boolean = false,
        isMuted: Boolean = false,
        partialCaption: String = "",
        confirmPrompt: String? = null,
        onPillTap: (() -> Unit)? = null,
        onMuteTap: (() -> Unit)? = null,
        onConfirmTap: (() -> Unit)? = null,
        onCancelTap: (() -> Unit)? = null
    ) {
        mainHandler.post {
            if (!canRenderOverlay()) return@post
            val density = context.resources.displayMetrics.density
            val isHalted = isPaused || isMuted
            val bgColor = when {
                isHalted -> Color.argb(238, 120, 74, 0)
                isActiveSession -> Color.argb(242, 0, 118, 108)
                else -> Color.argb(225, 22, 34, 52)
            }
            val strokeColor = when {
                isHalted -> Color.argb(230, 255, 196, 61)
                isActiveSession -> Color.argb(235, 0, 230, 195)
                else -> Color.argb(180, 120, 170, 220)
            }
            val displayText = when {
                isPaused -> "● Call paused ×"
                isMuted -> "● Muted ×"
                isActiveSession -> "● $label ×"
                else -> "○ Nova"
            }
            val muteText = if (isMuted) "Unmute" else "Mute"
            val muteBgColor = if (isMuted) Color.argb(242, 168, 102, 0) else Color.argb(235, 28, 44, 68)
            val muteStrokeColor = if (isMuted) Color.argb(240, 255, 210, 92) else Color.argb(200, 130, 180, 230)

            if (micContainerView == null) {
                val container = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.END
                }

                val controlsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val mutePill = TextView(context).apply {
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(
                        (14 * density).toInt(),
                        (10 * density).toInt(),
                        (14 * density).toInt(),
                        (10 * density).toInt()
                    )
                    minHeight = (44 * density).toInt()
                    gravity = Gravity.CENTER
                    elevation = 10f * density
                    isClickable = true
                    tag = "overlay_mute_btn"
                    contentDescription = "Mute or unmute Nova microphone"
                    setOnClickListener { muteTapListener?.invoke() }
                }

                val pill = TextView(context).apply {
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(
                        (14 * density).toInt(),
                        (10 * density).toInt(),
                        (14 * density).toInt(),
                        (10 * density).toInt()
                    )
                    minHeight = (44 * density).toInt()
                    gravity = Gravity.CENTER
                    elevation = 10f * density
                    isClickable = true
                    tag = "overlay_stop_btn"
                    contentDescription = "Nova listening indicator. Tap to stop session."
                    setOnClickListener { pillTapListener?.invoke() }
                }

                controlsRow.addView(mutePill, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * density).toInt() })
                controlsRow.addView(pill, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                val caption = TextView(context).apply {
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.START
                    maxWidth = (240 * density).toInt()
                    setPadding(
                        (12 * density).toInt(),
                        (6 * density).toInt(),
                        (12 * density).toInt(),
                        (6 * density).toInt()
                    )
                    background = GradientDrawable().apply {
                        cornerRadius = 14 * density
                        setColor(Color.argb(230, 16, 28, 46))
                        setStroke((1f * density).toInt(), Color.argb(180, 0, 229, 255))
                    }
                    elevation = 9f * density
                    visibility = View.GONE
                }
                val confirmRow = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        (10 * density).toInt(),
                        (8 * density).toInt(),
                        (10 * density).toInt(),
                        (8 * density).toInt()
                    )
                    background = GradientDrawable().apply {
                        cornerRadius = 14 * density
                        setColor(Color.argb(242, 42, 26, 12))
                        setStroke((1.2f * density).toInt(), Color.argb(235, 255, 193, 7))
                    }
                    elevation = 12f * density
                    visibility = View.GONE
                }
                val confirmLabel = TextView(context).apply {
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = (230 * density).toInt()
                    setPadding(0, 0, 0, (6 * density).toInt())
                }
                val buttonsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END
                }
                val cancelBtn = TextView(context).apply {
                    text = "Cancel"
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding((16 * density).toInt(), (10 * density).toInt(), (16 * density).toInt(), (10 * density).toInt())
                    minHeight = (40 * density).toInt()
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = 999 * density
                        setColor(Color.argb(235, 110, 42, 42))
                    }
                    isClickable = true
                    tag = "overlay_cancel_btn"
                    setOnClickListener { cancelTapListener?.invoke() }
                }
                val confirmBtn = TextView(context).apply {
                    text = "Confirm"
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding((16 * density).toInt(), (10 * density).toInt(), (16 * density).toInt(), (10 * density).toInt())
                    minHeight = (40 * density).toInt()
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = 999 * density
                        setColor(Color.argb(240, 0, 148, 108))
                    }
                    isClickable = true
                    tag = "overlay_confirm_btn"
                    setOnClickListener { confirmTapListener?.invoke() }
                }
                buttonsRow.addView(cancelBtn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() })
                buttonsRow.addView(confirmBtn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                confirmRow.addView(confirmLabel)
                confirmRow.addView(buttonsRow)

                container.addView(controlsRow, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                container.addView(caption, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() })
                container.addView(confirmRow, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() })

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.END
                    x = (12 * density).toInt()
                    y = (38 * density).toInt()
                }
                runCatching {
                    windowManager?.addView(container, params)
                    micContainerView = container
                    mutePillView = mutePill
                    micPillView = pill
                    captionView = caption
                    confirmRowView = confirmRow
                    confirmLabelView = confirmLabel
                }
            }

            pillTapListener = onPillTap
            muteTapListener = onMuteTap
            confirmTapListener = onConfirmTap
            cancelTapListener = onCancelTap

            if (lastMuteText != muteText) {
                mutePillView?.text = muteText
                lastMuteText = muteText
            }
            if (lastMuteBgColor != muteBgColor || lastMuteStrokeColor != muteStrokeColor) {
                mutePillView?.background = GradientDrawable().apply {
                    cornerRadius = 999 * density
                    setColor(muteBgColor)
                    setStroke((1.2f * density).toInt(), muteStrokeColor)
                }
                lastMuteBgColor = muteBgColor
                lastMuteStrokeColor = muteStrokeColor
            }
            mutePillView?.visibility = if (onMuteTap != null && !isPaused) View.VISIBLE else View.GONE

            if (lastPillText != displayText) {
                micPillView?.text = displayText
                lastPillText = displayText
            }
            if (lastPillBgColor != bgColor || lastPillStrokeColor != strokeColor) {
                micPillView?.background = GradientDrawable().apply {
                    cornerRadius = 999 * density
                    setColor(bgColor)
                    setStroke((1.2f * density).toInt(), strokeColor)
                }
                lastPillBgColor = bgColor
                lastPillStrokeColor = strokeColor
            }

            if (lastCaptionText != partialCaption) {
                lastCaptionText = partialCaption
                captionView?.apply {
                    if (partialCaption.isNotBlank()) {
                        text = "\"$partialCaption\""
                        visibility = View.VISIBLE
                    } else {
                        visibility = View.GONE
                    }
                }
            }

            val normConfirm = confirmPrompt.orEmpty()
            if (lastConfirmText != normConfirm) {
                lastConfirmText = normConfirm
                confirmRowView?.apply {
                    if (normConfirm.isNotBlank()) {
                        confirmLabelView?.text = normConfirm
                        visibility = View.VISIBLE
                    } else {
                        visibility = View.GONE
                    }
                }
            }
        }
    }

    fun hideMicIndicator() {
        if (micContainerView == null) return
        mainHandler.post { clearMicIndicatorInternal() }
    }

    private fun clearNumbersInternal() {
        val view: View? = numbersRootView
        numbersRootView = null
        if (view != null) {
            runCatching { windowManager?.removeView(view) }
        }
    }

    private fun clearBannerInternal() {
        mainHandler.removeCallbacks(hideBannerRunnable)
        val view: View? = bannerView
        bannerView = null
        if (view != null) {
            runCatching { windowManager?.removeView(view) }
        }
    }

    private fun clearMicIndicatorInternal() {
        val view: View? = micContainerView
        micContainerView = null
        mutePillView = null
        micPillView = null
        captionView = null
        confirmRowView = null
        confirmLabelView = null
        lastPillText = ""
        lastPillBgColor = 0
        lastPillStrokeColor = 0
        lastMuteText = ""
        lastMuteBgColor = 0
        lastMuteStrokeColor = 0
        lastCaptionText = ""
        lastConfirmText = ""
        pillTapListener = null
        muteTapListener = null
        confirmTapListener = null
        cancelTapListener = null
        if (view != null) {
            runCatching { windowManager?.removeView(view) }
        }
    }

    fun destroy() {
        mainHandler.post {
            clearNumbersInternal()
            clearBannerInternal()
            clearMicIndicatorInternal()
        }
    }
}
