package com.simplesubscriptionmanager

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableStateOf
import com.simplesubscriptionmanager.ui.MainUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SharingRefreshScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun sharedListRefreshIsExplicitAndHiddenForLocalList() {
        var refreshes = 0
        val shared = mutableStateOf(true)
        composeRule.setContent {
            SubscriptionManagerTheme {
                ListScreen(
                    state = MainUiState(subscriptionsLoaded = true, categoriesLoaded = true),
                    shared = shared.value,
                    onRefresh = { refreshes++ },
                    onEdit = {}, onAdd = {}, onDelete = { Result.success(Unit) },
                    onDeleteSuccess = {}, onRetryCategories = {},
                )
            }
        }
        composeRule.onNodeWithTag("subscription_refresh").assertIsDisplayed().performClick()
        assertEquals(1, refreshes)

        composeRule.runOnIdle { shared.value = false }
        composeRule.onNodeWithTag("subscription_refresh").assertDoesNotExist()
    }
}
