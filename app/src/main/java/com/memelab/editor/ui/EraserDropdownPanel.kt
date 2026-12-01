package com.memelab.editor.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.memelab.editor.tools.EraserPreview
import com.memelab.editor.tools.EraserSettings
import com.memelab.editor.tools.EraserShape
import com.memelab.editor.tools.EraserType
import kotlin.math.min

/**
 * The eraser dropdown: thumbnail previews of the seven eraser presets plus the
 * size / opacity / hardness / texture / shape controls that apply to the
 * selected preset.
 *
 * The panel is a view, not a screen: MainActivity hosts it in the editor stage
 * and pushes every change to [com.memelab.editor.MemeCanvasView], which is the
 * single source of truth for the eraser state.
 */
class EraserDropdownPanel(
    context: Context,
    private val maxHeightPx: Int
) : LinearLayout(context) {

    var onSettingsChanged: ((EraserSettings) -> Unit)? = null
    var onClose: (() -> Unit)? = null

    private var settings = EraserSettings()
    private var updatingUi = false

    private val density = resources.displayMetrics.density
    private val accent = Color.parseColor("#7C3AED")
    private val textMuted = Color.parseColor("#C5CCE0")
    private val chipBg = Color.parseColor("#262B3A")

    private val titleView: TextView
    private val subtitleView: TextView

    private val cards = mutableMapOf<EraserType, PresetCard>()

    private val sizeRow: SliderRow
    private val opacityRow: SliderRow
    private val hardnessRow: SliderRow
    private val textureRow: SliderRow

    private val shapeSection: LinearLayout
    private val shapeChips = mutableMapOf<EraserShape, ShapeChipView>()

    private class PresetCard(
        val root: LinearLayout,
        val thumb: ImageView,
        val label: TextView,
        var bitmap: Bitmap? = null
    )

    init {
        orientation = VERTICAL
        isClickable = true // swallow touches so they never reach the canvas
        elevation = dp(18).toFloat()

        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#171A22"))
            setStroke(dp(1), Color.parseColor("#32394D"))
        }

        setPadding(dp(14), dp(12), dp(14), dp(12))

        // ---- header -------------------------------------------------------
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titles = LinearLayout(context).apply { orientation = VERTICAL }

        titleView = TextView(context).apply {
            text = "Eraser"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        subtitleView = TextView(context).apply {
            textSize = 11f
            setTextColor(textMuted)
        }

        titles.addView(titleView)
        titles.addView(subtitleView)

        header.addView(titles, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn = Button(context).apply {
            text = "×"
            textSize = 16f
            contentDescription = "Close eraser panel"
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(chipBg)
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            setOnClickListener { onClose?.invoke() }
        }

        header.addView(closeBtn, LayoutParams(dp(34), dp(34)))

        addView(
            header,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )

        // ---- scrollable body -----------------------------------------------
        val body = LinearLayout(context).apply { orientation = VERTICAL }

        val presetScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }

        val presetRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
        }

        EraserType.values().forEach { type ->
            val card = buildPresetCard(type)
            cards[type] = card
            presetRow.addView(card.root)
        }

        presetScroll.addView(presetRow)

        body.addView(
            presetScroll,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        )

        sizeRow = SliderRow("Size", 2, 120, "px") {
            publish(settings.copy(size = it.toFloat()))
        }

        opacityRow = SliderRow("Opacity", 1, 100, "%") {
            publish(settings.copy(opacity = it))
        }

        hardnessRow = SliderRow("Hardness", 0, 100, "%") {
            publish(settings.copy(hardness = it))
        }

        textureRow = SliderRow("Texture", 0, 100, "%") {
            publish(settings.copy(texture = it))
        }

        listOf(sizeRow, opacityRow, hardnessRow, textureRow).forEach {
            body.addView(it.root)
        }

        shapeSection = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }

        shapeSection.addView(
            TextView(context).apply {
                text = "Shape"
                textSize = 11f
                setTextColor(textMuted)
            },
            LayoutParams(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val chipScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }

        val chipRow = LinearLayout(context).apply { orientation = HORIZONTAL }

        EraserShape.values().forEach { shape ->
            val chip = ShapeChipView(context, shape).apply {
                setOnClickListener { publish(settings.copy(shape = shape)) }
            }
            shapeChips[shape] = chip
            chipRow.addView(
                chip,
                LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) }
            )
        }

        chipScroll.addView(chipRow)
        shapeSection.addView(
            chipScroll,
            LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        body.addView(shapeSection)

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(body)
        }

        addView(
            scroll,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        setSettings(settings)
    }

    // ---- public API ---------------------------------------------------------

    /** Reflect [newSettings] in the UI without notifying [onSettingsChanged]. */
    fun setSettings(newSettings: EraserSettings) {
        val previous = settings
        settings = newSettings.sanitized()
        val type = settings.type

        updatingUi = true

        subtitleView.text = "${type.label} eraser · ${type.subtitle}"

        sizeRow.set(settings.size.toInt())
        opacityRow.set(settings.opacity)

        hardnessRow.root.visibility = if (type.usesHardness) VISIBLE else GONE
        hardnessRow.set(settings.hardness)

        textureRow.root.visibility = if (type.usesTexture) VISIBLE else GONE
        textureRow.setTitle(type.textureLabel.ifBlank { "Texture" })
        textureRow.set(settings.texture)

        shapeSection.visibility = if (type.usesShape) VISIBLE else GONE
        shapeChips.forEach { (shape, chip) ->
            chip.chosen = shape == settings.shape
            chip.invalidate()
        }

        cards.forEach { (t, card) ->
            val selected = t == type
            card.root.background = cardBackground(selected)
            card.label.setTextColor(if (selected) Color.WHITE else textMuted)
            card.label.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        }

        updatingUi = false

        // Thumbnails are rendered by the real eraser engine, so refresh the
        // ones whose appearance depends on what just changed.
        val firstTime = cards.values.any { it.bitmap == null }

        if (firstTime) {
            EraserType.values().forEach { refreshThumb(it) }
        } else {
            if (previous.type != type) refreshThumb(previous.type)
            refreshThumb(type)
            if (previous.shape != settings.shape) refreshThumb(EraserType.SHAPE)
        }
    }

    fun currentSettings(): EraserSettings = settings

    // ---- internals ----------------------------------------------------------

    private fun publish(next: EraserSettings) {
        if (updatingUi) return
        setSettings(next)
        onSettingsChanged?.invoke(settings)
    }

    private fun thumbSettingsFor(type: EraserType): EraserSettings =
        if (type == settings.type) {
            settings
        } else {
            EraserSettings(shape = settings.shape).withType(type)
        }

    private fun refreshThumb(type: EraserType) {
        val card = cards[type] ?: return

        val fresh = EraserPreview.render(
            thumbSettingsFor(type),
            dp(THUMB_W_DP),
            dp(THUMB_H_DP),
            density
        )

        card.thumb.setImageBitmap(fresh)
        card.bitmap = fresh
    }

    private fun cardBackground(selected: Boolean) =
        GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(if (selected) Color.parseColor("#251B45") else Color.TRANSPARENT)
            setStroke(dp(2), if (selected) accent else Color.TRANSPARENT)
        }

    private fun buildPresetCard(type: EraserType): PresetCard {
        val root = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(6))
            contentDescription = "${type.label} eraser: ${type.subtitle}"
            isClickable = true
            setOnClickListener {
                if (settings.type != type) {
                    publish(settings.withType(type))
                }
            }
        }

        val thumb = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(Color.parseColor("#2A2F40"))
            }
            clipToOutline = true
        }

        root.addView(thumb, LayoutParams(dp(THUMB_W_DP), dp(THUMB_H_DP)))

        val label = TextView(context).apply {
            text = type.label
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(textMuted)
        }

        root.addView(
            label,
            LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )

        val lp = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }

        root.layoutParams = lp

        return PresetCard(root, thumb, label)
    }

    private inner class SliderRow(
        private var title: String,
        private val minValue: Int,
        maxValue: Int,
        private val suffix: String,
        private val onUserChange: (Int) -> Unit
    ) {
        val root = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        private val label = TextView(context).apply {
            textSize = 11f
            setTextColor(textMuted)
        }

        private val seek = SeekBar(context).apply {
            max = maxValue - minValue
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
        }

        private var value = minValue

        init {
            root.addView(label, LayoutParams(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(seek, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            seek.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        if (updatingUi || !fromUser) return
                        value = p + minValue
                        render()
                        onUserChange(value)
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                }
            )

            render()
        }

        fun setTitle(newTitle: String) {
            title = newTitle
            render()
        }

        fun set(newValue: Int) {
            value = newValue.coerceIn(minValue, minValue + seek.max)
            seek.progress = value - minValue
            render()
        }

        private fun render() {
            label.text = "$title: $value$suffix"
        }
    }

    private class ShapeChipView(
        context: Context,
        private val shape: EraserShape
    ) : View(context) {

        var chosen = false

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rect = RectF()
        private val d = context.resources.displayMetrics.density

        init {
            contentDescription = "${shape.label} shape"
            isClickable = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            rect.set(0f, 0f, width.toFloat(), height.toFloat())

            fill.color = if (chosen) Color.parseColor("#7C3AED") else Color.parseColor("#262B3A")
            canvas.drawRoundRect(rect, 10f * d, 10f * d, fill)

            val s = min(width, height) * 0.58f
            val path = EraserPreview.shapeIconPath(shape, s)

            canvas.save()
            canvas.translate((width - s) / 2f, (height - s) / 2f)
            fill.color = if (chosen) Color.WHITE else Color.parseColor("#D8DDF0")
            canvas.drawPath(path, fill)
            canvas.restore()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val parentCap = MeasureSpec.getSize(heightMeasureSpec)
        val cap = if (parentCap > 0) min(parentCap, maxHeightPx) else maxHeightPx

        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST)
        )
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val THUMB_W_DP = 92
        const val THUMB_H_DP = 62
    }
}
