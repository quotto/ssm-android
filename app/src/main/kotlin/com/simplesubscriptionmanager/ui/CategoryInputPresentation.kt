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

val CATEGORY_COLOR_OPTIONS = CATEGORY_COLORS.zip(
    listOf(
        "レッド", "ピンク", "パープル", "インディゴ", "ブルー", "シアン",
        "ティール", "グリーン", "ライム", "イエロー", "オレンジ", "ブラウン",
        "パステルレッド", "パステルピンク", "パステルパープル", "パステルインディゴ", "パステルブルー", "パステルシアン",
        "パステルティール", "パステルグリーン", "パステルライム", "パステルイエロー", "パステルオレンジ", "パステルブラウン",
    ),
) { hex, name -> CategoryColorOption(hex, name, hex == DEFAULT_CATEGORY_COLOR) }

sealed interface CategoryInputResolution {
    val showsNewCategoryPalette: Boolean

    data object None : CategoryInputResolution {
        override val showsNewCategoryPalette = false
    }

    data class Existing(val category: Category) : CategoryInputResolution {
        override val showsNewCategoryPalette = false
    }

    data class New(val name: String, val color: String) : CategoryInputResolution {
        override val showsNewCategoryPalette = false
    }
}

fun filterCategoryCandidates(categories: List<Category>, query: String): List<Category> {
    val normalized = query.trimEnd()
    if (normalized.isBlank()) return emptyList()
    return categories
        .filter { it.name.contains(normalized, ignoreCase = true) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

fun resolveCategoryInput(
    categories: List<Category>,
    input: String,
): CategoryInputResolution {
    val normalized = input.trimEnd()
    if (normalized.isBlank()) return CategoryInputResolution.None
    val existing = categories.firstOrNull { it.name == normalized }
    return existing?.let(CategoryInputResolution::Existing)
        ?: CategoryInputResolution.New(normalized, DEFAULT_CATEGORY_COLOR)
}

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
