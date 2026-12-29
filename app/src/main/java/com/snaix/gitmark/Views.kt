package com.snaix.gitmark

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.AppCompatImageButton
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.appcompat.widget.SeslProgressBar
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons
import kotlin.math.roundToInt

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
internal val Context.darkMode get() =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

internal fun Context.themeColor(attr: Int, fallback: Int): Int {
    val colors = obtainStyledAttributes(intArrayOf(attr))
    return try { colors.getColor(0, fallback) } finally { colors.recycle() }
}

internal val Context.accent get() = themeColor(androidx.appcompat.R.attr.colorAccent, getColor(R.color.brand))
internal val Context.ink get() = themeColor(android.R.attr.textColorPrimary, if (darkMode) Color.WHITE else Color.BLACK)
internal val Context.muted get() = getColor(R.color.muted)
internal val Context.surface get() = getColor(R.color.panel)
internal val Context.touch get() = resources.getDimensionPixelSize(R.dimen.touch_target)
internal val Context.inset get() = resources.getDimensionPixelSize(R.dimen.page_inset)

internal fun Context.rounded(color: Int, radius: Int = 24, top: Boolean = true, bottom: Boolean = true) =
    GradientDrawable().apply {
        setColor(color)
        val a = if (top) dp(radius).toFloat() else 0f
        val b = if (bottom) dp(radius).toFloat() else 0f
        if (a == b) cornerRadius = a else cornerRadii = floatArrayOf(a, a, a, a, b, b, b, b)
    }

internal fun View.action(radius: Int = 16, block: () -> Unit) {
    isFocusable = true
    val color = context.themeColor(android.R.attr.colorControlHighlight, 0x1C808080)
    foreground = RippleDrawable(ColorStateList.valueOf(color), null, context.rounded(Color.WHITE, radius))
    setOnClickListener { block() }
}

internal fun View.pad(x: Int, y: Int = 0) = setPaddingRelative(context.dp(x), context.dp(y), context.dp(x), context.dp(y))

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
internal fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    isBaselineAligned = false
}

internal fun <T : View> LinearLayout.place(child: T,
    width: Int = if (orientation == LinearLayout.VERTICAL) MATCH_PARENT else WRAP_CONTENT,
    height: Int = WRAP_CONTENT, weight: Float = 0f, start: Int = 0, end: Int = 0, top: Int = 0, bottom: Int = 0): T {
    addView(child, LinearLayout.LayoutParams(width, height, weight).apply {
        marginStart = context.dp(start)
        marginEnd = context.dp(end)
        topMargin = context.dp(top)
        bottomMargin = context.dp(bottom)
    })
    return child
}

internal fun FrameLayout.display(view: View) {
    removeAllViews()
    addView(view, MATCH_PARENT, MATCH_PARENT)
}

internal fun Context.label(value: CharSequence, size: Int = 17, color: Int = ink, bold: Boolean = false) =
    AppCompatTextView(this).apply {
        text = value
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        includeFontPadding = false
    }

internal fun <T : TextView> T.single(middle: Boolean = false): T = apply {
    maxLines = 1
    ellipsize = if (middle) TextUtils.TruncateAt.MIDDLE else TextUtils.TruncateAt.END
}

internal fun Context.icon(@DrawableRes res: Int, color: Int? = ink) = AppCompatImageView(this).apply {
    setImageResource(res)
    if (color != null) imageTintList = ColorStateList.valueOf(color)
    scaleType = ImageView.ScaleType.FIT_CENTER
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

internal fun Context.iconAction(@DrawableRes res: Int, @StringRes title: Int, color: Int = ink,
                                click: () -> Unit) = AppCompatImageButton(this).apply {
    background = null
    minimumWidth = touch
    minimumHeight = touch
    pad(12, 12)
    scaleType = ImageView.ScaleType.FIT_CENTER
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    contentDescription = getString(title)
    tooltipText = contentDescription
    action(24, click)
}

internal fun Context.textAction(@StringRes title: Int, click: () -> Unit) =
    label(getString(title), 16, accent, bold = true).apply {
        gravity = Gravity.CENTER
        minimumHeight = touch
        minimumWidth = touch
        pad(12, 4)
        action(24, click)
    }

internal fun Context.input(@StringRes prompt: Int, isUrl: Boolean = false) =
    AppCompatEditText(this).apply {
        background = null
        setHint(prompt)
        setTextColor(ink)
        setHintTextColor(muted)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            if (isUrl) InputType.TYPE_TEXT_VARIATION_URI else InputType.TYPE_TEXT_VARIATION_NORMAL
        imeOptions = if (isUrl) EditorInfo.IME_ACTION_GO else EditorInfo.IME_ACTION_SEARCH
        setSingleLine(true)
        minimumHeight = touch
        pad(0, 4)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
    }

internal fun Context.group() = column().apply {
    background = rounded(surface)
    clipToOutline = true
}

internal fun LinearLayout.divider(leading: Int = 20) {
    place(View(context).apply { setBackgroundColor(context.getColor(R.color.separator)) }, height = 1,
        start = leading, end = 20)
}

internal fun LinearLayout.section(@StringRes heading: Int, @StringRes button: Int? = null,
                                  click: () -> Unit = {}) {
    val header = context.row().apply {
        minimumHeight = context.touch
        place(context.label(context.getString(heading), 16, bold = true).apply {
            ViewCompat.setAccessibilityHeading(this, true)
        }, 0, weight = 1f, start = 10, end = 4)
        if (button != null) place(context.textAction(button, click))
    }
    place(header, top = 12)
}

internal fun Context.scrolling(content: View) = NestedScrollView(this).apply {
    isFillViewport = true
    isVerticalScrollBarEnabled = false
    addView(content, MATCH_PARENT, WRAP_CONTENT)
}

internal fun Context.pageColumn() = column().apply {
    setPaddingRelative(inset, dp(6), inset, dp(40))
    isFocusableInTouchMode = true
}

internal fun Context.loading() = FrameLayout(this).apply {
    addView(SeslProgressBar(context, null, 0, R.style.Widget_GitMark_Progress).apply {
        contentDescription = context.getString(R.string.loading)
        indeterminateTintList = ColorStateList.valueOf(context.accent)
    }, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
}

internal fun Context.retryNotice(error: Throwable, retry: () -> Unit): View {
    val failure = error as? GitHubException
    val artwork = when (failure?.problem) {
        Problem.OFFLINE -> Icons.drawable.ic_oui_wifi_no_connection
        Problem.TIMEOUT, Problem.LIMITED -> Icons.drawable.ic_oui_time_outline
        else -> Icons.drawable.ic_oui_info_outline
    }
    val whenAvailable = failure?.retryAtMillis?.let { reset ->
        val format = android.text.format.DateFormat.getTimeFormat(this)
        getString(R.string.quota_reset, format.format(java.util.Date(reset)))
    }
    return notice(if (whenAvailable == null) error.description() else R.string.quota_title,
        detail = whenAvailable, button = R.string.retry, artwork = artwork, click = retry)
}

internal fun Context.notice(@StringRes text: Int, detail: CharSequence? = null, @StringRes button: Int? = null,
                            @DrawableRes artwork: Int? = null, click: () -> Unit = {}) =
    scrolling(column().apply {
        gravity = Gravity.CENTER
        pad(36, 28)
        if (artwork != null) place(context.icon(artwork, muted), dp(52), dp(52), bottom = 16)
        place(context.label(context.getString(text), 18, bold = true).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        })
        if (detail != null) place(context.label(detail, 15, muted).apply {
            gravity = Gravity.CENTER
        }, top = 8)
        if (button != null) place(context.textAction(button, click).apply {
            background = rounded(surface)
            pad(20, 6)
        }, WRAP_CONTENT, top = 20)
    })

internal fun Context.listView() = RecyclerView(this).apply {
    layoutManager = LinearLayoutManager(context)
    itemAnimator = null
    clipToPadding = false
    setPaddingRelative(inset, dp(4), inset, dp(32))
    // SESL reads the adapter synchronously while creating its fast scroller.
    doOnLayout { if ((adapter?.itemCount ?: 0) > 15) seslSetFastScrollerEnabled(true) }
}

internal fun Context.chevron() = icon(Icons.drawable.ic_oui_keyboard_arrow_right, muted)
