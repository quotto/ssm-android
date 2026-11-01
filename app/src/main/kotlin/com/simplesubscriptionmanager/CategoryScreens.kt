package com.simplesubscriptionmanager

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DEFAULT_CATEGORY_COLOR
import com.simplesubscriptionmanager.domain.DuplicateCategoryNameException
import com.simplesubscriptionmanager.domain.validateName
import com.simplesubscriptionmanager.ui.CATEGORY_COLOR_OPTIONS
import com.simplesubscriptionmanager.ui.parseCategoryColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CategoryEditorLoadingScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = { TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } }, title = { Text(stringResource(R.string.category_heading), style = MaterialTheme.typography.headlineSmall) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.testTag("category_editor_loading"))
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CategoryEditorLoadErrorScreen(onRetry: () -> Unit, onBack: () -> Unit) {
    Scaffold(
        topBar = { TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } }, title = { Text(stringResource(R.string.category_heading), style = MaterialTheme.typography.headlineSmall) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(R.string.category_load_error))
            Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp).testTag("category_editor_retry")) { Text(stringResource(R.string.retry)) }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CategoryManagementScreen(
    categories: List<Category>,
    loaded: Boolean,
    loadError: Boolean,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: suspend (Category) -> Result<Unit>,
    onDeleted: () -> Unit,
    onRetry: () -> Unit,
    onDeletedConflict: () -> Unit = {},
    shared: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by rememberSaveable { mutableStateOf(false) }
    var deleteConflict by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pending = categories.firstOrNull { it.id == pendingDeleteId }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.category_heading), style = MaterialTheme.typography.headlineSmall) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    if (shared) {
                        IconButton(onClick = onRefresh, modifier = Modifier.testTag("category_refresh")) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh_shared_data))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            val addDescription = stringResource(R.string.category_add)
            FloatingActionButton(
                onClick = onAdd,
                shape = CircleShape,
                modifier = Modifier.offset(y = 8.dp).testTag("category_add").semantics {
                    contentDescription = addDescription
                    this[UiDesignSemantics.Shape] = "circle"
                    this[UiDesignSemantics.VerticalOffsetDp] = 8
                },
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
            }
        },
    ) { padding ->
        when {
            !loaded -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.testTag("category_management_loading").semantics { contentDescription = "カテゴリを読み込んでいます" })
            }
            loadError -> Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.category_load_error), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.retry)) }
            }
            categories.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.category_empty))
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).testTag("category_management_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories.sortedBy { it.name }, key = { it.id }) { category ->
                    CategoryManagementRow(
                        category = category,
                        onEdit = { onEdit(category.id) },
                        onDelete = { pendingDeleteId = category.id; deleteError = false; deleteConflict = false },
                    )
                }
            }
        }
    }
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { if (!deleting) pendingDeleteId = null },
            title = { Text(pending.name) },
            text = {
                Column {
                    Text(stringResource(R.string.category_delete_message))
                    if (deleteError) Text(stringResource(R.string.delete_error), color = MaterialTheme.colorScheme.error)
                    if (deleteConflict) {
                        Text(stringResource(R.string.sharing_item_conflict), color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("category_delete_conflict"))
                        TextButton(onClick = { pendingDeleteId = null; deleteConflict = false }, modifier = Modifier.testTag("category_delete_review_latest")) {
                            Text(stringResource(R.string.sharing_review_latest))
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }, enabled = !deleting) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = {
                TextButton(
                    enabled = !deleting && !deleteConflict,
                    onClick = {
                        deleting = true
                        scope.launch {
                            val result = try { onDelete(pending) } catch (error: CancellationException) { throw error }
                            withContext(Dispatchers.Main.immediate) {
                                deleting = false
                                if (result.isSuccess) { pendingDeleteId = null; onDeleted() }
                                else {
                                    val conflict = result.exceptionOrNull() as? com.simplesubscriptionmanager.network.SharingItemConflictException
                                    if (conflict != null && conflict.currentItem == null) {
                                        pendingDeleteId = null
                                        deleteConflict = false
                                        deleteError = false
                                        onDeletedConflict()
                                    } else {
                                        deleteConflict = conflict != null
                                        deleteError = !deleteConflict
                                    }
                                }
                            }
                        }
                    },
                ) { Text(if (deleting) stringResource(R.string.deleting) else stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CategoryManagementRow(category: Category, onEdit: () -> Unit, onDelete: () -> Unit) {
    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.StartToEnd) onDelete()
        false
    })
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.CenterStart) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(20.dp))
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large).heightIn(min = 64.dp)
                .semantics { customActions = listOf(CustomAccessibilityAction("削除") { onDelete(); true }) }
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(12.dp).background(parseCategoryColor(category.color) ?: Color.Transparent, CircleShape))
            Text(category.name, modifier = Modifier.weight(1f))
            IconButton(onClick = onEdit, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("category_edit_${category.id}")) {
                Icon(Icons.Default.Edit, contentDescription = "${category.name}を編集")
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
internal fun CategoryEditorScreen(
    existing: Category?,
    categories: List<Category>,
    onSave: suspend (Category) -> Result<Category>,
    onSaved: () -> Unit,
    onBack: () -> Unit,
    onSavedCategory: (Category) -> Unit = {},
    onReviewLatest: () -> Unit = {},
    onDeletedConflict: () -> Unit = onBack,
) {
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var color by rememberSaveable(existing?.id) { mutableStateOf(existing?.color ?: DEFAULT_CATEGORY_COLOR) }
    var saving by remember { mutableStateOf(false) }
    var saveError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var conflictError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var conflictLatest by remember(existing?.id) { mutableStateOf<com.simplesubscriptionmanager.data.SharingCategorySnapshot?>(null) }
    var duplicateSaveError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val validatedName = validateName(name)
    val normalizedName = validatedName.getOrNull().orEmpty()
    val validationError = validatedName.exceptionOrNull()?.message
    val duplicate = categories.any { it.id != existing?.id && it.name == normalizedName }
    val errorText = if (duplicate || duplicateSaveError) stringResource(R.string.category_duplicate) else validationError
    val dirty = normalizedName != existing?.name.orEmpty() || color != (existing?.color ?: DEFAULT_CATEGORY_COLOR)
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack, enabled = !saving) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
                title = { Text(stringResource(if (existing == null) R.string.category_add else R.string.category_edit), style = MaterialTheme.typography.headlineSmall) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FormLabel(stringResource(R.string.category_name))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; saveError = false; duplicateSaveError = false },
                    isError = errorText != null,
                    supportingText = errorText?.let { message -> { Text(message) } },
                    colors = appOutlinedFieldColors(),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().testTag("category_editor_name").semantics {
                        this[UiDesignSemantics.ContainerColorRole] = "surface"
                        contentDescription = "カテゴリ名"
                        errorText?.let { error(it); liveRegion = LiveRegionMode.Polite }
                    },
                )
                FormLabel(stringResource(R.string.new_category_color))
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag("category_editor_color_palette"),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 4,
                ) {
                    CATEGORY_COLOR_OPTIONS.forEach { option ->
                        val selected = option.hex == color
                        Column(
                            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(role = Role.RadioButton) { color = option.hex; saveError = false; duplicateSaveError = false }
                                .testTag("category_editor_color_${option.hex}")
                                .semantics { this.selected = selected; contentDescription = option.name },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .background(parseCategoryColor(option.hex) ?: Color.Transparent, MaterialTheme.shapes.small)
                                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small),
                                contentAlignment = Alignment.Center,
                            ) { if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black) }
                        }
                    }
                }
                if (saveError) Text(stringResource(R.string.save_error), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (conflictError) {
                    Text(stringResource(R.string.sharing_item_conflict), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("category_conflict").semantics { liveRegion = LiveRegionMode.Polite })
                    TextButton(onClick = {
                        conflictLatest?.let { latest ->
                            name = latest.name
                            color = latest.color
                        }
                        conflictError = false
                        onReviewLatest()
                    }, modifier = Modifier.testTag("category_review_latest")) {
                        Text(stringResource(R.string.sharing_review_latest))
                    }
                }
            }
            Button(
                shape = MaterialTheme.shapes.medium,
                enabled = dirty && errorText == null && !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val result = try { onSave(Category(id = existing?.id.orEmpty(), name = normalizedName, color = color)) } catch (error: CancellationException) { throw error }
                        withContext(Dispatchers.Main.immediate) {
                            saving = false
                            if (result.isSuccess) {
                                result.getOrNull()?.let(onSavedCategory)
                                onSaved()
                            } else if (result.exceptionOrNull() is DuplicateCategoryNameException) {
                                duplicateSaveError = true
                            } else if (result.exceptionOrNull() is com.simplesubscriptionmanager.network.SharingItemConflictException) {
                                val conflict = result.exceptionOrNull() as com.simplesubscriptionmanager.network.SharingItemConflictException
                                val latest = (conflict.currentItem as? com.simplesubscriptionmanager.network.SharingConflictItem.Category)?.value
                                if (latest == null) onDeletedConflict() else {
                                    conflictLatest = latest
                                    conflictError = true
                                }
                            } else {
                                saveError = true
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp).testTag("category_editor_save"),
            ) { if (saving) CircularProgressIndicator(Modifier.size(20.dp)) else Text(stringResource(R.string.save)) }
        }
    }
}
