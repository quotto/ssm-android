package com.simplesubscriptionmanager

import android.content.Intent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Create
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.network.SharingInvitationCreated
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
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
    onCreateInvitation: suspend (String) -> Result<Unit> = { Result.success(Unit) },
    onClearInvitation: () -> Unit = {},
    onUpdateMemberLabel: suspend (String, String) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    onRemoveMember: suspend (String) -> Result<Unit> = { Result.success(Unit) },
    onLeave: suspend () -> Result<Unit> = { Result.success(Unit) },
    onPrepareCloudDelete: suspend () -> Result<Unit> = { Result.success(Unit) },
    onDeleteCloudData: suspend () -> Result<Unit> = { Result.success(Unit) },
    onRefresh: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var agreed by remember { mutableStateOf(false) }
    var policyError by remember { mutableStateOf(false) }
    fun openPolicy(url: String) {
        if (url.isNotBlank()) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { policyError = true }
    }
    Scaffold(topBar = {
        TopAppBar(
            modifier = Modifier.testTag("sharing_top_bar").semantics { this[UiDesignSemantics.ContainerColorRole] = "background" },
            title = { Text(stringResource(R.string.sharing), style = MaterialTheme.typography.headlineSmall) },
            colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            actions = {
                if (state.role != null) {
                    IconButton(onClick = onRefresh, enabled = !state.refreshing, modifier = Modifier.testTag("sharing_refresh")) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh_shared_data))
                    }
                }
            },
        )
    }) { padding ->
        SharedRefreshContainer(
            shared = state.role != null,
            refreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding).testTag("sharing_pull_refresh"),
        ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                state.role == SharingRole.OWNER -> OwnerSharingContent(
                    state, onCreateInvitation, onClearInvitation, onUpdateMemberLabel, onRemoveMember,
                    onPrepareCloudDelete, onDeleteCloudData,
                )
                state.role == SharingRole.MEMBER -> MemberSharingContent(state, onLeave)
                inviteToken != null -> InviteContent(invite, onAcceptInvite, onDismissInvite)
                else -> {
                    if (state.pendingOperationType == SharingOperationType.JOIN) {
                        Text(stringResource(R.string.invite_reopen_to_retry))
                        return@Column
                    }
                    if (state.pending) Text(stringResource(R.string.sharing_pending))
                    Text(stringResource(R.string.sharing_consent_description))
                    PolicyLinks(::openPolicy)
                    if (policyError) Text(stringResource(R.string.external_link_error), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("sharing_policy_error").semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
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
}

@Composable
private fun OwnerSharingContent(
    state: MainViewModel.SharingUiState,
    onCreateInvitation: suspend (String) -> Result<Unit>,
    onClearInvitation: () -> Unit,
    onUpdateMemberLabel: suspend (String, String) -> Result<Unit>,
    onRemoveMember: suspend (String) -> Result<Unit>,
    onPrepareCloudDelete: suspend () -> Result<Unit>,
    onDeleteCloudData: suspend () -> Result<Unit>,
) {
    val scope = rememberCoroutineScope()
    var inviteDialog by remember { mutableStateOf(false) }
    var removeId by remember { mutableStateOf<String?>(null) }
    var editMember by remember { mutableStateOf<com.simplesubscriptionmanager.data.SharingMemberEntity?>(null) }
    var cloudDialog by remember { mutableStateOf(false) }
    Text(
        stringResource(R.string.sharing_member_count, state.members.size),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium,
    )
    MemberCards(
        members = state.members,
        selfMembershipId = state.selfMembershipId,
        canManage = true,
        busy = state.busy || state.mutationBlockedReason != null,
        onEdit = { editMember = it },
        onRemove = { removeId = it.membership_id },
    )
    Button(
        onClick = { inviteDialog = true },
        enabled = state.members.size < 3 && !state.busy && state.mutationBlockedReason == null,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp).testTag("sharing_create_invitation"),
    ) { Text(stringResource(if (state.members.size < 3) R.string.sharing_create_invitation else R.string.invite_workspace_full)) }
    Button(onClick = { scope.launch { if (onPrepareCloudDelete().isSuccess) cloudDialog = true } },
        enabled = !state.busy && state.mutationBlockedReason == null,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.error),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp).testTag("sharing_delete_cloud")) {
        Text(stringResource(R.string.sharing_delete_all))
    }
    state.error?.let { LifecycleError(it) }
    state.mutationBlockedReason?.let { LifecycleError(it) }
    if (inviteDialog || state.invitation != null) InvitationDialog(
        invitation = state.invitation,
        onDismiss = { inviteDialog = false; onClearInvitation() },
        onCreate = { label -> scope.launch { onCreateInvitation(label) } },
        busy = state.busy,
    )
    editMember?.let { member -> MemberLabelDialog(member.label.orEmpty(), state.busy, { editMember = null }) { label ->
        scope.launch { if (onUpdateMemberLabel(member.membership_id, label).isSuccess) editMember = null }
    } }
    removeId?.let { id -> ConfirmDialog(
        title = stringResource(R.string.sharing_remove_member),
        message = stringResource(R.string.sharing_remove_member_message),
        confirm = stringResource(R.string.delete),
        onDismiss = { removeId = null },
        onConfirm = { scope.launch { if (onRemoveMember(id).isSuccess) removeId = null } },
        busy = state.busy,
    ) }
    if (cloudDialog) CloudDeleteDialog(state.busy, { cloudDialog = false }) {
        scope.launch { if (onDeleteCloudData().isSuccess) cloudDialog = false }
    }
}

@Composable
private fun MemberSharingContent(state: MainViewModel.SharingUiState, onLeave: suspend () -> Result<Unit>) {
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    Text(
        stringResource(R.string.sharing_member_count, state.members.size),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium,
    )
    MemberCards(
        members = state.members,
        selfMembershipId = state.selfMembershipId,
        canManage = false,
        busy = true,
        onEdit = {},
        onRemove = {},
    )
    TextButton(
        onClick = { confirming = true },
        enabled = !state.busy && state.mutationBlockedReason == null,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.testTag("sharing_leave"),
    ) {
        Text(stringResource(R.string.sharing_leave))
    }
    state.error?.let { LifecycleError(it) }
    state.mutationBlockedReason?.let { LifecycleError(it) }
    if (confirming) ConfirmDialog(
        title = stringResource(R.string.sharing_leave), message = stringResource(R.string.sharing_leave_message),
        confirm = stringResource(R.string.sharing_leave), onDismiss = { confirming = false },
        onConfirm = { scope.launch { if (onLeave().isSuccess) confirming = false } }, busy = state.busy,
    )
}

@Composable
private fun MemberCards(
    members: List<com.simplesubscriptionmanager.data.SharingMemberEntity>,
    selfMembershipId: String?,
    canManage: Boolean,
    busy: Boolean,
    onEdit: (com.simplesubscriptionmanager.data.SharingMemberEntity) -> Unit,
    onRemove: (com.simplesubscriptionmanager.data.SharingMemberEntity) -> Unit,
) {
    val avatarColors = listOf(Color(0xFFD9F5EA) to Color(0xFF00382A), Color(0xFFC0E9F8) to Color(0xFF001F29), Color(0xFFFFE0B2) to Color(0xFF422006))
    val sortedMembers = members.sortedWith(
        compareBy<com.simplesubscriptionmanager.data.SharingMemberEntity> { it.role != SharingRole.OWNER.name }
            .thenBy { it.membership_id },
    )
    Card(
        modifier = Modifier.fillMaxWidth().testTag("sharing_member_container"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        sortedMembers.forEachIndexed { index, member ->
            val name = member.label?.takeIf { it.isNotBlank() }
                ?: if (member.role == SharingRole.OWNER.name) stringResource(R.string.sharing_owner_label) else stringResource(R.string.sharing_member_label)
            val displayName = if (member.membership_id == selfMembershipId) {
                stringResource(R.string.sharing_current_user_name, name)
            } else {
                name
            }
            Row(
                modifier = Modifier.fillMaxWidth().testTag("sharing_member_card_${member.membership_id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                        .size(44.dp)
                        .background(avatarColors[index % avatarColors.size].first, CircleShape)
                        .testTag("sharing_member_avatar_${member.membership_id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        String(Character.toChars(name.codePointAt(0))),
                        style = MaterialTheme.typography.titleMedium,
                        color = avatarColors[index % avatarColors.size].second,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(displayName, style = MaterialTheme.typography.titleMedium)
                    val isOwner = member.role == SharingRole.OWNER.name
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isOwner) Color(0xFFFFF7ED) else Color(0xFFF3F4F6),
                        border = BorderStroke(
                            1.dp,
                            if (isOwner)  Color(0xFFF97316) else Color(0xFF6B7280)
                        ),
                    ) {
                        Text(
                            stringResource(if (isOwner) R.string.sharing_owner_label else R.string.sharing_member_label),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isOwner) Color(0xFFF97316) else Color(0xFF6B7280),
                        )
                    }
                }
                if (canManage) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 4.dp)) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = Color(0xFFF3F4F6),
                            border = null
                        ) {
                            IconButton(
                                onClick = { onEdit(member) }, enabled = !busy,
                                modifier = Modifier.size(32.dp)
                                    .testTag("sharing_edit_member_${member.membership_id}"),
                            ) {
                                Icon(
                                    Icons.Outlined.Create,
                                    contentDescription = stringResource(R.string.sharing_edit_member),
                                    tint = Color(0xFF6B7280)
                                )
                            }
                        }
                        if (member.role == SharingRole.MEMBER.name) {
                            Spacer(Modifier.size(16.dp))
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = Color(MaterialTheme.colorScheme.errorContainer.value),
                                border = null
                            ) {
                                IconButton(
                                    onClick = { onRemove(member) }, enabled = !busy,
                                    modifier = Modifier.size(32.dp)
                                        .testTag("sharing_remove_member_${member.membership_id}"),
                                ) {
                                    Icon(
                                        Icons.Outlined.Clear,
                                        contentDescription = stringResource(R.string.sharing_remove_member),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Spacer(Modifier.size(8.dp))
                        } else {
                            Spacer(Modifier.size(56.dp))
                        }
                    }
                }
            }
            if (index < sortedMembers.lastIndex) HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun MemberLabelDialog(initial: String, busy: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var label by remember(initial) { mutableStateOf(initial) }
    val normalized = label.trim()
    val valid = normalized.codePointCount(0, normalized.length) in 1..30 && normalized.codePoints().noneMatch { Character.isISOControl(it) }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(R.string.sharing_edit_member)) },
        text = { OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.sharing_invitation_label)) }, modifier = Modifier.testTag("sharing_member_label_input")) },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = { onSave(normalized) }, enabled = valid && !busy) { Text(stringResource(R.string.save)) } })
}

@Composable
private fun InvitationDialog(
    invitation: SharingInvitationCreated?,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    busy: Boolean,
) {
    var label by remember { mutableStateOf("") }
    val normalized = label.trim()
    val valid = normalized.codePointCount(0, normalized.length) in 1..30 && normalized.codePoints().noneMatch { Character.isISOControl(it) }
    if (invitation == null) {
        AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(R.string.sharing_new_invitation)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormLabel(stringResource(R.string.sharing_invitation_label))
                OutlinedTextField(label, { label = it }, label = null, colors = appOutlinedFieldColors(), modifier = Modifier.fillMaxWidth().testTag("sharing_invitation_label"))
                Button(
                    onClick = { onCreate(normalized) },
                    enabled = valid && !busy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sharing_invitation_confirm"),
                ) { Text(stringResource(R.string.sharing_create)) }
            } },
            confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } })
    } else {
        InvitationResultDialog(invitation, onDismiss)
    }
}

@Composable
private fun InvitationResultDialog(invitation: SharingInvitationCreated, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.sharing_new_invitation)) },
        text = { Column(
            modifier = Modifier.testTag("sharing_invitation_result").verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.sharing_invitation_description))
            androidx.compose.material3.HorizontalDivider()
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("共有招待リンク", invitation.inviteUrl)
                clip.description.extras = android.os.PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                clipboard.setPrimaryClip(clip)
                copied = true
            }, modifier = Modifier.testTag("sharing_copy_invitation")) { Text(stringResource(R.string.sharing_copy_link)) }
            if (copied) Text(stringResource(R.string.sharing_link_copied), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            TextButton(onClick = { showQr = !showQr }, modifier = Modifier.testTag("sharing_show_qr")) { Text(stringResource(R.string.sharing_show_qr)) }
            if (showQr) {
                val qr = remember(invitation.inviteUrl) { qrBitmap(invitation.inviteUrl).asImageBitmap() }
                Image(qr, null, Modifier.fillMaxWidth().semantics { contentDescription = "24時間・1回限りの招待QRコード" })
            }
            Text(stringResource(R.string.invite_expires_at,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(invitation.expiresAt))))
        } }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.sharing_close)) } })
}

@Composable
private fun CloudDeleteDialog(busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(R.string.sharing_delete_all)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sharing_delete_cloud_message))
            OutlinedTextField(confirmation, { confirmation = it }, label = { Text(stringResource(R.string.sharing_delete_confirmation)) }, modifier = Modifier.testTag("sharing_delete_confirmation"))
        } }, dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = onConfirm, enabled = confirmation == "削除" && !busy, modifier = Modifier.testTag("sharing_delete_confirm")) { Text(stringResource(R.string.delete)) } })
}

@Composable
private fun ConfirmDialog(title: String, message: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit, busy: Boolean) {
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(title) }, text = { Text(message) },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = onConfirm, enabled = !busy, modifier = Modifier.testTag("sharing_confirm_action")) { Text(confirm) } })
}

@Composable private fun LifecycleError(message: String) = Text(message, color = MaterialTheme.colorScheme.error,
    modifier = Modifier.testTag("sharing_lifecycle_error").semantics { liveRegion = LiveRegionMode.Polite })

private fun qrBitmap(value: String): Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 640, 640)
    return Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (y in 0 until 640) for (x in 0 until 640) bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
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
internal fun PolicyLinks(openPolicy: (String) -> Unit, showPrivacy: Boolean = true) {
    TextButton(onClick = { openPolicy(BuildConfig.SHARING_TERMS_URL) }, enabled = BuildConfig.SHARING_TERMS_URL.isNotBlank()) {
        Text(stringResource(R.string.terms_of_use))
    }
    if (showPrivacy) {
        TextButton(onClick = { openPolicy(BuildConfig.SHARING_PRIVACY_URL) }, enabled = BuildConfig.SHARING_PRIVACY_URL.isNotBlank()) {
            Text(stringResource(R.string.privacy_policy))
        }
    }
}
