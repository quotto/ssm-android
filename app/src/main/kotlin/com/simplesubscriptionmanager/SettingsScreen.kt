package com.simplesubscriptionmanager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.simplesubscriptionmanager.domain.validateExchangeRate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsScreen(
    initialRate: Long,
    onSave: suspend (Long) -> Result<Unit>,
    onBack: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initialRate.toString()) }
    var rateError by rememberSaveable { mutableStateOf<String?>(null) }
    var saveError by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val rateDescription = stringResource(R.string.exchange_rate)
    val saveDescription = stringResource(R.string.save)
    val backDescription = stringResource(R.string.back)

    fun save() {
        val validated = validateExchangeRate(value)
        rateError = validated.exceptionOrNull()?.message
        saveError = false
        if (validated.isFailure) return

        saving = true
        scope.launch {
            val result = runCatching { onSave(validated.getOrThrow()) }
                .getOrElse { Result.failure(it) }
            withContext(Dispatchers.Main.immediate) {
                saving = false
                if (result.isSuccess) {
                    onBack()
                } else {
                    saveError = true
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .imePadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.settings),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag("settings_heading"),
        )
        TextField(
            value = value,
            onValueChange = { value = it; rateError = null; saveError = false },
            label = { Text(stringResource(R.string.exchange_rate)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = rateError != null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exchange_rate_input")
                .semantics { contentDescription = rateDescription },
        )
        rateError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("exchange_rate_error"),
            )
        }
        if (saveError) {
            Text(
                stringResource(R.string.settings_save_error),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("settings_save_error"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onBack,
                enabled = !saving,
                modifier = Modifier
                    .testTag("settings_back")
                    .semantics { contentDescription = backDescription },
            ) { Text(stringResource(R.string.back)) }
            Button(
                onClick = ::save,
                enabled = !saving,
                modifier = Modifier
                    .testTag("save_exchange_rate")
                    .semantics { contentDescription = saveDescription },
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
internal fun SettingsLoadingScreen() {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.settings),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag("settings_heading"),
        )
        Text(stringResource(R.string.settings_loading), modifier = Modifier.testTag("settings_loading"))
    }
}
