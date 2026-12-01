package com.memelab.editor.text

import android.graphics.Typeface
import java.io.File

object FontManager {

    const val DEFAULT_FONT_FAMILY = "sans-serif-black"

    val presetFonts = listOf(
        "sans-serif-black",
        "sans-serif",
        "sans-serif-condensed",
        "sans-serif-light",
        "serif",
        "serif-monospace",
        "monospace",
        "cursive"
    )

    fun defaultTypeface(): Typeface {
        return Typeface.create(
            DEFAULT_FONT_FAMILY,
            Typeface.BOLD
        )
    }

    fun getTypeface(
        family: String,
        bold: Boolean,
        italic: Boolean
    ): Typeface {

        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        val base = try {
            val file = File(family)

            if (file.exists() && file.isFile) {
                Typeface.createFromFile(file)
            } else {
                Typeface.create(family, Typeface.NORMAL)
            }
        } catch (_: Exception) {
            Typeface.create(
                DEFAULT_FONT_FAMILY,
                Typeface.NORMAL
            )
        }

        return Typeface.create(base, style)
    }
}