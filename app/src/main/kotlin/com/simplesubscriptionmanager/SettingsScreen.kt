package com.simplesubscriptionmanager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.simplesubscriptionmanager.domain.validateExchangeRate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.withFrameNanos

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun SettingsScreen(
    initialRate: Long,
    onSave: suspend (Long) -> Result<Unit>,
    onSaveSuccess: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initialRate.toString()) }
    var rateError by rememberSaveable { mutableStateOf<String?>(null) }
    var saveError by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var policyError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val rateFocusRequester = remember { FocusRequester() }
    val isDirty = value != initialRate.toString()
    val currentInputValid = validateExchangeRate(value).isSuccess
    var requestFocusAfterError by remember { mutableStateOf(false) }
    val exchangeRateAccessibilityDescription = stringResource(R.string.exchange_rate_accessibility)
    val saveDescription = stringResource(R.string.save)
    val saveErrorMessage = stringResource(R.string.settings_save_error)
    val context = androidx.compose.ui.platform.LocalContext.current
    fun openPolicy(url: String) {
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            .onFailure { policyError = true }
    }

    LaunchedEffect(requestFocusAfterError) {
        if (requestFocusAfterError) {
            withFrameNanos { }
            rateFocusRequester.requestFocus()
            requestFocusAfterError = false
        }
    }

    fun save() {
        val validated = validateExchangeRate(value)
        rateError = validated.exceptionOrNull()?.message
        saveError = false
        requestFocusAfterError = validated.isFailure
        if (!isDirty || validated.isFailure) return

        saving = true
        scope.launch {
            val result = runCatching { onSave(validated.getOrThrow()) }
                .getOrElse { Result.failure(it) }
            withContext(Dispatchers.Main.immediate) {
                saving = false
                if (result.isSuccess) {
                    onSaveSuccess()
                } else {
                    saveError = true
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.testTag("settings_top_bar").semantics {
                    this[UiDesignSemantics.ContainerColorRole] = "background"
                },
                title = { Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("settings_heading")) },
                actions = {
                    IconButton(
                        onClick = ::save,
                        enabled = !saving && isDirty && currentInputValid,
                        modifier = Modifier.testTag("save_exchange_rate").semantics { contentDescription = saveDescription },
                    ) {
                        if (saving) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Check, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) {
            if (saveError) {
                Text(
                    saveErrorMessage,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_save_error")
                        .semantics {
                            error(saveErrorMessage)
                            liveRegion = LiveRegionMode.Polite
                        },
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().then(
                        if (rateError != null) Modifier.testTag("exchange_rate_error") else Modifier,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FormLabel(
                        stringResource(R.string.exchange_rate),
                        modifier = Modifier.testTag("exchange_rate_label"),
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it; rateError = validateExchangeRate(it).exceptionOrNull()?.message; saveError = false },
                        label = null,
                        trailingIcon = { Text(stringResource(R.string.yen_suffix), color = MaterialTheme.colorScheme.onSurface) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = appOutlinedFieldColors(),
                        isError = rateError != null,
                        supportingText = rateError?.let { message ->
                            { FieldSupportingText(message, "exchange_rate_error_supporting") }
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .focusRequester(rateFocusRequester)
                            .testTag("exchange_rate_input")
                            .semantics {
                                contentDescription = exchangeRateAccessibilityDescription
                                this[UiDesignSemantics.Shape] = "rounded"
                                rateError?.let { message ->
                                    error(message)
                                    liveRegion = LiveRegionMode.Polite
                                }
                            },
                    )
                }
                HorizontalDivider(modifier = Modifier.testTag("settings_divider"))
                PolicyLinks(openPolicy = ::openPolicy)
                TextButton(onClick = onOpenLicenses, modifier = Modifier.testTag("open_source_licenses_link")) {
                    Text(stringResource(R.string.open_source_licenses))
                }
                if (policyError) Text(stringResource(R.string.external_link_error), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("settings_policy_error").semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun SettingsLoadingScreen(onOpenLicenses: () -> Unit) {
    var policyError by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun openPolicy(url: String) {
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            .onFailure { policyError = true }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("settings_heading")) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
            Text(stringResource(R.string.settings_loading), modifier = Modifier.testTag("settings_loading"))
            PolicyLinks(openPolicy = ::openPolicy)
            TextButton(onClick = onOpenLicenses, modifier = Modifier.testTag("open_source_licenses_link")) {
                Text(stringResource(R.string.open_source_licenses))
            }
            if (policyError) Text(stringResource(R.string.external_link_error), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("settings_policy_error").semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
