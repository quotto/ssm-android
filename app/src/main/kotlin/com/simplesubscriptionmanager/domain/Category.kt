package com.simplesubscriptionmanager.domain

val CATEGORY_COLORS = listOf(
    "#78909C",
    "#29B6F6",
    "#42A5F5",
    "#26C6DA",
    "#26A69A",
    "#43A047",
    "#66BB6A",
    "#9CCC65",
    "#5C6BC0",
    "#7E57C2",
    "#AB47BC",
    "#EC407A",
    "#8D6E63",
    "#FFCA28",
    "#FFA726",
    "#EF5350",
)

const val DEFAULT_CATEGORY_COLOR = "#42A5F5"

private val CATEGORY_LIST_BACKGROUND_COLORS = mapOf(
    "#EF5350" to "#FFCDD2",
    "#EC407A" to "#F8BBD0",
    "#AB47BC" to "#E1BEE7",
    "#5C6BC0" to "#C5CAE9",
    "#42A5F5" to "#BBDEFB",
    "#26C6DA" to "#B2EBF2",
    "#26A69A" to "#B2DFDB",
    "#66BB6A" to "#C8E6C9",
    "#9CCC65" to "#DDEFCB",
    "#FFCA28" to "#FFF9C4",
    "#FFA726" to "#FFE0B2",
    "#8D6E63" to "#D7CCC8",
    "#7E57C2" to "#D1C4E9",
    "#29B6F6" to "#B3E5FC",
    "#43A047" to "#A5D6A7",
    "#78909C" to "#CFD8DC",
)

fun categoryListBackgroundColor(color: String): String? =
    CATEGORY_LIST_BACKGROUND_COLORS[color.uppercase()]

class DuplicateCategoryNameException(cause: Throwable? = null) :
    IllegalArgumentException("同じカテゴリ名が登録されています", cause)

data class Category(
    val name: String,
    val color: String,
    val id: String = "",
)

fun validateCategory(category: Category): Result<Category> {
    val name = validateName(category.name).getOrElse { return Result.failure(it) }
    val color = category.color.uppercase()
    if (!color.matches(Regex("#[0-9A-F]{6}")) || color !in CATEGORY_COLORS) {
        return Result.failure(IllegalArgumentException("カテゴリカラーが不正です"))
    }
    return Result.success(category.copy(name = name, color = color))
}
