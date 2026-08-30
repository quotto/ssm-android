package com.simplesubscriptionmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.annualAmountYenExact
import com.simplesubscriptionmanager.domain.monthlyAmountYenExact
import com.simplesubscriptionmanager.domain.validateAmount
import com.simplesubscriptionmanager.domain.validateName
import com.simplesubscriptionmanager.domain.validateOptionalName
import com.simplesubscriptionmanager.ui.filterSubscriptions
import com.simplesubscriptionmanager.ui.filterPresets
import com.simplesubscriptionmanager.ui.availablePresetCycles
import com.simplesubscriptionmanager.ui.composePresetServiceName
import com.simplesubscriptionmanager.ui.presetPrice
import com.simplesubscriptionmanager.ui.MainViewModel
import com.simplesubscriptionmanager.network.FirebaseAnonymousAuthProvider
import com.simplesubscriptionmanager.network.PresetApiClient
import com.simplesubscriptionmanager.sync.PresetSynchronizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.math.BigInteger
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        val database = AppDatabase.getInstance(applicationContext)
        val preferences = PreferencesRepository(applicationContext)
        val presetRepository = PresetRepository(database)
        val synchronizer = PresetSynchronizer(
            api = PresetApiClient(tokenProvider = FirebaseAnonymousAuthProvider()),
            snapshotStore = presetRepository,
            syncStateStore = preferences,
        )
        MainViewModel.factory(
            subscriptionsRepository = SubscriptionRepository(database.subscriptionDao()),
            preferencesRepository = preferences,
            presetSynchronizer = synchronizer,
            presetReader = presetRepository,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SubscriptionManagerApp(viewModel) }
    }
}

private object Destinations {
    const val SUMMARY = "summary"
    const val LIST = "list"
    const val EDIT = "edit"
    const val EDIT_WITH_ID = "edit/{id}"
    const val PRESET_SEARCH = "preset_search"
    const val SETTINGS = "settings"
}

data class PresetSelection(
    val key: String,
    val serviceName: String,
    val amount: Long,
    val billingCycle: BillingCycle,
    val currency: Currency,
    val categoryName: String,
)

@Composable
fun SubscriptionManagerApp(
    viewModel: MainViewModel,
    saveSubscription: suspend (Subscription) -> Result<Unit> = viewModel::save,
    saveExchangeRate: suspend (Long) -> Result<Unit> = viewModel::saveExchangeRate,
    deleteSubscription: suspend (Subscription) -> Result<Unit> = viewModel::delete,
) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var presetSelection by remember { mutableStateOf<PresetSelection?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val syncErrorMessage = stringResource(R.string.preset_sync_error)
    LaunchedEffect(state.presetSyncError) {
        if (state.presetSyncError) {
            snackbarHostState.showSnackbar(syncErrorMessage)
            viewModel.consumePresetSyncError()
        }
    }
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val current = currentBackStackEntry?.destination?.route
    val showBottomBar = current == Destinations.SUMMARY || current == Destinations.LIST
    val tabs = listOf(Destinations.SUMMARY to R.string.tab_summary, Destinations.LIST to R.string.tab_list)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { (route, labelRes) ->
                        NavigationBarItem(
                            selected = current == route,
                            modifier = Modifier.testTag("tab_$route"),
                            onClick = {
                                navController.navigate(route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Text(stringResource(if (route == Destinations.SUMMARY) R.string.summary_icon else R.string.list_icon)) },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Destinations.SUMMARY,
            modifier = Modifier.padding(padding),
        ) {
            composable(Destinations.SUMMARY) {
                SummaryScreen(
                    state = state,
                    onAdd = { navController.navigate(Destinations.EDIT) },
                    onSettings = { navController.navigate(Destinations.SETTINGS) },
                )
            }
            composable(Destinations.LIST) {
                ListScreen(
                    state = state,
                    onEdit = { id -> navController.navigate("${Destinations.EDIT}/$id") },
                    onAdd = { navController.navigate(Destinations.EDIT) },
                    onDelete = deleteSubscription,
                )
            }
            composable(Destinations.EDIT) {
                EditScreen(
                    existing = null,
                    categories = state.categories,
                    onSave = saveSubscription,
                    presetSelection = presetSelection,
                    onPreset = { navController.navigate(Destinations.PRESET_SEARCH) },
                    onBack = { presetSelection = null; navController.popBackStack() },
                )
            }
            composable(
                Destinations.EDIT_WITH_ID,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val existing = state.subscriptions.firstOrNull { it.id == entry.arguments?.getString("id") }
                when {
                    !state.subscriptionsLoaded -> LoadingEditScreen()
                    existing == null -> EditNotFoundScreen(onBack = { navController.popBackStack() })
                    else -> EditScreen(
                        existing = existing,
                        categories = state.categories,
                        onSave = saveSubscription,
                        presetSelection = presetSelection,
                        onPreset = { navController.navigate(Destinations.PRESET_SEARCH) },
                        onBack = { presetSelection = null; navController.popBackStack() },
                    )
                }
            }
            composable(Destinations.PRESET_SEARCH) {
                PresetSearchScreen(
                    presets = state.presets,
                    onBack = { navController.popBackStack() },
                    onSelect = { selection ->
                        presetSelection = selection
                        navController.popBackStack()
                    },
                )
            }
            composable(Destinations.SETTINGS) {
                if (state.exchangeRateLoaded) {
                    SettingsScreen(
                        initialRate = state.exchangeRate,
                        onSave = saveExchangeRate,
                        onBack = { navController.popBackStack() },
                    )
                } else {
                    SettingsLoadingScreen()
                }
            }
        }
    }
}

@Composable
private fun SummaryScreen(state: com.simplesubscriptionmanager.ui.MainUiState, onAdd: () -> Unit, onSettings: () -> Unit) {
    var annual by rememberSaveable { mutableStateOf(false) }
    val addDescription = stringResource(R.string.add_subscription)
    val periodDescription = stringResource(R.string.toggle_period)
    val total = (if (annual) state.annualTotal else state.monthlyTotal).getOrNull()
    val totalText = if (total == null) "" else if (total.isCapped) {
        stringResource(R.string.capped_amount, total.amount.toString())
    } else {
        stringResource(R.string.yen_amount, formatYen(total.amount))
    }
    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, modifier = Modifier.semantics { contentDescription = addDescription }) {
                Text(stringResource(R.string.add_icon))
            }
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.summary_heading), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("summary_heading"))
                TextButton(onClick = onSettings) { Text(stringResource(R.string.settings)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (annual) R.string.annual_total else R.string.monthly_total))
                Switch(
                    checked = annual,
                    onCheckedChange = { annual = it },
                    modifier = Modifier.testTag("period_switch").semantics { contentDescription = periodDescription },
                )
            }
            Text(totalText, style = MaterialTheme.typography.displaySmall)
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ListScreen(
    state: com.simplesubscriptionmanager.ui.MainUiState,
    onEdit: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: suspend (Subscription) -> Result<Unit>,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showInactive by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val addDescription = stringResource(R.string.add_subscription)
    val inactiveDescription = stringResource(R.string.show_inactive)
    val subscriptions = filterSubscriptions(state.subscriptions, query, showInactive)
    val pendingDelete = pendingDeleteId?.let { id -> state.subscriptions.firstOrNull { it.id == id } }
    Scaffold(
        floatingActionButton = { FloatingActionButton(onClick = onAdd, modifier = Modifier.semantics { contentDescription = addDescription }) { Text(stringResource(R.string.add_icon)) } },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(stringResource(R.string.list_heading), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("list_heading"))
            }
            item {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_service)) },
                    modifier = Modifier.fillMaxWidth().testTag("search_service"),
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.show_inactive))
                    Switch(checked = showInactive, onCheckedChange = { showInactive = it }, modifier = Modifier.semantics { contentDescription = inactiveDescription })
                }
            }
            if (subscriptions.isEmpty()) {
                item { Text(stringResource(R.string.empty_subscriptions), modifier = Modifier.padding(vertical = 24.dp)) }
            } else {
                items(subscriptions, key = { it.id }) { subscription ->
                    SubscriptionCard(
                        subscription = subscription,
                        exchangeRate = state.exchangeRate,
                        onEdit = { onEdit(subscription.id) },
                        onRequestDelete = {
                            pendingDeleteId = subscription.id
                            deleteError = false
                        },
                    )
                }
            }
        }
    }
    pendingDelete?.let { subscription ->
        DeleteConfirmationDialog(
            serviceName = subscription.serviceName,
            isDeleting = deleting,
            showError = deleteError,
            onCancel = {
                if (!deleting) {
                    pendingDeleteId = null
                    deleteError = false
                }
            },
            onConfirm = {
                if (!deleting) {
                    deleting = true
                    coroutineScope.launch {
                        val result = try {
                            onDelete(subscription)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            Result.failure(error)
                        }
                        deleting = false
                        if (result.isSuccess) {
                            pendingDeleteId = null
                            deleteError = false
                        } else {
                            deleteError = true
                        }
                    }
                }
            },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SubscriptionCard(
    subscription: Subscription,
    exchangeRate: Long,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.StartToEnd) onRequestDelete()
        false
    })
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Text(stringResource(R.string.delete), modifier = Modifier.padding(16.dp))
        },
    ) {
        val inactive = subscription.status == Status.INACTIVE
        Card(
            modifier = Modifier.fillMaxWidth().testTag("subscription_card_${subscription.id}"),
            colors = if (inactive) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant) else CardDefaults.cardColors(),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(subscription.serviceName, color = if (inactive) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        Text(subscription.categoryName ?: stringResource(R.string.category_none))
                        if (subscription.status == Status.INACTIVE) Text(stringResource(R.string.inactive))
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = androidx.compose.ui.Alignment.End) {
                val amount = if (subscription.billingCycle == BillingCycle.MONTHLY) {
                    monthlyAmountYenExact(subscription, exchangeRate).getOrNull()
                } else {
                    annualAmountYenExact(subscription, exchangeRate).getOrNull()
                }
                Text(stringResource(if (subscription.billingCycle == BillingCycle.MONTHLY) R.string.monthly_price else R.string.annual_price, amount?.let(::formatYen).orEmpty()))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onEdit, modifier = Modifier.testTag("edit_action_${subscription.id}")) {
                    Text(stringResource(R.string.edit))
                }
                TextButton(onClick = onRequestDelete, modifier = Modifier.testTag("delete_action_${subscription.id}")) {
                    Text(stringResource(R.string.delete))
                }
                }
            }
        }
    }
}

@Composable
private fun DeleteConfirmationDialog(
    serviceName: String,
    isDeleting: Boolean,
    showError: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        cancelFocusRequester.requestFocus()
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.delete)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.delete_message, serviceName))
                if (showError) {
                    Text(
                        stringResource(R.string.delete_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("delete_error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isDeleting,
                modifier = Modifier.testTag("delete_confirm"),
            ) {
                Text(stringResource(R.string.delete))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                enabled = !isDeleting,
                modifier = Modifier
                    .focusRequester(cancelFocusRequester)
                    .focusable()
                    .onGloballyPositioned { cancelFocusRequester.requestFocus() }
                    .testTag("delete_cancel"),
            ) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun EditScreen(
    existing: Subscription?,
    categories: List<String>,
    presetSelection: PresetSelection?,
    onSave: suspend (Subscription) -> Result<Unit>,
    onPreset: () -> Unit,
    onBack: () -> Unit,
) {
    val presetSelectDescription = stringResource(R.string.preset_select)
    val presetIcon = stringResource(R.string.preset_icon)
    val initialServiceName = presetSelection?.serviceName ?: existing?.serviceName.orEmpty()
    val initialAmount = presetSelection?.amount?.toString() ?: existing?.amount?.toString().orEmpty()
    val initialCategoryName = presetSelection?.categoryName ?: existing?.categoryName.orEmpty()
    val initialCycle = presetSelection?.billingCycle?.name ?: existing?.billingCycle?.name ?: BillingCycle.MONTHLY.name
    val initialCurrency = presetSelection?.currency?.name ?: existing?.currency?.name ?: Currency.JPY.name
    var serviceName by rememberSaveable(existing?.id, presetSelection?.key) { mutableStateOf(initialServiceName) }
    var amountText by rememberSaveable(existing?.id, presetSelection?.key) { mutableStateOf(initialAmount) }
    var categoryName by rememberSaveable(existing?.id, presetSelection?.key) { mutableStateOf(initialCategoryName) }
    var cycle by rememberSaveable(existing?.id, presetSelection?.key) { mutableStateOf(initialCycle) }
    var currency by rememberSaveable(existing?.id, presetSelection?.key) { mutableStateOf(initialCurrency) }
    var status by rememberSaveable(existing?.id) { mutableStateOf(existing?.status?.name ?: Status.ACTIVE.name) }
    var serviceError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var amountError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var categoryError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var saveError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var saving by remember(existing?.id) { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(presetSelection?.key) {
        presetSelection?.let { selection ->
            serviceName = selection.serviceName
            amountText = selection.amount.toString()
            categoryName = selection.categoryName
            cycle = selection.billingCycle.name
            currency = selection.currency.name
        }
    }

    fun save() {
        val validatedService = validateName(serviceName)
        val validatedAmount = validateAmount(amountText)
        val validatedCategory = validateOptionalName(categoryName)
        serviceError = validatedService.exceptionOrNull()?.message
        amountError = validatedAmount.exceptionOrNull()?.message
        categoryError = validatedCategory.exceptionOrNull()?.message
        saveError = false
        if (validatedService.isFailure || validatedAmount.isFailure || validatedCategory.isFailure) return
        val subscription = Subscription(
            serviceName = validatedService.getOrThrow(),
            billingCycle = BillingCycle.valueOf(cycle),
            amount = validatedAmount.getOrThrow(),
            currency = Currency.valueOf(currency),
            categoryName = validatedCategory.getOrThrow(),
            status = Status.valueOf(status),
            id = existing?.id.orEmpty(),
        )
        saving = true
        coroutineScope.launch {
            val result = try {
                onSave(subscription)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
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
        Modifier.fillMaxSize().verticalScroll(scrollState).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.edit_heading),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag("edit_heading"),
        )
        TextField(
            value = serviceName,
            onValueChange = { serviceName = it },
            label = { Text(stringResource(R.string.service_name)) },
            leadingIcon = {
                IconButton(
                    onClick = onPreset,
                    modifier = Modifier
                        .testTag("preset_search_button")
                        .semantics { contentDescription = presetSelectDescription },
                ) {
                    Text(presetIcon)
                }
            },
            isError = serviceError != null,
            modifier = Modifier.fillMaxWidth().testTag("service_name"),
        )
        serviceError?.let { ErrorMessage(it, "service_name_error") }

        TextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = { Text(stringResource(R.string.amount)) },
            isError = amountError != null,
            modifier = Modifier.fillMaxWidth().testTag("amount"),
        )
        amountError?.let { ErrorMessage(it, "amount_error") }

        Text(stringResource(R.string.billing_cycle), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(cycle == BillingCycle.MONTHLY.name, { cycle = BillingCycle.MONTHLY.name }, stringResource(R.string.monthly), "cycle_monthly")
            ChoiceChip(cycle == BillingCycle.ANNUAL.name, { cycle = BillingCycle.ANNUAL.name }, stringResource(R.string.annual), "cycle_annual")
        }

        Text(stringResource(R.string.currency), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(currency == Currency.JPY.name, { currency = Currency.JPY.name }, stringResource(R.string.jpy), "currency_jpy")
            ChoiceChip(currency == Currency.USD.name, { currency = Currency.USD.name }, stringResource(R.string.usd), "currency_usd")
        }

        TextField(
            value = categoryName,
            onValueChange = { categoryName = it },
            label = { Text(stringResource(R.string.category_name)) },
            isError = categoryError != null,
            modifier = Modifier.fillMaxWidth().testTag("category_name"),
        )
        categoryError?.let { ErrorMessage(it, "category_name_error") }
        if (categories.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories, key = { it }) { candidate ->
                    FilterChip(
                        selected = categoryName == candidate,
                        onClick = { categoryName = candidate },
                        label = { Text(candidate) },
                        modifier = Modifier.testTag("category_candidate_$candidate"),
                    )
                }
            }
        }

        if (existing != null) {
            Text(stringResource(R.string.status), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(status == Status.ACTIVE.name, { status = Status.ACTIVE.name }, stringResource(R.string.active), "status_active")
                ChoiceChip(status == Status.INACTIVE.name, { status = Status.INACTIVE.name }, stringResource(R.string.inactive), "status_inactive")
            }
        }

        Spacer(Modifier.height(4.dp))
        if (saveError) ErrorMessage(stringResource(R.string.save_error), "save_error")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onBack, enabled = !saving, modifier = Modifier.testTag("cancel_edit")) { Text(stringResource(R.string.cancel)) }
            Button(
                onClick = ::save,
                enabled = !saving,
                modifier = Modifier.testTag("save_subscription"),
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun LoadingEditScreen() {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text(stringResource(R.string.edit_loading), modifier = Modifier.testTag("edit_loading"))
    }
}

@Composable
private fun EditNotFoundScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.edit_not_found), modifier = Modifier.testTag("edit_not_found"))
        TextButton(onClick = onBack, modifier = Modifier.testTag("edit_not_found_back")) {
            Text(stringResource(R.string.back))
        }
    }
}

@Composable
private fun ChoiceChip(selected: Boolean, onClick: () -> Unit, label: String, tag: String) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) }, modifier = Modifier.testTag(tag))
}

@Composable
private fun ErrorMessage(message: String, tag: String) {
    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(tag))
}

@Composable
private fun PresetSearchScreen(
    presets: List<PresetEntity>,
    onBack: () -> Unit,
    onSelect: (PresetSelection) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPreset by remember { mutableStateOf<PresetEntity?>(null) }
    val filtered = filterPresets(presets, query, selectedCategory)
    val categories = presets.map { it.category }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)

    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.preset_search_heading), style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = onBack, modifier = Modifier.testTag("preset_back")) { Text(stringResource(R.string.back)) }
        }
        TextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.preset_search_hint)) },
            modifier = Modifier.fillMaxWidth().testTag("preset_search_field"),
        )
        Text(stringResource(R.string.preset_category_filter), style = MaterialTheme.typography.labelLarge)
        LazyRow(
            modifier = Modifier.fillMaxWidth().testTag("preset_category_filter"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text(stringResource(R.string.preset_all_categories)) },
                    modifier = Modifier.testTag("preset_category_all"),
                )
            }
            items(categories, key = { it }) { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                    label = { Text(category) },
                    modifier = Modifier.testTag("preset_category_$category"),
                )
            }
        }
        if (filtered.isEmpty()) {
            Text(stringResource(R.string.preset_empty), modifier = Modifier.testTag("preset_empty"))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("preset_results"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { "${it.service_id}:${it.plan_id}" }) { preset ->
                    PresetCard(preset = preset, onClick = {
                        if (availablePresetCycles(preset).size == 1) {
                            onSelect(presetSelection(preset, availablePresetCycles(preset).single()))
                        } else {
                            pendingPreset = preset
                        }
                    })
                }
            }
        }
    }

    pendingPreset?.let { preset ->
        val monthly = preset.monthly_price
        val annual = preset.annual_price
        AlertDialog(
            onDismissRequest = { pendingPreset = null },
            title = { Text(stringResource(R.string.preset_choose_cycle)) },
            text = { Text(preset.service_name + if (preset.plan_name.isEmpty()) "" else "（${preset.plan_name}）") },
            confirmButton = {
                if (monthly != null) {
                    TextButton(
                        onClick = {
                            pendingPreset = null
                            onSelect(presetSelection(preset, BillingCycle.MONTHLY))
                        },
                        modifier = Modifier.testTag("preset_choose_monthly"),
                    ) { Text(stringResource(R.string.preset_choose_monthly, formatPresetAmount(monthly), preset.currency)) }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (annual != null) {
                        TextButton(
                            onClick = {
                                pendingPreset = null
                                onSelect(presetSelection(preset, BillingCycle.ANNUAL))
                            },
                            modifier = Modifier.testTag("preset_choose_annual"),
                        ) { Text(stringResource(R.string.preset_choose_annual, formatPresetAmount(annual), preset.currency)) }
                    }
                    TextButton(
                        onClick = { pendingPreset = null },
                        modifier = Modifier.testTag("preset_choose_cancel"),
                    ) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
}

@Composable
private fun PresetCard(preset: PresetEntity, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag("preset_card_${preset.service_id}_${preset.plan_id}")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(preset.service_name, style = MaterialTheme.typography.titleMedium)
            if (preset.plan_name.isNotEmpty()) {
                Text(stringResource(R.string.preset_plan, preset.plan_name))
            }
            Text(preset.category)
            preset.monthly_price?.let { Text(stringResource(R.string.preset_monthly_price, formatPresetAmount(it), preset.currency)) }
            preset.annual_price?.let { Text(stringResource(R.string.preset_annual_price, formatPresetAmount(it), preset.currency)) }
        }
    }
}

private fun presetSelection(preset: PresetEntity, cycle: BillingCycle): PresetSelection = PresetSelection(
    key = "${preset.service_id}:${preset.plan_id}:${cycle.name}",
    serviceName = composePresetServiceName(preset),
    amount = presetPrice(preset, cycle) ?: error("選択した支払周期の価格がありません"),
    billingCycle = cycle,
    currency = Currency.valueOf(preset.currency),
    categoryName = preset.category,
)

private fun formatPresetAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.JAPAN).format(amount)

private fun formatYen(amount: Long): String = NumberFormat.getIntegerInstance(Locale.JAPAN).format(amount)

private fun formatYen(amount: BigInteger): String = NumberFormat.getIntegerInstance(Locale.JAPAN).format(amount)
