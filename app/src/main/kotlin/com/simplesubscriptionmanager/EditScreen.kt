package com.simplesubscriptionmanager

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.validateAmount
import com.simplesubscriptionmanager.domain.formatAmountForInput
import com.simplesubscriptionmanager.domain.validateName
import com.simplesubscriptionmanager.ui.categorySelectionOptions
import com.simplesubscriptionmanager.ui.resolveInitialCategoryId
import com.simplesubscriptionmanager.ui.resolvePresetCategoryId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onGloballyPositioned

@Composable
private fun RowScope.ChoiceSegment(
    label: String,
    selected: Boolean,
    tag: String,
    accessibilityDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = Modifier.weight(1f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.RadioButton, onClick = onClick)
                .testTag(tag)
                .semantics {
                    this.selected = selected
                    contentDescription = accessibilityDescription
                    this[UiDesignSemantics.Shape] = "rounded"
                },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            Text(
                label,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
internal fun EditScreen(
    existing: Subscription?,
    categories: List<Category>,
    categoriesLoaded: Boolean = true,
    categoryLoadError: Boolean = false,
    presetSelection: PresetSelection?,
    onSave: suspend (Subscription, Category?) -> Result<Unit>,
    onSaveSuccess: () -> Unit,
    onPreset: () -> Unit,
    onBack: () -> Unit,
    onRetryCategories: () -> Unit = {},
    onCreateCategory: () -> Unit = {},
    createdCategoryId: String? = null,
    onCreatedCategoryConsumed: () -> Unit = {},
    onReviewLatest: () -> Unit = {},
    onDeletedConflict: () -> Unit = onBack,
) {
    val presetSelectDescription = stringResource(R.string.preset_select)
    val backDescription = stringResource(R.string.back)
    val serviceNameLabel = stringResource(R.string.service_name)
    val amountLabel = stringResource(R.string.editor_amount)
    val categoryNameLabel = stringResource(R.string.editor_category)
    val initialServiceName = presetSelection?.serviceName ?: existing?.serviceName.orEmpty()
    val initialCategoryId = resolveInitialCategoryId(
        categories,
        presetSelection?.categoryName,
        existing?.categoryId,
        existing?.categoryName,
    )
    val initialCycle = presetSelection?.billingCycle?.name ?: existing?.billingCycle?.name ?: BillingCycle.MONTHLY.name
    val initialCurrency = presetSelection?.currency?.name ?: existing?.currency?.name ?: Currency.JPY.name
    val initialAmount = presetSelection?.let { formatAmountForInput(it.amount, it.currency) }
        ?: existing?.let { formatAmountForInput(it.amount, it.currency) }.orEmpty()
    val formKey = existing?.id ?: "new-registration"
    val presetKey = presetSelection?.key ?: "no-preset"
    var serviceName by rememberSaveable(formKey, presetKey) { mutableStateOf(initialServiceName) }
    var amountText by rememberSaveable(formKey, presetKey) { mutableStateOf(initialAmount) }
    var categoryId by rememberSaveable(formKey, presetKey) { mutableStateOf(initialCategoryId) }
    var categoryHydrated by rememberSaveable(formKey, presetKey) { mutableStateOf(false) }
    var appliedPresetKey by rememberSaveable(formKey) { mutableStateOf<String?>(null) }
    var cycle by rememberSaveable(formKey, presetKey) { mutableStateOf(initialCycle) }
    var currency by rememberSaveable(formKey, presetKey) { mutableStateOf(initialCurrency) }
    var status by rememberSaveable(existing?.id) { mutableStateOf(existing?.status?.name ?: Status.ACTIVE.name) }
    var serviceError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var amountError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var categoryError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var saveError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var conflictError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var conflictLatest by remember(existing?.id) { mutableStateOf<com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot?>(null) }
    var saving by remember(existing?.id) { mutableStateOf(false) }
    var focusField by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val serviceFocusRequester = remember { FocusRequester() }
    val amountFocusRequester = remember { FocusRequester() }
    val categoryFocusRequester = remember { FocusRequester() }
    val initialForm = listOf(
        existing?.serviceName.orEmpty(),
        existing?.let { formatAmountForInput(it.amount, it.currency) }.orEmpty(),
        existing?.categoryId ?: existing?.categoryName?.let { resolvePresetCategoryId(categories, it) }.orEmpty(),
        existing?.billingCycle?.name ?: BillingCycle.MONTHLY.name,
        existing?.currency?.name ?: Currency.JPY.name,
        existing?.status?.name ?: Status.ACTIVE.name,
    )
    val currentForm = listOf(serviceName, amountText, categoryId.orEmpty(), cycle, currency, status)
    val isDirty = currentForm != initialForm
    val selectedCategory = categories.firstOrNull { it.id == categoryId }
    // Never turn an existing, unresolved foreign key into an explicit NULL. The
    // editor may continue once the master resolves it, but saving while the
    // master is incomplete would silently erase the user's existing category.
    val unresolvedExistingCategory = categoryId != null && selectedCategory == null
    val categoryReady = !unresolvedExistingCategory && (categoriesLoaded && !categoryLoadError || categoryId == null)
    val currentInputValid = validateName(serviceName).isSuccess &&
        validateAmount(amountText, Currency.valueOf(currency)).isSuccess &&
        categoryReady

    LaunchedEffect(createdCategoryId, categories) {
        if (createdCategoryId != null && categories.any { it.id == createdCategoryId }) {
            categoryId = createdCategoryId
            onCreatedCategoryConsumed()
        }
    }

    LaunchedEffect(categoriesLoaded, categoryLoadError, categories, presetSelection?.key) {
        if (categoriesLoaded && !categoryLoadError && !categoryHydrated) {
            categoryId = resolveInitialCategoryId(
                categories,
                presetSelection?.categoryName,
                existing?.categoryId,
                existing?.categoryName,
            )
            categoryHydrated = true
        }
    }

    LaunchedEffect(focusField) {
        focusField?.let { field ->
            withFrameNanos { }
            when (field) {
                "service" -> serviceFocusRequester.requestFocus()
                "amount" -> amountFocusRequester.requestFocus()
                "category" -> categoryFocusRequester.requestFocus()
            }
            focusField = null
        }
    }

    LaunchedEffect(presetSelection?.key, categories) {
        val selection = presetSelection
        if (selection != null && appliedPresetKey != selection.key) {
            serviceName = selection.serviceName
            amountText = formatAmountForInput(selection.amount, selection.currency)
            categoryId = resolvePresetCategoryId(categories, selection.categoryName)
            cycle = selection.billingCycle.name
            currency = selection.currency.name
            appliedPresetKey = selection.key
        }
    }

    fun save() {
        val validatedService = validateName(serviceName)
        val selectedCurrency = Currency.valueOf(currency)
        val validatedAmount = validateAmount(amountText, selectedCurrency)
        serviceError = validatedService.exceptionOrNull()?.message
        amountError = validatedAmount.exceptionOrNull()?.message
        categoryError = null
        saveError = false
        focusField = when {
            validatedService.isFailure -> "service"
            validatedAmount.isFailure -> "amount"
            else -> null
        }
        if (!isDirty || validatedService.isFailure || validatedAmount.isFailure) return
        val category = selectedCategory
        val subscription = Subscription(
            serviceName = validatedService.getOrThrow(),
            billingCycle = BillingCycle.valueOf(cycle),
            amount = validatedAmount.getOrThrow(),
            currency = selectedCurrency,
            categoryName = category?.name,
            categoryId = category?.id,
            categoryColor = category?.color,
            status = Status.valueOf(status),
            id = existing?.id.orEmpty(),
        )
        saving = true
        coroutineScope.launch {
            val result = try {
                onSave(subscription, category)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            withContext(Dispatchers.Main.immediate) {
                saving = false
                if (result.isSuccess) {
                    onSaveSuccess()
                } else if (result.exceptionOrNull() is com.simplesubscriptionmanager.network.SharingItemConflictException) {
                    val conflict = result.exceptionOrNull() as com.simplesubscriptionmanager.network.SharingItemConflictException
                    val latest = (conflict.currentItem as? com.simplesubscriptionmanager.network.SharingConflictItem.Subscription)?.value
                    if (latest == null) onDeletedConflict() else {
                        conflictLatest = latest
                        conflictError = true
                    }
                } else {
                    saveError = true
                }
            }
        }
    }

    Scaffold(
        // システムバーの余白は親Scaffoldで適用済み。ここではヘッダーとIMEを処理する。
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                modifier = Modifier.testTag("edit_top_bar").semantics {
                    this[UiDesignSemantics.ContainerColorRole] = "background"
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !saving, modifier = Modifier.semantics { contentDescription = backDescription }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                title = {
                    Text(
                        stringResource(if (existing == null) R.string.editor_add_title else R.string.edit_registration),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.testTag("edit_heading"),
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            if (saveError) {
                ErrorMessage(
                    stringResource(R.string.save_error),
                    "save_error",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            if (conflictError) {
                androidx.compose.material3.Text(stringResource(R.string.sharing_item_conflict), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("edit_conflict"))
                androidx.compose.material3.TextButton(onClick = {
                    conflictLatest?.let { latest ->
                        serviceName = latest.serviceName
                        amountText = formatAmountForInput(latest.amount, latest.currency)
                        categoryId = latest.categoryId
                        cycle = latest.billingCycle.name
                        currency = latest.currency.name
                        status = latest.status.name
                    }
                    conflictError = false
                    onReviewLatest()
                }, modifier = Modifier.testTag("edit_review_latest")) {
                    androidx.compose.material3.Text(stringResource(R.string.sharing_review_latest))
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(scrollState).padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val inputColors = appOutlinedFieldColors().copy(unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant)
                EditorLabel(stringResource(R.string.service_name))
                OutlinedTextField(
                    value = serviceName,
                    onValueChange = { serviceName = it; serviceError = validateName(it).exceptionOrNull()?.message; saveError = false },
                    label = null,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.editor_service_hint)) },
                    trailingIcon = {
                        IconButton(
                            onClick = onPreset,
                            enabled = !saving,
                            modifier = Modifier.testTag("preset_search_button").semantics { contentDescription = presetSelectDescription },
                        ) { Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    },
                    colors = inputColors,
                    isError = serviceError != null,
                    supportingText = serviceError?.let { message -> { FieldSupportingText(message, "service_name_error") } },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().focusRequester(serviceFocusRequester).testTag("service_name").semantics {
                        contentDescription = serviceNameLabel
                        this[UiDesignSemantics.Shape] = "rounded"
                        this[UiDesignSemantics.ContainerColorRole] = "surface"
                        serviceError?.let { message -> error(message); liveRegion = LiveRegionMode.Polite }
                    },
                )

                val stackChoices = LocalDensity.current.fontScale >= 1.5f
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    maxItemsInEachRow = if (stackChoices) 1 else 2,
                ) {
                    Column(if (stackChoices) Modifier.fillMaxWidth() else Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EditorLabel(stringResource(R.string.currency))
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ChoiceSegment(
                                label = stringResource(R.string.jpy),
                                selected = currency == Currency.JPY.name,
                                tag = "currency_jpy",
                                accessibilityDescription = if (currency == Currency.JPY.name) {
                                    stringResource(R.string.currency_toggle_accessibility, stringResource(R.string.jpy), stringResource(R.string.usd))
                                } else {
                                    stringResource(R.string.toggle_unselected_accessibility, stringResource(R.string.jpy))
                                },
                                onClick = {
                                    currency = if (currency == Currency.JPY.name) Currency.USD.name else Currency.JPY.name
                                    amountError = validateAmount(amountText, Currency.valueOf(currency)).exceptionOrNull()?.message
                                },
                            )
                            ChoiceSegment(
                                label = stringResource(R.string.usd),
                                selected = currency == Currency.USD.name,
                                tag = "currency_usd",
                                accessibilityDescription = if (currency == Currency.USD.name) {
                                    stringResource(R.string.currency_toggle_accessibility, stringResource(R.string.usd), stringResource(R.string.jpy))
                                } else {
                                    stringResource(R.string.toggle_unselected_accessibility, stringResource(R.string.usd))
                                },
                                onClick = {
                                    currency = if (currency == Currency.USD.name) Currency.JPY.name else Currency.USD.name
                                    amountError = validateAmount(amountText, Currency.valueOf(currency)).exceptionOrNull()?.message
                                },
                            )
                        }
                    }
                    Column(if (stackChoices) Modifier.fillMaxWidth() else Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EditorLabel(stringResource(R.string.editor_cycle))
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ChoiceSegment(
                                label = stringResource(R.string.monthly),
                                selected = cycle == BillingCycle.MONTHLY.name,
                                tag = "cycle_monthly",
                                accessibilityDescription = if (cycle == BillingCycle.MONTHLY.name) {
                                    stringResource(R.string.billing_cycle_toggle_accessibility, stringResource(R.string.monthly), stringResource(R.string.annual))
                                } else {
                                    stringResource(R.string.toggle_unselected_accessibility, stringResource(R.string.monthly))
                                },
                                onClick = { cycle = if (cycle == BillingCycle.MONTHLY.name) BillingCycle.ANNUAL.name else BillingCycle.MONTHLY.name },
                            )
                            ChoiceSegment(
                                label = stringResource(R.string.annual),
                                selected = cycle == BillingCycle.ANNUAL.name,
                                tag = "cycle_annual",
                                accessibilityDescription = if (cycle == BillingCycle.ANNUAL.name) {
                                    stringResource(R.string.billing_cycle_toggle_accessibility, stringResource(R.string.annual), stringResource(R.string.monthly))
                                } else {
                                    stringResource(R.string.toggle_unselected_accessibility, stringResource(R.string.annual))
                                },
                                onClick = { cycle = if (cycle == BillingCycle.ANNUAL.name) BillingCycle.MONTHLY.name else BillingCycle.ANNUAL.name },
                            )
                        }
                    }
                }

                EditorLabel(stringResource(R.string.editor_amount), Modifier.padding(top = 12.dp))
                Column(Modifier.fillMaxWidth().then(if (amountError != null) Modifier.testTag("amount_error") else Modifier)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it; amountError = validateAmount(it, Currency.valueOf(currency)).exceptionOrNull()?.message; saveError = false },
                        label = null,
                        leadingIcon = { Text(if (currency == Currency.JPY.name) "￥" else "$", color = MaterialTheme.colorScheme.onSurface) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = if (currency == Currency.JPY.name) KeyboardType.Number else KeyboardType.Decimal),
                        colors = inputColors,
                        isError = amountError != null,
                        supportingText = amountError?.let { message -> { FieldSupportingText(message, "amount_error_supporting") } },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().focusRequester(amountFocusRequester).testTag("amount").semantics {
                            contentDescription = amountLabel
                            this[UiDesignSemantics.Shape] = "rounded"
                            this[UiDesignSemantics.ContainerColorRole] = "surface"
                            amountError?.let { message -> error(message); liveRegion = LiveRegionMode.Polite }
                        },
                    )
                }

                EditorLabel(stringResource(R.string.editor_category), Modifier.padding(top = 12.dp))
                var categoryAnchorSize by remember { mutableStateOf(IntSize.Zero) }
                Box(
                    Modifier.fillMaxWidth()
                        .onGloballyPositioned { categoryAnchorSize = it.size }
                        .testTag("category_name")
                        .semantics(mergeDescendants = true) {
                            contentDescription = selectedCategory?.let { "カテゴリ、${it.name}" } ?: categoryNameLabel
                            this[SemanticsProperties.Role] = Role.Button
                        }
                ) {
                    OutlinedTextField(
                        value = selectedCategory?.name.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = null,
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        placeholder = { Text(stringResource(R.string.editor_category_hint)) },
                        leadingIcon = selectedCategory?.let { { CategoryColorSwatch(it.color) } },
                        trailingIcon = selectedCategory?.let {
                            {
                                IconButton(
                                    onClick = { categoryId = null; categoryMenuExpanded = false; saveError = false },
                                    enabled = !saving,
                                    modifier = Modifier.testTag("category_clear"),
                                ) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.category_clear)) }
                            }
                        },
                        colors = inputColors,
                        enabled = categoriesLoaded && !categoryLoadError,
                        modifier = Modifier.fillMaxWidth().focusRequester(categoryFocusRequester),
                    )
                    Box(
                        Modifier.matchParentSize()
                            .padding(end = if (selectedCategory != null) 56.dp else 0.dp)
                            .clickable(
                                enabled = categoriesLoaded && !categoryLoadError && !saving,
                                role = Role.Button,
                                onClick = { categoryMenuExpanded = true },
                            )
                    )
                    DropdownMenu(
                        expanded = categoryMenuExpanded,
                        onDismissRequest = { categoryMenuExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = (if (categoryAnchorSize.width > 0) {
                            Modifier.width(with(LocalDensity.current) { categoryAnchorSize.width.toDp() })
                        } else Modifier)
                            .testTag("category_menu")
                            .semantics { this[UiDesignSemantics.ContainerColorRole] = "surface" },
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(R.string.category_create_new)) },
                            onClick = { categoryMenuExpanded = false; onCreateCategory() },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("category_create_new"),
                        )
                        categorySelectionOptions(categories).forEach { category ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { CategoryOptionContent(category) },
                                onClick = { categoryId = category.id; categoryError = null; saveError = false; categoryMenuExpanded = false },
                                modifier = Modifier.testTag("category_option_${category.id}").heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                when {
                    !categoriesLoaded -> LoadingState(
                        message = stringResource(R.string.category_loading),
                        tag = "category_loading",
                    )
                    categoryLoadError -> {
                        ErrorMessage(
                            message = stringResource(R.string.category_load_error),
                            tag = "category_load_error",
                        )
                        TextButton(
                            onClick = onRetryCategories,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("category_retry"),
                        ) { Text(stringResource(R.string.retry)) }
                    }
                    else -> Unit
                }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = status == Status.ACTIVE.name, enabled = !saving, role = Role.Switch) {
                                status = if (it) Status.ACTIVE.name else Status.INACTIVE.name
                            }
                            .testTag("status_toggle")
                            .padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.status), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(if (status == Status.ACTIVE.name) R.string.editor_status_active else R.string.editor_status_inactive),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (status == Status.ACTIVE.name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = status == Status.ACTIVE.name, onCheckedChange = null, enabled = !saving)
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .testTag("edit_save_footer")
                    .semantics { this[UiDesignSemantics.ContainerColorRole] = "surface" },
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Button(
                    onClick = ::save,
                    enabled = !saving && isDirty && currentInputValid,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).heightIn(min = 48.dp).testTag("save_subscription"),
                ) {
                    if (saving) CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.save))
                }
            }
        }
    }
}

@Composable
private fun CategoryOptionContent(category: Category) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        CategoryColorSwatch(category.color)
        Text(category.name)
    }
}

@Composable
private fun CategoryColorSwatch(hex: String) {
    Box(
        Modifier
            .sizeIn(minWidth = 24.dp, minHeight = 24.dp)
            .background(Color(android.graphics.Color.parseColor(hex)), androidx.compose.foundation.shape.CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.CircleShape)
            .clearAndSetSemantics { },
    )
}


@Composable
private fun EditorLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
}
