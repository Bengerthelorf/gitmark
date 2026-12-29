package com.snaix.gitmark

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SeslSeekBar
import androidx.appcompat.widget.SwitchCompat
import androidx.core.os.bundleOf
import dev.oneuiproject.oneui.R as Icons
import dev.oneuiproject.oneui.app.SemBottomSheetDialogFragment
import java.text.NumberFormat

class ReadingOptionsSheet : SemBottomSheetDialogFragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val host = requireActivity() as PageActivity
        val context = requireContext()
        val preferences = host.library
        val sizeOnly = arguments?.getBoolean("size") == true
        val title = if (sizeOnly) R.string.font_size else R.string.reader_settings
        val page = context.column().apply { pad(20, 18) }
        val head = page.place(context.row(), start = 6, end = 6, bottom = 14)
        head.place(context.label(getString(title), 21, bold = true), 0, weight = 1f)
        val numbers = NumberFormat.getIntegerInstance(resources.configuration.locales[0])
        val amount = head.place(context.label("", 18, context.accent, true), start = 8)
        val preview = page.place(context.label(getString(R.string.size_sample), preferences.fontSize).apply {
            gravity = android.view.Gravity.CENTER
            pad(12, 18)
            background = context.rounded(context.getColor(R.color.inset), 18)
        })
        val controls = page.place(context.row(), top = 8)
        val slider = SeslSeekBar(context).apply {
            max = Library.MAX_FONT - Library.MIN_FONT
            progress = preferences.fontSize - Library.MIN_FONT
            contentDescription = getString(R.string.font_size)
        }
        val less = controls.place(context.iconAction(Icons.drawable.ic_oui_minus, R.string.smaller) {
            slider.progress--
        }, context.touch, context.touch)
        controls.place(slider, 0, context.touch, weight = 1f, start = 8, end = 8)
        val more = controls.place(context.iconAction(Icons.drawable.ic_oui_add, R.string.larger) {
            slider.progress++
        }, context.touch, context.touch)
        fun labelSize(size: Int) {
            amount.text = numbers.format(size)
            preview.textSize = size.toFloat()
            less.isEnabled = size > Library.MIN_FONT
            more.isEnabled = size < Library.MAX_FONT
            less.alpha = if (less.isEnabled) 1f else .32f
            more.alpha = if (more.isEnabled) 1f else .32f
            androidx.core.view.ViewCompat.setStateDescription(slider, amount.text)
        }
        fun saveSize() {
            val size = Library.MIN_FONT + slider.progress
            if (preferences.fontSize == size) return
            preferences.fontSize = size
            (host as? ReaderActivity)?.applyReadingStyle()
            (host.supportFragmentManager.findFragmentById(R.id.page_content) as? SettingsFragment)?.updateSize()
        }
        labelSize(preferences.fontSize)
        slider.setOnSeekBarChangeListener(object : SeslSeekBar.OnSeekBarChangeListener {
            private var dragging = false
            override fun onStartTrackingTouch(seekBar: SeslSeekBar) { dragging = true }
            override fun onProgressChanged(seekBar: SeslSeekBar, progress: Int, fromUser: Boolean) {
                labelSize(Library.MIN_FONT + progress)
                if (!dragging) saveSize()
            }
            override fun onStopTrackingTouch(seekBar: SeslSeekBar) {
                dragging = false
                saveSize()
            }
        })
        if (!sizeOnly) {
            page.place(context.row().apply {
                minimumHeight = context.dp(58)
                pad(8, 6)
                place(context.label(getString(R.string.theme)), 0, weight = 1f)
                val mode = place(context.label(host.modeLabel(), 15, context.accent, true))
                place(context.chevron(), context.dp(16), context.dp(16), start = 8)
                action { host.chooseMode { mode.text = host.modeLabel() } }
            }, top = 6)
            page.divider(8)
            page.place(context.row().apply {
                minimumHeight = context.dp(58)
                pad(8, 6)
                place(context.label(getString(R.string.images)), 0, weight = 1f)
                val images = place(SwitchCompat(context).apply {
                    isChecked = preferences.images
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    setOnCheckedChangeListener { _, checked ->
                        preferences.images = checked
                        (host as? ReaderActivity)?.applyReadingStyle()
                    }
                })
                action {
                    images.toggle()
                    androidx.core.view.ViewCompat.setStateDescription(this, images.stateText())
                }
                androidx.core.view.ViewCompat.setStateDescription(this, images.stateText())
            })
        }
        page.place(context.textAction(R.string.done) { dismiss() }, top = 10)
        return context.scrolling(page).apply { isFillViewport = false }
    }

    private fun SwitchCompat.stateText() = context.getString(
        if (isChecked) R.string.enabled else R.string.disabled,
    )

    companion object {
        fun show(host: PageActivity, sizeOnly: Boolean = false) {
            ReadingOptionsSheet().apply { arguments = bundleOf("size" to sizeOnly) }
                .show(host.supportFragmentManager, "reading-settings")
        }
    }
}
