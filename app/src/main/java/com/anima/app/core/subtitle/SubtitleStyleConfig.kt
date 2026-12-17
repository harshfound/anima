package com.anima.app.core.subtitle

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.anima.app.R
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption

object SubtitleFontResources {

    private val openSansFamily: FontFamily by lazy {
        FontFamily(
            Font(R.font.sub_open_sans_semibold, FontWeight.SemiBold, FontStyle.Normal),
            Font(R.font.sub_open_sans_semibold_italic, FontWeight.SemiBold, FontStyle.Italic),
        )
    }

    private val gandhiSansFamily: FontFamily by lazy {
        FontFamily(
            Font(R.font.sub_gandhi_sans_bold, FontWeight.Bold, FontStyle.Normal),
            Font(R.font.sub_gandhi_sans_bold_italic, FontWeight.Bold, FontStyle.Italic),
        )
    }

    private val firaSansFamily: FontFamily by lazy {
        FontFamily(
            Font(R.font.sub_fira_sans_semibold, FontWeight.SemiBold, FontStyle.Normal),
            Font(R.font.sub_fira_sans_semibold_italic, FontWeight.SemiBold, FontStyle.Italic),
        )
    }

    private val cabinFamily: FontFamily by lazy {
        FontFamily(
            Font(R.font.sub_cabin_bold, FontWeight.Bold, FontStyle.Normal),
            Font(R.font.sub_cabin_bold_italic, FontWeight.Bold, FontStyle.Italic),
        )
    }

    private val atkinsonFamily: FontFamily by lazy {
        FontFamily(
            Font(R.font.sub_atkinson_bold, FontWeight.Bold, FontStyle.Normal),
            Font(R.font.sub_atkinson_bold_italic, FontWeight.Bold, FontStyle.Italic),
        )
    }

    val bundledRawFontResources: List<Pair<String, Int>> = listOf(
        "OpenSans-SemiBold.ttf" to R.font.sub_open_sans_semibold,
        "OpenSans-SemiBoldItalic.ttf" to R.font.sub_open_sans_semibold_italic,
        "GandhiSans-Bold.otf" to R.font.sub_gandhi_sans_bold,
        "GandhiSans-BoldItalic.otf" to R.font.sub_gandhi_sans_bold_italic,
        "FiraSans-SemiBold.ttf" to R.font.sub_fira_sans_semibold,
        "FiraSans-SemiBoldItalic.ttf" to R.font.sub_fira_sans_semibold_italic,
        "Cabin-Bold.ttf" to R.font.sub_cabin_bold,
        "Cabin-BoldItalic.ttf" to R.font.sub_cabin_bold_italic,
        "AtkinsonHyperlegible-Bold.ttf" to R.font.sub_atkinson_bold,
        "AtkinsonHyperlegible-BoldItalic.ttf" to R.font.sub_atkinson_bold_italic,
    )

    fun fontFamilyFor(option: SubtitleFontOption): FontFamily = when (option) {
        SubtitleFontOption.OPEN_SANS -> openSansFamily
        SubtitleFontOption.GANDHI_SANS -> gandhiSansFamily
        SubtitleFontOption.FIRA_SANS -> firaSansFamily
        SubtitleFontOption.CABIN -> cabinFamily
        SubtitleFontOption.ATKINSON -> atkinsonFamily
        SubtitleFontOption.ROBOTO -> FontFamily.SansSerif
    }

    fun fontWeightFor(option: SubtitleFontOption): FontWeight = when (option) {
        SubtitleFontOption.OPEN_SANS, SubtitleFontOption.FIRA_SANS -> FontWeight.SemiBold
        SubtitleFontOption.GANDHI_SANS,
        SubtitleFontOption.CABIN,
        SubtitleFontOption.ATKINSON,
        SubtitleFontOption.ROBOTO,
        -> FontWeight.Bold
    }

    fun composeColorFor(option: SubtitleColorOption): Color = Color(option.argb)
}
