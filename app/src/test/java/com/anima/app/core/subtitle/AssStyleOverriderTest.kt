package com.anima.app.core.subtitle

import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import com.anima.app.core.model.SubtitleStyleConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssStyleOverriderTest {

    private val sampleAss = """
        [Script Info]
        Title: Test Anime

        [V4+ Styles]
        Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
        Style: Default,Arial,22,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,10,10,24,1
        Style: Sign_Poster,Impact,36,&H0000FFFF,&H000000FF,&H00000000,&H00000000,-1,0,0,0,100,100,0,0,1,3,0,8,10,10,10,1

        [Events]
        Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
        Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,{\fnComic Sans MS\c&H00FF00&\pos(320,200)}Hello world!
        Dialogue: 0,0:00:02.00,0:00:05.00,Sign_Poster,,0,0,0,,{\pos(640,120)\c&H00FFAA&}CAFE SIGN
    """.trimIndent()

    @Test
    fun nativeModeLeavesBytesUntouched() {
        val raw = sampleAss.toByteArray(Charsets.UTF_8)
        val out = AssStyleOverrider.applyOverride(
            rawBytes = raw,
            config = SubtitleStyleConfig(assOverrideMode = AssOverrideMode.NATIVE),
        )
        assertArrayEquals(raw, out)
    }

    @Test
    fun dialogueOnlyModifiesDefaultStyleWhilePreservingSignsAndTypesetting() {
        val raw = sampleAss.toByteArray(Charsets.UTF_8)
        val config = SubtitleStyleConfig(
            font = SubtitleFontOption.GANDHI_SANS,
            color = SubtitleColorOption.RETRO_YELLOW,
            outlineWidthPx = 2.5f,
            dropShadowEnabled = true,
            backgroundOpacity = 0.5f,
            assOverrideMode = AssOverrideMode.DIALOGUE_ONLY,
        )
        val result = String(AssStyleOverrider.applyOverride(raw, config), Charsets.UTF_8)

        assertTrue(result.contains("Style: Default,Gandhi Sans,22,&H0066E8FF"))
        assertTrue(result.contains(",3,2.5,0.0,"))
        // Sign_Poster style and Sign_Poster dialogue tags stay untouched
        assertTrue(result.contains("Style: Sign_Poster,Impact,36,&H0000FFFF"))
        assertTrue(result.contains("""Sign_Poster,,0,0,0,,{\pos(640,120)\c&H00FFAA&}CAFE SIGN"""))
        // Conflicting font/color stripped on Default dialogue while keeping \pos(320,200)
        assertFalse(result.contains("Comic Sans MS"))
        assertTrue(result.contains("""{\pos(320,200)}Hello world!"""))
    }

    @Test
    fun forceOverrideAllUniformlyRewritesAllStylesIncludingSigns() {
        val raw = sampleAss.toByteArray(Charsets.UTF_8)
        val config = SubtitleStyleConfig(
            font = SubtitleFontOption.ATKINSON,
            color = SubtitleColorOption.SOFT_WHITE,
            outlineWidthPx = 1.5f,
            dropShadowEnabled = false,
            backgroundOpacity = 0f,
            assOverrideMode = AssOverrideMode.FORCE_OVERRIDE_ALL,
        )
        val result = String(AssStyleOverrider.applyOverride(raw, config), Charsets.UTF_8)

        assertTrue(result.contains("Style: Default,Atkinson Hyperlegible,22,&H00EAEAEA"))
        assertTrue(result.contains("Style: Sign_Poster,Atkinson Hyperlegible,36,&H00EAEAEA"))
        assertFalse(result.contains("Impact"))
        assertFalse(result.contains("\\c&H00FFAA&"))
        assertTrue(result.contains("""{\pos(640,120)}CAFE SIGN"""))
    }
}
