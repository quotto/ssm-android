package com.simplesubscriptionmanager.domain

val CATEGORY_COLORS = listOf(
    "#EF5350",
    "#EC407A",
    "#AB47BC",
    "#5C6BC0",
    "#42A5F5",
    "#26C6DA",
    "#26A69A",
    "#66BB6A",
    "#9CCC65",
    "#FFCA28",
    "#FFA726",
    "#8D6E63",
    "#FFCDD2",
    "#F8BBD0",
    "#E1BEE7",
    "#C5CAE9",
    "#BBDEFB",
    "#B2EBF2",
    "#B2DFDB",
    "#C8E6C9",
    "#F0F4C3",
    "#FFF9C4",
    "#FFE0B2",
    "#D7CCC8",
)

const val DEFAULT_CATEGORY_COLOR = "#42A5F5"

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
