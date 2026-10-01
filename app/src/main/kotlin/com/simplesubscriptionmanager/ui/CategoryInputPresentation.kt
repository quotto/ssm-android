package com.simplesubscriptionmanager.ui

import androidx.compose.ui.graphics.Color
import com.simplesubscriptionmanager.domain.CATEGORY_COLORS
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DEFAULT_CATEGORY_COLOR
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class CategoryColorOption(
    val hex: String,
    val name: String,
    val isDefault: Boolean = false,
)

/** Categories that can be selected in subscription forms. The empty state is
 * represented by a null selected ID, so it is intentionally not an option. */
fun categorySelectionOptions(categories: List<Category>): List<Category> =
    categories.filter { it.id.isNotBlank() }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

/** Resolves a preset category without creating or guessing a category. */
fun resolvePresetCategoryId(categories: List<Category>, categoryName: String): String? =
    categories.firstOrNull { it.name == categoryName }?.id

fun resolveInitialCategoryId(
    categories: List<Category>,
    presetCategoryName: String?,
    existingCategoryId: String?,
    existingCategoryName: String?,
): String? = if (presetCategoryName != null) {
    resolvePresetCategoryId(categories, presetCategoryName)
} else {
    // Keep the foreign key while the Flow is loading (or after a transient
    // load failure); the UI can resolve it as soon as the master emits it.
    existingCategoryId ?: existingCategoryName?.let { resolvePresetCategoryId(categories, it) }
}

val CATEGORY_COLOR_OPTIONS = CATEGORY_COLORS.zip(
    listOf(
        "ブルーグレー", "ライトブルー", "ブルー", "シアン",
        "ティール", "ダークグリーン", "グリーン", "ライム",
        "インディゴ", "ディープパープル", "パープル", "ピンク",
        "ブラウン", "イエロー", "オレンジ", "レッド",
    ),
) { hex, name -> CategoryColorOption(hex, name, hex == DEFAULT_CATEGORY_COLOR) }

fun parseCategoryColor(hex: String): Color? {
    if (!hex.matches(Regex("#[0-9A-Fa-f]{6}"))) return null
    val rgb = hex.drop(1).toLongOrNull(16) ?: return null
    return Color(0xFF000000L or rgb)
}

fun categoryContentColor(background: Color): Color =
    if (contrastRatio(background, Color.Black) >= contrastRatio(background, Color.White)) Color.Black else Color.White

fun contrastRatio(first: Color, second: Color): Double {
    val lighter = max(relativeLuminance(first), relativeLuminance(second))
    val darker = min(relativeLuminance(first), relativeLuminance(second))
    return (lighter + 0.05) / (darker + 0.05)
}

private fun relativeLuminance(color: Color): Double =
    0.2126 * linearize(color.red.toDouble()) +
        0.7152 * linearize(color.green.toDouble()) +
        0.0722 * linearize(color.blue.toDouble())

private fun linearize(value: Double): Double =
    if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
