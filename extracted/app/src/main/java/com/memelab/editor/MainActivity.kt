package com.memelab.editor

import android.content.ContentValues
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.app.AlertDialog
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.memelab.editor.export.ExportManager
import com.memelab.editor.ui.SaveIconDrawable
import com.memelab.editor.text.TextTool
import com.memelab.editor.tools.EraserPreview
import com.memelab.editor.ui.EraserDropdownPanel
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private lateinit var editor: MemeCanvasView
    private lateinit var brushSizeLabel: TextView
    private lateinit var captionSheet: LinearLayout
    private lateinit var colorSheet: LinearLayout
    private lateinit var layersPanel: LinearLayout
    private lateinit var layersListContainer: LinearLayout
    private lateinit var layersToggleButton: ImageButton
    private lateinit var activeColorButton: ImageButton
    private lateinit var opacityLabel: TextView
    private lateinit var opacitySeekBar: SeekBar
    private lateinit var brushSubBar: LinearLayout
    private lateinit var eraserSettingsBar: LinearLayout
    private lateinit var eraserPanel: EraserDropdownPanel
    private lateinit var eraserSummaryThumb: ImageView
    private lateinit var eraserSummaryName: TextView
    private lateinit var eraserSummaryDetail: TextView
    private lateinit var sizeSeekBar: SeekBar
    private lateinit var smoothLabel: TextView

    private var isUpdatingOpacityUi = false
    private var isSyncingSizeUi = false
    private var brushSizePx = 18

    private val toolButtons = mutableMapOf<EditorTool, ImageButton>()
    private val brushStyleButtons = mutableMapOf<BrushStyle, Button>()

    private val palette = intArrayOf(
        Color.WHITE,
        Color.BLACK,
        Color.parseColor("#FF3B30"),
        Color.parseColor("#FFCC00"),
        Color.parseColor("#34C759"),
        Color.parseColor("#00C7BE"),
        Color.parseColor("#0A84FF"),
        Color.parseColor("#FF2D55"),
        Color.parseColor("#FF9500"),
        Color.parseColor("#AF52DE")
    )

    private var selectedColor = Color.parseColor("#FF3B30")
    private var selectedTool = EditorTool.MOVE
    private var selectedBrushStyle = BrushStyle.PEN
    private var returnToColorPickerAfterSample = false

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                try {
                    contentResolver.openInputStream(it)?.use { stream ->
                        val bitmap = BitmapFactory.decodeStream(stream)

                        if (bitmap != null) {
                            editor.addImage(bitmap)
                            selectTool(EditorTool.MOVE)
                        } else {
                            Toast.makeText(
                                this,
                                "Couldn't decode that image",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Couldn't open that image",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bgDark = Color.parseColor("#0F1117")
        val surfaceDark = Color.parseColor("#181B24")
        val stageDark = Color.parseColor("#232734")
        val accentPurple = Color.parseColor("#7C3AED")

        window.statusBarColor = bgDark
        window.navigationBarColor = surfaceDark

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bgDark)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }

        val title = TextView(this).apply {
            text = "MemeLab"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        header.addView(
            title,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        header.addView(
            headerIconButton(
                R.drawable.ic_undo,
                "Undo",
                Color.parseColor("#262B3A")
            ) {
                editor.undo()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(36)).apply {
                    marginEnd = dp(6)
                }
            }
        )

        header.addView(
            headerIconButton(
                R.drawable.ic_redo,
                "Redo",
                Color.parseColor("#262B3A")
            ) {
                editor.redo()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(36)).apply {
                    marginEnd = dp(8)
                }
            }
        )

        header.addView(
            headerSaveButton(accentPurple) {
                exportImage()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(36))
            }
        )

        root.addView(header)

        editor = MemeCanvasView(this).apply {
            setColor(selectedColor)
            setTool(selectedTool)
            setBrushStyle(selectedBrushStyle)

            onLayersChanged = {
                refreshLayersPanel()
            }

            onCaptionTap = { index, _, _, _ ->
                val existing = editor.getCaptionAt(index)

                if (existing != null) {
                    TextTool.show(
                        activity = this@MainActivity,
                        existing = existing,
                        onFillColorChanged = { newColor ->
                            applySelectedColor(newColor)
                        }
                    ) { updated ->
                        editor.updateCaptionItemAt(index, updated)
                        selectTool(EditorTool.MOVE)
                    }
                }
            }

            onColorSampled = { sampledColor, finishedPicking ->
                applySelectedColor(sampledColor)

                if (finishedPicking) {
                    if (returnToColorPickerAfterSample) {
                        returnToColorPickerAfterSample = false
                        selectTool(EditorTool.BRUSH)
                        openColorSheet(sampledColor)
                    } else {
                        selectTool(EditorTool.BRUSH)
                    }
                }
            }
        }

        val canvasCard = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.WHITE)
            }

            clipToOutline = true

            addView(
                editor,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        captionSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(16).toFloat()

            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#141822"))
                setStroke(dp(1), Color.parseColor("#2E3548"))
            }

            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        colorSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(18).toFloat()

            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#171A22"))
                setStroke(dp(1), Color.parseColor("#32394D"))
            }

            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        layersPanel = buildLayersPanel()

        eraserPanel = EraserDropdownPanel(
            this,
            (resources.displayMetrics.heightPixels * 0.5f).toInt()
        ).apply {
            visibility = View.GONE

            onSettingsChanged = { newSettings ->
                editor.setEraserSettings(newSettings)
                refreshEraserSummary()
                syncSizeUi()
            }

            onClose = { hideEraserPanel() }
        }

        // Tapping the canvas dismisses the dropdown; the preset stays active.
        editor.setOnTouchListener { _, ev ->
            if (
                ev.actionMasked == MotionEvent.ACTION_DOWN &&
                eraserPanel.visibility == View.VISIBLE
            ) {
                hideEraserPanel()
            }
            false
        }

        val stage = FrameLayout(this).apply {
            setBackgroundColor(stageDark)
            setPadding(dp(12), dp(10), dp(12), dp(10))

            addView(
                canvasCard,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            addView(
                layersPanel,
                FrameLayout.LayoutParams(
                    dp(196),
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.END
                )
            )

            addView(
                colorSheet,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ).apply {
                    setMargins(dp(10), dp(10), dp(10), dp(10))
                }
            )

            addView(
                captionSheet,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                ).apply {
                    setMargins(dp(8), dp(8), dp(8), dp(8))
                }
            )

            addView(
                eraserPanel,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                ).apply {
                    setMargins(dp(8), dp(8), dp(8), dp(8))
                }
            )
        }

        root.addView(
            stage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surfaceDark)
            setPadding(0, dp(8), 0, dp(12))
        }

        brushSubBar = buildBrushSubBar()
        // Brush Studio is a floating panel over the canvas, not an inline toolbar.
        stage.addView(
            brushSubBar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { setMargins(dp(12), dp(8), dp(12), dp(12)) }
        )

        eraserSettingsBar = buildEraserSettingsBar()
        bottomPanel.addView(eraserSettingsBar)

        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(2), dp(16), dp(8))
        }

        brushSizeLabel = TextView(this).apply {
            text = "Size: 18px"
            textSize = 12f
            setTextColor(Color.parseColor("#C5CCE0"))
        }

        sizeRow.addView(
            brushSizeLabel,
            LinearLayout.LayoutParams(
                dp(100),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        sizeSeekBar = SeekBar(this).apply {
            max = 118
            progress = 16

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        s: SeekBar?,
                        p: Int,
                        fromUser: Boolean
                    ) {
                        if (isSyncingSizeUi) return

                        val px = p + 2

                        if (selectedTool == EditorTool.ERASER) {
                            editor.setEraserSize(px.toFloat())
                            eraserPanel.setSettings(editor.getEraserSettings())
                        } else {
                            brushSizePx = px
                            editor.setBrushSize(px.toFloat())
                        }

                        brushSizeLabel.text = sizeLabelText(px)
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                }
            )
        }

        sizeRow.addView(
            sizeSeekBar,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        bottomPanel.addView(sizeRow)

        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(12), dp(2), dp(12), dp(4))
            clipToPadding = false
        }

        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        activeColorButton = ImageButton(this).apply {
            contentDescription = "Color Picker"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))

            layoutParams = LinearLayout.LayoutParams(dp(44), dp(42)).apply {
                marginEnd = dp(8)
            }

            setOnClickListener {
                toggleColorSheet()
            }
        }

        toolRow.addView(activeColorButton)

        toolRow.addView(
            iconOnlyButton(
                R.drawable.ic_add_photo_plus,
                "Image"
            ) {
                imagePicker.launch("image/*")
            }
        )

        toolRow.addView(
            iconOnlyButton(
                R.drawable.ic_text,
                "Text"
            ) {
                hideEraserPanel()

                TextTool.show(
                    activity = this,
                    defaultColor = selectedColor,
                    onFillColorChanged = { newColor ->
                        applySelectedColor(newColor)
                    }
                ) { newCaption ->
                    editor.addCaptionItem(newCaption)
                    selectTool(EditorTool.MOVE)
                }
            }
        )

        val modeButtons = listOf(
            Pair(EditorTool.MOVE, R.drawable.ic_move),
            Pair(EditorTool.BRUSH, R.drawable.ic_brush),
            Pair(EditorTool.ERASER, R.drawable.ic_eraser)
        )

        modeButtons.forEach { (mode, iconRes) ->
            val btn = iconOnlyButton(iconRes, mode.name) {
                returnToColorPickerAfterSample = false

                if (mode == EditorTool.ERASER) {
                    onEraserButtonTapped()
                } else {
                    selectTool(mode)
                }
            }

            if (mode == EditorTool.ERASER) {
                // Holding the eraser button always opens the preset dropdown.
                btn.setOnLongClickListener {
                    returnToColorPickerAfterSample = false
                    selectTool(EditorTool.ERASER)
                    showEraserPanel()
                    true
                }
            }

            toolButtons[mode] = btn
            toolRow.addView(btn)
        }

        layersToggleButton = iconOnlyButton(
            R.drawable.ic_layers,
            "Layers"
        ) {
            toggleLayersPanel()
        }

        toolRow.addView(layersToggleButton)

        toolRow.addView(
            iconOnlyButton(
                R.drawable.ic_clear,
                "Clear"
            ) {
                editor.clearArtwork()
            }
        )

        toolScroll.addView(toolRow)
        bottomPanel.addView(toolScroll)

        root.addView(bottomPanel)

        setContentView(root)

        applySelectedColor(selectedColor)
        selectBrushStyle(selectedBrushStyle)
        selectTool(EditorTool.MOVE)
        refreshLayersPanel()
        refreshLayersToggleState()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val sysBars = insets.getInsets(WindowInsets.Type.systemBars())

                header.setPadding(
                    dp(16),
                    dp(10) + sysBars.top,
                    dp(16),
                    dp(10)
                )

                bottomPanel.setPadding(
                    0,
                    dp(8),
                    0,
                    dp(12) + sysBars.bottom
                )

                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { _, insets ->
                @Suppress("DEPRECATION")
                val topInset = insets.systemWindowInsetTop

                @Suppress("DEPRECATION")
                val bottomInset = insets.systemWindowInsetBottom

                header.setPadding(
                    dp(16),
                    dp(10) + topInset,
                    dp(16),
                    dp(10)
                )

                bottomPanel.setPadding(
                    0,
                    dp(8),
                    0,
                    dp(12) + bottomInset
                )

                insets
            }
        }
    }

    /**
     * Compact row shown under the canvas while the eraser tool is active: the
     * active preset's thumbnail and name. Tapping it opens the full dropdown.
     */
    private fun buildEraserSettingsBar(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(2), dp(16), dp(6))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(12), dp(6))
            isClickable = true
            contentDescription = "Eraser presets"

            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#232734"))
                setStroke(dp(1), Color.parseColor("#32394D"))
            }

            setOnClickListener { toggleEraserPanel() }
        }

        eraserSummaryThumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            clipToOutline = true

            background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(Color.parseColor("#2A2F40"))
            }
        }

        card.addView(eraserSummaryThumb, LinearLayout.LayoutParams(dp(54), dp(38)))

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
        }

        eraserSummaryName = TextView(this).apply {
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        eraserSummaryDetail = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#C5CCE0"))
        }

        texts.addView(eraserSummaryName)
        texts.addView(eraserSummaryDetail)

        card.addView(
            texts,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        card.addView(
            TextView(this).apply {
                text = "Presets ▴"
                textSize = 12f
                setTextColor(Color.parseColor("#B79CFF"))
            }
        )

        container.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        refreshEraserSummary()

        return container
    }

    private fun refreshEraserSummary() {
        val s = editor.getEraserSettings()
        val density = resources.displayMetrics.density

        val thumb = EraserPreview.render(s, dp(54), dp(38), density)
        eraserSummaryThumb.setImageBitmap(thumb)

        eraserSummaryName.text = "${s.type.label} eraser"

        val parts = mutableListOf("${s.size.toInt()}px", "${s.opacity}%")
        if (s.type.usesShape) parts.add(s.shape.label)

        eraserSummaryDetail.text = parts.joinToString(" · ")
    }

    private fun showEraserPanel() {
        layersPanel.visibility = View.GONE
        refreshLayersToggleState()
        colorSheet.visibility = View.GONE
        captionSheet.visibility = View.GONE

        eraserPanel.setSettings(editor.getEraserSettings())
        eraserPanel.visibility = View.VISIBLE
    }

    private fun hideEraserPanel() {
        if (::eraserPanel.isInitialized) {
            eraserPanel.visibility = View.GONE
        }
    }

    private fun toggleEraserPanel() {
        if (eraserPanel.visibility == View.VISIBLE) {
            hideEraserPanel()
        } else {
            showEraserPanel()
        }
    }

    private fun onEraserButtonTapped() {
        if (selectedTool != EditorTool.ERASER) {
            selectTool(EditorTool.ERASER)
            showEraserPanel()
        } else {
            toggleEraserPanel()
        }
    }

    private fun sizeLabelText(px: Int): String =
        if (selectedTool == EditorTool.ERASER) "Eraser: ${px}px" else "Size: ${px}px"

    /** Points the shared size slider at the active tool's own size. */
    private fun syncSizeUi() {
        if (!::sizeSeekBar.isInitialized) return

        val px = if (selectedTool == EditorTool.ERASER) {
            editor.getEraserSettings().size.toInt()
        } else {
            brushSizePx
        }.coerceIn(2, 120)

        isSyncingSizeUi = true
        sizeSeekBar.progress = px - 2
        isSyncingSizeUi = false

        brushSizeLabel.text = sizeLabelText(px)
    }

    private fun headerIconButton(
        iconResId: Int,
        contentDesc: String,
        bgColor: Int,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            contentDescription = contentDesc
            setImageResource(iconResId)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            imageTintList = ColorStateList.valueOf(Color.WHITE)

            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.WHITE)
            }

            backgroundTintList = ColorStateList.valueOf(bgColor)
            setPadding(dp(8), dp(8), dp(8), dp(8))

            setOnClickListener {
                action()
            }
        }

    private fun headerSaveButton(
        bgColor: Int,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            contentDescription = "Save"
            setImageDrawable(
                SaveIconDrawable(Color.WHITE, dp(18).toFloat())
            )
            scaleType = ImageView.ScaleType.CENTER_INSIDE

            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(bgColor)
            }

            setPadding(dp(8), dp(8), dp(8), dp(8))

            setOnClickListener {
                action()
            }
        }

    private fun toggleColorSheet() {
        if (colorSheet.visibility == View.VISIBLE) {
            colorSheet.visibility = View.GONE
        } else {
            openColorSheet(selectedColor)
        }
    }

    private fun openColorSheet(initialColor: Int) {
        hideEraserPanel()
        layersPanel.visibility = View.GONE
        refreshLayersToggleState()
        captionSheet.visibility = View.GONE

        var currentColor = Color.rgb(
            Color.red(initialColor),
            Color.green(initialColor),
            Color.blue(initialColor)
        )

        var modeHsb = true

        colorSheet.removeAllViews()
        colorSheet.visibility = View.VISIBLE

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val closeBtn = Button(this).apply {
            text = "×"
            textSize = 16f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(
                Color.parseColor("#262B3A")
            )
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)

            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))

            setOnClickListener {
                colorSheet.visibility = View.GONE
            }
        }

        topBar.addView(closeBtn)

        topBar.addView(
            TextView(this).apply {
                text = "Color"
                textSize = 16f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            },
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        val confirmBtn = Button(this).apply {
            text = "✓"
            textSize = 16f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(
                Color.parseColor("#7C3AED")
            )
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)

            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))

            setOnClickListener {
                applySelectedColor(currentColor)
                colorSheet.visibility = View.GONE
            }
        }

        topBar.addView(confirmBtn)
        colorSheet.addView(topBar)

        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val swatchStripButton = Button(this).apply {
            text = "•••"
            textSize = 12f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(
                Color.parseColor("#262B3A")
            )
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)

            layoutParams = LinearLayout.LayoutParams(dp(42), dp(36)).apply {
                marginEnd = dp(10)
            }
        }

        previewRow.addView(swatchStripButton)

        val previewBox = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginEnd = dp(10)
            }
        }

        previewRow.addView(previewBox)

        val eyedropperPickBtn = ImageButton(this).apply {
            contentDescription = "Sample from canvas"
            setImageResource(R.drawable.ic_eyedropper)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            imageTintList = ColorStateList.valueOf(Color.WHITE)

            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#262B3A"))
            }

            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(36))

            setOnClickListener {
                colorSheet.visibility = View.GONE
                returnToColorPickerAfterSample = true
                selectTool(EditorTool.EYEDROPPER)
            }
        }

        previewRow.addView(eyedropperPickBtn)
        colorSheet.addView(previewRow)

        val quickSwatchesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        colorSheet.addView(quickSwatchesRow)

        val wheelView = ColorWheelDiamondView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(196),
                dp(196)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }

        colorSheet.addView(wheelView)

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val hsbTab = TextView(this).apply {
            text = "HSB"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }

        val rgbTab = TextView(this).apply {
            text = "RGB"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }

        tabRow.addView(hsbTab)
        tabRow.addView(rgbTab)
        colorSheet.addView(tabRow)

        data class ChannelControl(
            val row: LinearLayout,
            val label: TextView,
            val minusBtn: Button,
            val seekBar: SeekBar,
            val valueText: TextView,
            val plusBtn: Button
        )

        fun makeChannelRow(
            initialTitle: String,
            maxVal: Int
        ): ChannelControl {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(4)
                }
            }

            val label = TextView(this).apply {
                text = initialTitle
                textSize = 12f
                setTextColor(Color.WHITE)
            }

            val minusBtn = Button(this).apply {
                text = "−"
                textSize = 14f
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)

                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }

            val seekBar = SeekBar(this).apply {
                max = maxVal
            }

            val valueText = TextView(this).apply {
                text = "0"
                textSize = 12f
                gravity = Gravity.END
                setTextColor(Color.WHITE)
            }

            val plusBtn = Button(this).apply {
                text = "+"
                textSize = 14f
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)

                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }

            row.addView(
                label,
                LinearLayout.LayoutParams(
                    dp(26),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            row.addView(minusBtn)

            row.addView(
                seekBar,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            row.addView(
                valueText,
                LinearLayout.LayoutParams(
                    dp(34),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            row.addView(plusBtn)

            return ChannelControl(
                row,
                label,
                minusBtn,
                seekBar,
                valueText,
                plusBtn
            )
        }

        val ch1 = makeChannelRow("H", 360)
        val ch2 = makeChannelRow("S", 100)
        val ch3 = makeChannelRow("B", 100)

        colorSheet.addView(ch1.row)
        colorSheet.addView(ch2.row)
        colorSheet.addView(ch3.row)

        var syncLock = false

        fun updatePreviewAndTabs() {
            previewBox.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(currentColor)
                setStroke(dp(2), Color.WHITE)
            }

            hsbTab.setTextColor(
                if (modeHsb) Color.WHITE
                else Color.parseColor("#7D86A1")
            )

            rgbTab.setTextColor(
                if (!modeHsb) Color.WHITE
                else Color.parseColor("#7D86A1")
            )
        }

        fun syncControlsFromColor(col: Int) {
            if (syncLock) return

            syncLock = true

            val hsv = FloatArray(3)
            Color.colorToHSV(col, hsv)

            wheelView.setHsv(hsv[0], hsv[1], hsv[2])

            if (modeHsb) {
                ch1.label.text = "H"
                ch2.label.text = "S"
                ch3.label.text = "B"

                ch1.seekBar.max = 360
                ch2.seekBar.max = 100
                ch3.seekBar.max = 100

                val hVal = hsv[0].roundToInt().coerceIn(0, 360)
                val sVal = (hsv[1] * 100f).roundToInt().coerceIn(0, 100)
                val bVal = (hsv[2] * 100f).roundToInt().coerceIn(0, 100)

                ch1.seekBar.progress = hVal
                ch2.seekBar.progress = sVal
                ch3.seekBar.progress = bVal

                ch1.valueText.text = hVal.toString()
                ch2.valueText.text = sVal.toString()
                ch3.valueText.text = bVal.toString()
            } else {
                ch1.label.text = "R"
                ch2.label.text = "G"
                ch3.label.text = "B"

                ch1.seekBar.max = 255
                ch2.seekBar.max = 255
                ch3.seekBar.max = 255

                val rVal = Color.red(col)
                val gVal = Color.green(col)
                val bVal = Color.blue(col)

                ch1.seekBar.progress = rVal
                ch2.seekBar.progress = gVal
                ch3.seekBar.progress = bVal

                ch1.valueText.text = rVal.toString()
                ch2.valueText.text = gVal.toString()
                ch3.valueText.text = bVal.toString()
            }

            updatePreviewAndTabs()
            syncLock = false
        }

        fun applyChannelsToColor() {
            if (syncLock) return

            currentColor = if (modeHsb) {
                Color.HSVToColor(
                    floatArrayOf(
                        ch1.seekBar.progress.toFloat(),
                        ch2.seekBar.progress / 100f,
                        ch3.seekBar.progress / 100f
                    )
                )
            } else {
                Color.rgb(
                    ch1.seekBar.progress,
                    ch2.seekBar.progress,
                    ch3.seekBar.progress
                )
            }

            syncControlsFromColor(currentColor)
        }

        wheelView.onColorChanged = { picked ->
            if (!syncLock) {
                currentColor = picked
                syncControlsFromColor(currentColor)
            }
        }

        fun bindChannelListeners(ctrl: ChannelControl) {
            ctrl.seekBar.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        s: SeekBar?,
                        p: Int,
                        fromUser: Boolean
                    ) {
                        if (syncLock) return

                        ctrl.valueText.text = p.toString()
                        applyChannelsToColor()
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                }
            )

            ctrl.minusBtn.setOnClickListener {
                ctrl.seekBar.progress =
                    (ctrl.seekBar.progress - 1).coerceAtLeast(0)
            }

            ctrl.plusBtn.setOnClickListener {
                ctrl.seekBar.progress =
                    (ctrl.seekBar.progress + 1).coerceAtMost(ctrl.seekBar.max)
            }
        }

        bindChannelListeners(ch1)
        bindChannelListeners(ch2)
        bindChannelListeners(ch3)

        hsbTab.setOnClickListener {
            modeHsb = true
            syncControlsFromColor(currentColor)
        }

        rgbTab.setOnClickListener {
            modeHsb = false
            syncControlsFromColor(currentColor)
        }

        palette.forEach { preset ->
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(preset)
                    setStroke(dp(1), Color.parseColor("#6E7794"))
                }

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    dp(22),
                    1f
                ).apply {
                    marginEnd = dp(3)
                }

                setOnClickListener {
                    currentColor = preset
                    syncControlsFromColor(currentColor)
                }
            }

            quickSwatchesRow.addView(dot)
        }

        swatchStripButton.setOnClickListener {
            quickSwatchesRow.visibility =
                if (quickSwatchesRow.visibility == View.VISIBLE) {
                    View.GONE
                } else {
                    View.VISIBLE
                }
        }

        syncControlsFromColor(currentColor)
    }

    private fun toggleLayersPanel() {
        val show = layersPanel.visibility != View.VISIBLE

        if (show) {
            hideEraserPanel()
            colorSheet.visibility = View.GONE
            captionSheet.visibility = View.GONE
        }

        layersPanel.visibility = if (show) View.VISIBLE else View.GONE

        if (show) {
            refreshLayersPanel()
        }

        refreshLayersToggleState()
    }

    private fun refreshLayersToggleState() {
        val isOpen = layersPanel.visibility == View.VISIBLE

        layersToggleButton.backgroundTintList =
            ColorStateList.valueOf(
                if (isOpen) Color.parseColor("#7C3AED")
                else Color.parseColor("#262B3A")
            )

        layersToggleButton.imageTintList =
            ColorStateList.valueOf(
                if (isOpen) Color.WHITE
                else Color.parseColor("#D8DDF0")
            )
    }

    private fun buildBrushSubBar(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(6), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#202433")); cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#39445C"))
            }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = "Brush Studio"; textSize = 14f; setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE); setPadding(dp(4), dp(2), dp(4), dp(5))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "×"; textSize = 22f; setTextColor(Color.WHITE)
                    setPadding(dp(12), 0, dp(8), dp(4))
                    setOnClickListener { brushSubBar.visibility = View.GONE }
                })
            })
            addView(TextView(this@MainActivity).apply {
                text = "━━━━━━  〰  ━━━━━━"; textSize = 22f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE); setPadding(dp(8), dp(2), dp(8), dp(8))
                background = GradientDrawable().apply { setColor(Color.parseColor("#30364A")); cornerRadius = dp(10).toFloat() }
            })
            val styles = listOf(
                BrushStyle.PEN to "Pen", BrushStyle.PENCIL to "Pencil", BrushStyle.MARKER to "Marker",
                BrushStyle.AIRBRUSH to "Airbrush", BrushStyle.NEON to "Neon", BrushStyle.CHALK to "Chalk",
                BrushStyle.CALLIGRAPHY to "Calligraphy", BrushStyle.SOFT to "Soft"
            )
            val scroll = HorizontalScrollView(this@MainActivity).apply { isHorizontalScrollBarEnabled = false }
            val styleRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            styles.forEach { (style, label) ->
                val btn = Button(this@MainActivity).apply {
                    text = label; textSize = 10f; isAllCaps = false; minWidth = 0; minimumWidth = 0
                    minimumHeight = dp(34); setPadding(dp(8), 0, dp(8), 0)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { marginEnd = dp(5) }
                    setOnClickListener { selectBrushStyle(style) }
                }
                brushStyleButtons[style] = btn; styleRow.addView(btn)
            }
            scroll.addView(styleRow); addView(scroll)

            fun addControl(label: String, initial: Int, maxValue: Int, setter: (Int) -> Unit) {
                val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val labelView = TextView(this@MainActivity).apply { text = "$label: $initial%"; textSize = 11f; setTextColor(Color.parseColor("#D7DCEF")); layoutParams = LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT) }
                val slider = SeekBar(this@MainActivity).apply {
                    this.max = maxValue; progress = initial
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { labelView.text = "$label: $p%"; if (fromUser) setter(p) }
                        override fun onStartTrackingTouch(sb: SeekBar?) {}
                        override fun onStopTrackingTouch(sb: SeekBar?) {}
                    })
                }
                row.addView(labelView); row.addView(slider, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); addView(row)
            }
            addControl("Size", 18, 120) { editor.setBrushSize(it.toFloat()) }
            addControl("Opacity", 100, 100) { editor.setBrushOpacity(it) }
            addControl("Hardness", 85, 100) { editor.setBrushHardness(it) }

            val smoothRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            smoothLabel = TextView(this@MainActivity).apply { text = "Smooth: 55%"; textSize = 11f; setTextColor(Color.parseColor("#C5CCE0")); layoutParams = LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT) }
            smoothRow.addView(smoothLabel)
            smoothRow.addView(SeekBar(this@MainActivity).apply {
                max = 90; progress = 55
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { smoothLabel.text = "Smooth: $p%"; editor.setStrokeSmoothing(p / 100f) }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(smoothRow)
        }

    private fun selectBrushStyle(style: BrushStyle) {
        selectedBrushStyle = style
        editor.setBrushStyle(style)

        brushStyleButtons.forEach { (item, btn) ->
            val active = item == style

            btn.backgroundTintList = ColorStateList.valueOf(
                if (active) Color.parseColor("#7C3AED")
                else Color.parseColor("#262B3A")
            )

            btn.setTextColor(
                if (active) Color.WHITE
                else Color.parseColor("#C5CCE0")
            )
        }
    }

    private fun buildLayersPanel(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(14).toFloat()

            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#E81B1F2B"))
                setStroke(dp(1), Color.parseColor("#353C52"))
            }

            setPadding(dp(8), dp(8), dp(8), dp(8))

            val topBar = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
            }

            topBar.addView(
                Button(this@MainActivity).apply {
                    text = "+"
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    backgroundTintList = ColorStateList.valueOf(
                        Color.parseColor("#2A3042")
                    )
                    minimumWidth = 0
                    minWidth = 0
                    minimumHeight = 0
                    minHeight = 0
                    setPadding(0, 0, 0, 0)

                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        dp(32),
                        1f
                    ).apply {
                        marginEnd = dp(4)
                    }

                    setOnClickListener {
                        editor.addBlankPaintLayer()
                    }
                }
            )

            topBar.addView(
                Button(this@MainActivity).apply {
                    text = "Del"
                    textSize = 11f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    backgroundTintList = ColorStateList.valueOf(
                        Color.parseColor("#2A3042")
                    )
                    minimumWidth = 0
                    minWidth = 0
                    minimumHeight = 0
                    minHeight = 0
                    setPadding(0, 0, 0, 0)

                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        dp(32),
                        1f
                    ).apply {
                        marginEnd = dp(4)
                    }

                    setOnClickListener {
                        editor.deleteActiveLayer()
                    }
                }
            )

            topBar.addView(
                Button(this@MainActivity).apply {
                    text = "×"
                    textSize = 14f
                    setTextColor(Color.parseColor("#C5CCE0"))
                    backgroundTintList = ColorStateList.valueOf(
                        Color.parseColor("#222736")
                    )
                    minimumWidth = 0
                    minWidth = 0
                    minimumHeight = 0
                    minHeight = 0
                    setPadding(0, 0, 0, 0)

                    layoutParams = LinearLayout.LayoutParams(
                        dp(32),
                        dp(32)
                    )

                    setOnClickListener {
                        visibility = View.GONE
                        refreshLayersToggleState()
                    }
                }
            )

            addView(topBar)

            val scroll = ScrollView(this@MainActivity).apply {
                isVerticalScrollBarEnabled = false

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }

            layersListContainer = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
            }

            scroll.addView(layersListContainer)
            addView(scroll)

            val bottomControls = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(2))

                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(Color.parseColor("#131620"))
                }
            }

            opacityLabel = TextView(this@MainActivity).apply {
                text = "Opacity: 100%"
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(dp(4), 0, dp(4), dp(2))
            }

            bottomControls.addView(opacityLabel)

            opacitySeekBar = SeekBar(this@MainActivity).apply {
                max = 100
                progress = 100

                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            s: SeekBar?,
                            p: Int,
                            fromUser: Boolean
                        ) {
                            if (isUpdatingOpacityUi) return

                            opacityLabel.text = "Opacity: $p%"
                            editor.setActiveLayerOpacity(p / 100f)
                        }

                        override fun onStartTrackingTouch(s: SeekBar?) {}
                        override fun onStopTrackingTouch(s: SeekBar?) {}
                    }
                )
            }

            bottomControls.addView(opacitySeekBar)
            addView(bottomControls)
        }

    private fun refreshLayersPanel() {
        layersListContainer.removeAllViews()

        val items = editor.getLayerStackTopToBottom()
        val activeIdx = editor.activeLayerIndex

        isUpdatingOpacityUi = true

        val activeOpacityPct = (
            (editor.getActiveLayerOpacity() ?: 1f) * 100f
        ).toInt().coerceIn(0, 100)

        opacitySeekBar.progress = activeOpacityPct
        opacityLabel.text = "Opacity: $activeOpacityPct%"

        isUpdatingOpacityUi = false

        if (items.isEmpty()) {
            layersListContainer.addView(
                TextView(this).apply {
                    text = "No layers"
                    textSize = 12f
                    setTextColor(Color.parseColor("#8D96B2"))
                    setPadding(dp(6), dp(12), dp(6), dp(12))
                }
            )

            return
        }

        items.forEach { info ->
            val isSelected = info.index == activeIdx

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))

                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()

                    setColor(
                        if (isSelected) Color.parseColor("#352B52")
                        else Color.parseColor("#242938")
                    )

                    setStroke(
                        if (isSelected) dp(2) else dp(1),
                        if (isSelected) Color.parseColor("#9F67FF")
                        else Color.parseColor("#343B50")
                    )
                }

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }

                setOnClickListener {
                    editor.selectLayer(info.index)
                }
            }

            val eyeBtn = TextView(this).apply {
                text = if (info.visible) "👁" else "—"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(
                    if (info.visible) Color.WHITE
                    else Color.parseColor("#6F7791")
                )

                layoutParams = LinearLayout.LayoutParams(dp(26), dp(36))

                setOnClickListener {
                    editor.toggleLayerVisibility(info.index)
                }
            }

            card.addView(eyeBtn)

            val thumbBox = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(6).toFloat()
                    setColor(Color.WHITE)
                }

                clipToOutline = true

                layoutParams = LinearLayout.LayoutParams(
                    dp(44),
                    dp(44)
                ).apply {
                    marginEnd = dp(8)
                }
            }

            thumbBox.addView(
                ImageView(this).apply {
                    setImageBitmap(info.thumbnail)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    alpha = if (info.visible) 1f else 0.35f
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            card.addView(thumbBox)

            val metaCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            metaCol.addView(
                TextView(this).apply {
                    text = info.title
                    textSize = 12f
                    setTypeface(
                        null,
                        if (isSelected) Typeface.BOLD else Typeface.NORMAL
                    )
                    setTextColor(Color.WHITE)
                }
            )

            metaCol.addView(
                TextView(this).apply {
                    text = "${info.kind} · ${(info.opacity * 100f).toInt()}%${if (info.locked) " · Locked" else ""}"
                    textSize = 10f
                    setTextColor(Color.parseColor("#A7B0CA"))
                }
            )

            card.addView(metaCol)

            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            fun actionButton(label: String, action: () -> Unit) {
                actions.addView(Button(this).apply {
                    text = label
                    textSize = 9f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    backgroundTintList = ColorStateList.valueOf(Color.parseColor("#30384B"))
                    minimumWidth = 0; minWidth = 0; minimumHeight = 0; minHeight = 0
                    setPadding(dp(2), 0, dp(2), 0)
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(28)).apply { bottomMargin = dp(2) }
                    setOnClickListener { action() }
                })
            }
            actionButton(if (info.locked) "Unlock" else "Lock") {
                editor.setLayerLocked(info.index, !info.locked)
            }
            actionButton("Rename") {
                val edit = EditText(this).apply {
                    setText(info.title)
                    setSelection(text.length)
                    setSingleLine(true)
                }
                AlertDialog.Builder(this)
                    .setTitle("Rename layer")
                    .setView(edit)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Save") { _, _ -> editor.renameLayer(info.index, edit.text.toString()) }
                    .show()
            }
            actionButton("Copy") { editor.duplicateLayer(info.index) }
            actionButton("↑") { if (info.index < editor.layerCount() - 1) editor.moveLayer(info.index, info.index + 1) }
            actionButton("↓") { if (info.index > 0) editor.moveLayer(info.index, info.index - 1) }
            card.addView(actions)
            layersListContainer.addView(card)
        }
    }

    private fun openCaptionSheet(
        editingIndex: Int?,
        initialText: String,
        initialColor: Int,
        initialScale: Float
    ) {
        colorSheet.visibility = View.GONE

        var activeColor: Int = initialColor
        var activeScale: Float = initialScale.coerceIn(0.5f, 2.0f)

        captionSheet.removeAllViews()
        captionSheet.visibility = View.VISIBLE

        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        topHeader.addView(
            TextView(this).apply {
                text = if (editingIndex == null) "New Caption" else "Edit Caption"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            },
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        topHeader.addView(
            Button(this).apply {
                text = "Close"
                textSize = 11f
                isAllCaps = false
                maxLines = 1
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(dp(10), 0, dp(10), 0)
                setTextColor(Color.parseColor("#C5CCE0"))
                backgroundTintList = ColorStateList.valueOf(
                    Color.parseColor("#242938")
                )

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(30)
                )

                setOnClickListener {
                    captionSheet.visibility = View.GONE
                }
            }
        )

        captionSheet.addView(topHeader)

        val previewBox = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#232734"))
            }

            setPadding(dp(12), dp(10), dp(12), dp(10))

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val previewText = TextView(this).apply {
            gravity = Gravity.CENTER
            text = if (initialText.isBlank()) {
                "PREVIEW TEXT"
            } else {
                initialText.uppercase()
            }

            textSize = 18f * activeScale
            setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD))
            setTextColor(activeColor)
            setShadowLayer(4f, 0f, 3f, Color.BLACK)
        }

        previewBox.addView(
            previewText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        captionSheet.addView(previewBox)

        val input = EditText(this).apply {
            hint = "Write your caption..."
            setText(initialText)
            setSelection(text.length)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7D86A1"))
            setPadding(dp(12), dp(10), dp(12), dp(10))

            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#0F1117"))
                setStroke(dp(1), Color.parseColor("#3B445E"))
            }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }

            addTextChangedListener(
                object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?,
                        start: Int,
                        count: Int,
                        after: Int
                    ) {}

                    override fun onTextChanged(
                        s: CharSequence?,
                        start: Int,
                        before: Int,
                        count: Int
                    ) {
                        val str = s?.toString()?.trim().orEmpty()

                        previewText.text = if (str.isEmpty()) {
                            "PREVIEW TEXT"
                        } else {
                            str.uppercase()
                        }
                    }

                    override fun afterTextChanged(s: Editable?) {}
                }
            )
        }

        captionSheet.addView(input)

        val colorScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val sheetDots = mutableListOf<Pair<Int, View>>()

        fun refreshSheetDots() {
            sheetDots.forEach { (hexColor, dot) ->
                val isSelected = hexColor == activeColor

                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(hexColor)

                    setStroke(
                        if (isSelected) dp(3) else dp(1),
                        if (isSelected) Color.WHITE
                        else Color.parseColor("#4D5670")
                    )
                }

                dot.scaleX = if (isSelected) 1.12f else 1.0f
                dot.scaleY = if (isSelected) 1.12f else 1.0f
            }
        }

        palette.forEach { hexColor ->
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    dp(26),
                    dp(26)
                ).apply {
                    marginEnd = dp(8)
                }

                setOnClickListener {
                    activeColor = hexColor
                    previewText.setTextColor(activeColor)
                    refreshSheetDots()
                }
            }

            sheetDots.add(hexColor to dot)
            colorRow.addView(dot)
        }

        refreshSheetDots()
        colorScroll.addView(colorRow)
        captionSheet.addView(colorScroll)

        val scaleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val scaleLabel = TextView(this).apply {
            text = "Scale: ${(activeScale * 100f).toInt()}%"
            textSize = 11f
            setTextColor(Color.parseColor("#C5CCE0"))
        }

        scaleRow.addView(
            scaleLabel,
            LinearLayout.LayoutParams(
                dp(74),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val initialProgress = (
            (activeScale * 100f).toInt() - 50
        ).coerceIn(0, 150)

        scaleRow.addView(
            SeekBar(this).apply {
                max = 150
                progress = initialProgress

                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            s: SeekBar?,
                            p: Int,
                            fromUser: Boolean
                        ) {
                            val nextScale = (p + 50) / 100f

                            activeScale = nextScale
                            scaleLabel.text =
                                "Scale: ${(nextScale * 100f).toInt()}%"

                            previewText.textSize = 18f * nextScale
                        }

                        override fun onStartTrackingTouch(s: SeekBar?) {}
                        override fun onStopTrackingTouch(s: SeekBar?) {}
                    }
                )
            },
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        captionSheet.addView(scaleRow)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (editingIndex != null) {
            actions.addView(
                Button(this).apply {
                    text = "Delete"
                    textSize = 12f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    backgroundTintList = ColorStateList.valueOf(
                        Color.parseColor("#B91C1C")
                    )

                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(36)
                    ).apply {
                        marginEnd = dp(8)
                    }

                    setOnClickListener {
                        editor.removeElementAt(editingIndex)
                        captionSheet.visibility = View.GONE
                    }
                }
            )
        }

        actions.addView(
            Button(this).apply {
                text = if (editingIndex == null) {
                    "Add to Canvas"
                } else {
                    "Apply"
                }

                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(
                    Color.parseColor("#7C3AED")
                )

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    dp(36),
                    1f
                )

                setOnClickListener {
                    val cleaned = input.text.toString().trim()

                    if (cleaned.isNotEmpty()) {
                        if (editingIndex == null) {
                            editor.addCaption(
                                cleaned,
                                activeColor,
                                activeScale
                            )
                        } else {
                            editor.updateCaptionAt(
                                editingIndex,
                                cleaned.uppercase(),
                                activeColor,
                                activeScale
                            )
                        }

                        captionSheet.visibility = View.GONE
                        selectTool(EditorTool.MOVE)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Type a caption first",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )

        captionSheet.addView(actions)
    }

    private fun applySelectedColor(newColor: Int) {
        selectedColor = newColor

        editor.setColor(newColor)

        activeColorButton.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(newColor)
            setStroke(dp(2), Color.WHITE)
        }
    }

    private fun selectTool(tool: EditorTool) {
        selectedTool = tool
        editor.setTool(tool)

        // Brush tool opens/closes the floating Brush Studio; other tools dismiss it.
        if (tool != EditorTool.BRUSH) {
            brushSubBar.visibility = View.GONE
        } else {
            brushSubBar.visibility = if (brushSubBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        eraserSettingsBar.visibility =
            if (tool == EditorTool.ERASER) {
                View.VISIBLE
            } else {
                View.GONE
            }

        if (tool != EditorTool.ERASER) {
            hideEraserPanel()
        }

        syncSizeUi()

        toolButtons.forEach { (mode, button) ->
            val isActive = mode == tool

            button.backgroundTintList = ColorStateList.valueOf(
                if (isActive) Color.parseColor("#7C3AED")
                else Color.parseColor("#262B3A")
            )

            button.imageTintList = ColorStateList.valueOf(
                if (isActive) Color.WHITE
                else Color.parseColor("#D8DDF0")
            )
        }
    }

    private fun iconOnlyButton(
        iconResId: Int,
        contentDesc: String,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            contentDescription = contentDesc
            setImageResource(iconResId)
            scaleType = ImageView.ScaleType.CENTER_INSIDE

            imageTintList = ColorStateList.valueOf(
                Color.parseColor("#D8DDF0")
            )

            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.WHITE)
            }

            backgroundTintList = ColorStateList.valueOf(
                Color.parseColor("#262B3A")
            )

            setPadding(dp(10), dp(10), dp(10), dp(10))

            layoutParams = LinearLayout.LayoutParams(
                dp(44),
                dp(42)
            ).apply {
                marginEnd = dp(8)
            }

            setOnClickListener {
                action()
            }
        }

    private fun exportImage() {
        val bitmap = editor.exportBitmap(includeSelectionGuides = false)

        val saved = ExportManager.savePng(this, bitmap)

        Toast.makeText(
            this,
            if (saved) "Saved to Pictures/MemeLab" else "Export failed",
            if (saved) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        ).show()

        bitmap.recycle()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}