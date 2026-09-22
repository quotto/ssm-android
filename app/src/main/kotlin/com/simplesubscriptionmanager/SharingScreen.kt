package com.simplesubscriptionmanager

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.ui.MainViewModel
import kotlinx.coroutines.launch

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun SharingScreen(state: MainViewModel.SharingUiState, onStart: suspend () -> Result<Unit>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var agreed by remember { mutableStateOf(false) }
    fun openPolicy(url: String) {
        if (url.isNotBlank()) context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.sharing)) }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                state.role == SharingRole.OWNER -> Text(stringResource(R.string.sharing_owner_status))
                state.role == SharingRole.MEMBER -> Text(stringResource(R.string.sharing_member_status))
                else -> {
                    Text(stringResource(R.string.sharing_local_status), style = MaterialTheme.typography.titleMedium)
                    if (state.pending) Text(stringResource(R.string.sharing_pending))
                    Text(stringResource(R.string.sharing_consent_description))
                    PolicyLinks(::openPolicy)
                    Row(Modifier.fillMaxWidth()) {
                        Checkbox(checked = agreed, onCheckedChange = { agreed = it }, modifier = Modifier.testTag("sharing_consent_checkbox"))
                        Text(stringResource(R.string.sharing_consent_check), modifier = Modifier.padding(top = 12.dp))
                    }
                    val error = when (state.errorKind) {
                        MainViewModel.SharingStartError.EXPIRED -> stringResource(R.string.sharing_upload_expired)
                        MainViewModel.SharingStartError.API_FAILED -> stringResource(R.string.sharing_start_failed)
                        null -> state.error
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("sharing_start_error").semantics { liveRegion = LiveRegionMode.Polite }) }
                    Button(
                        onClick = { scope.launch { onStart() } },
                        enabled = agreed && !state.busy && BuildConfig.SHARING_TERMS_URL.isNotBlank() && BuildConfig.SHARING_PRIVACY_URL.isNotBlank(),
                        modifier = Modifier.testTag("sharing_start_button"),
                    ) {
                        if (state.busy) CircularProgressIndicator() else Text(stringResource(R.string.sharing_start))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PolicyLinks(openPolicy: (String) -> Unit) {
    TextButton(onClick = { openPolicy(BuildConfig.SHARING_TERMS_URL) }, enabled = BuildConfig.SHARING_TERMS_URL.isNotBlank()) {
        Text(stringResource(R.string.terms_of_use))
    }
    TextButton(onClick = { openPolicy(BuildConfig.SHARING_PRIVACY_URL) }, enabled = BuildConfig.SHARING_PRIVACY_URL.isNotBlank()) {
        Text(stringResource(R.string.privacy_policy))
    }
}
