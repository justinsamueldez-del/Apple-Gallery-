package com.example.glassgallery.util

import com.qmdeve.liquidglass.widget.LiquidGlassView

object GlassStyle {

    // ===== TUNE HERE (values are in dp; the library wants px so we convert) =====
    private const val BLUR_DP = 6f               // 0-50. Biggest GPU cost. Try 0, 4, 6, 8.
    private const val REFRACTION_HEIGHT_DP = 18f // 12-50. Thickness of the bending edge.
    private const val REFRACTION_OFFSET_DP = 60f // 20-120.
    private const val DISPERSION = 0.25f         // 0-1. Rainbow edge effect.
    private const val TINT_ALPHA = 0.08f         // 0-1. Slight white haze.

    fun apply(glass: LiquidGlassView, heightDp: Float) {
        val density = glass.resources.displayMetrics.density
        fun px(dp: Float) = dp * density

        glass.setCornerRadius(px(heightDp / 2f)) // half the height = perfect capsule/circle
        glass.setRefractionHeight(px(REFRACTION_HEIGHT_DP))
        glass.setRefractionOffset(px(REFRACTION_OFFSET_DP))
        glass.setDispersion(DISPERSION)
        glass.setBlurRadius(px(BLUR_DP))
        glass.setTintAlpha(TINT_ALPHA)
    }
}
