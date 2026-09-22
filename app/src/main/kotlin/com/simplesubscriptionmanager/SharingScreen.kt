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
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.ui.MainViewModel
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun SharingScreen(
    state: MainViewModel.SharingUiState,
    inviteToken: String? = null,
    invite: MainViewModel.InviteUiState = MainViewModel.InviteUiState(),
    onStart: suspend () -> Result<Unit> = { Result.success(Unit) },
    onAcceptInvite: suspend () -> Result<Unit> = { Result.success(Unit) },
    onDismissInvite: () -> Unit = {},
) {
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
                inviteToken != null -> InviteContent(invite, onAcceptInvite, onDismissInvite)
                else -> {
                    Text(stringResource(R.string.sharing_local_status), style = MaterialTheme.typography.titleMedium)
                    if (state.pendingOperationType == SharingOperationType.JOIN) {
                        Text(stringResource(R.string.invite_reopen_to_retry))
                        return@Column
                    }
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
private fun InviteContent(
    state: MainViewModel.InviteUiState,
    onAccept: suspend () -> Result<Unit>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.sharing_invitation), style = MaterialTheme.typography.titleMedium)
    when {
        state.loading -> CircularProgressIndicator(modifier = Modifier.testTag("invite_loading"))
        state.error != null -> {
            val message = when (state.error) {
                MainViewModel.InviteError.UNAVAILABLE -> R.string.invite_unavailable
                MainViewModel.InviteError.WORKSPACE_FULL -> R.string.invite_workspace_full
                MainViewModel.InviteError.FAILED -> R.string.invite_failed
            }
            Text(stringResource(message), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("invite_error").semantics { liveRegion = LiveRegionMode.Polite })
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
        state.preview != null -> {
            Text(stringResource(R.string.invite_label, state.preview.label), modifier = Modifier.testTag("invite_label"))
            Text(stringResource(
                R.string.invite_expires_at,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(state.preview.expiresAt)),
            ))
            Text(stringResource(R.string.invite_replaces_local_data))
            if (!state.preview.canAccept) {
                Text(stringResource(R.string.invite_workspace_full), color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = { scope.launch { onAccept() } },
                enabled = state.preview.canAccept && !state.joining,
                modifier = Modifier.testTag("invite_accept"),
            ) {
                if (state.joining) CircularProgressIndicator() else Text(stringResource(R.string.invite_accept))
            }
            TextButton(onClick = onDismiss, enabled = !state.joining) { Text(stringResource(R.string.cancel)) }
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
