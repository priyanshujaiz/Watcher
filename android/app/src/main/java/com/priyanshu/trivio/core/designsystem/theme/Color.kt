package com.priyanshu.trivio.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Trivio palette. Light, calm and violet-led (from the Reference images).
 * Use these names in UI code instead of raw hex values.
 */
object TrivioColors {
    // Base
    val Canvas = Color(0xFFF5F5FA)      // app background (lavender white)
    val Surface = Color(0xFFFFFFFF)     // cards, sheets
    val Line = Color(0xFFE9E8F1)        // dividers, outlines, ring tracks

    // Text
    val Ink = Color(0xFF17162B)         // primary text
    val Muted = Color(0xFF6E6C85)       // secondary text
    val Faint = Color(0xFF9C9AB0)       // tertiary text, inactive icons

    // Brand
    val Violet = Color(0xFF6B4EF6)      // primary actions, highlights
    val VioletDeep = Color(0xFF5636E0)  // pressed / gradient end
    val VioletTint = Color(0xFFEEEBFE)  // chips, icon backgrounds

    // The interviewer orb
    val OrbLight = Color(0xFF9AAAF8)
    val OrbCore = Color(0xFF6079EC)
    val OrbDeep = Color(0xFF4A5DD6)
    val OrbGlow = Color(0xFFC9D2FA)

    // Feedback
    val Good = Color(0xFF23944F)
    val GoodTint = Color(0xFFE4F5EA)
    val Fair = Color(0xFFB86E00)
    val FairTint = Color(0xFFFFF1DA)
    val Weak = Color(0xFFD1435B)
    val WeakTint = Color(0xFFFDE8EC)
}
