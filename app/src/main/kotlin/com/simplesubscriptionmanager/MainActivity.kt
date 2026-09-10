package com.simplesubscriptionmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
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
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PresetRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.DEFAULT_CATEGORY_COLOR
import com.simplesubscriptionmanager.domain.categoryListBackgroundColor
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.SummaryCategoryChartItem
import com.simplesubscriptionmanager.domain.SummaryCategoryItem
import com.simplesubscriptionmanager.domain.SummaryChartItem
import com.simplesubscriptionmanager.domain.SummaryPeriod
import com.simplesubscriptionmanager.domain.chartItems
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
import com.simplesubscriptionmanager.ui.CategoryInputResolution
import com.simplesubscriptionmanager.ui.filterCategoryCandidates
import com.simplesubscriptionmanager.ui.resolveCategoryInput
import com.simplesubscriptionmanager.ui.parseCategoryColor
import com.simplesubscriptionmanager.ui.categoryContentColor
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Home

/** Semantics-only visual contracts used by UI regression tests. */
object UiDesignSemantics {
    val Shape = SemanticsPropertyKey<String>("UiDesignShape")
    val ContainerColorRole = SemanticsPropertyKey<String>("UiDesignContainerColorRole")
    val CategoryColorHex = SemanticsPropertyKey<String>("CategoryColorHex")
    val AvatarColorRole = SemanticsPropertyKey<String>("AvatarColorRole")
    val VerticalOffsetDp = SemanticsPropertyKey<Int>("UiDesignVerticalOffsetDp")
}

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
            subscriptionsRepository = SubscriptionRepository(database),
            preferencesRepository = preferences,
            presetSynchronizer = synchronizer,
            presetReader = presetRepository,
            categoryRepository = CategoryRepository(database.categoryDao()),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SubscriptionManagerTheme { SubscriptionManagerApp(viewModel) } }
    }
}

private object Destinations {
    const val SUMMARY = "summary"
    const val LIST = "list"
    const val EDIT = "edit"
    const val EDIT_WITH_ID = "edit/{id}"
    const val PRESET_SEARCH = "preset_search"
    const val SETTINGS = "settings"
    const val CATEGORY = "category"
    const val CATEGORY_NEW = "category/new"
    const val CATEGORY_EDIT = "category/edit/{id}"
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
    saveSubscriptionWithCategory: suspend (Subscription, Category?) -> Result<Unit> = viewModel::saveWithCategory,
    saveExchangeRate: suspend (Long) -> Result<Unit> = viewModel::saveExchangeRate,
    deleteSubscription: suspend (Subscription) -> Result<Unit> = viewModel::delete,
    saveCategory: suspend (Category) -> Result<Unit> = viewModel::saveCategory,
    deleteCategory: suspend (Category) -> Result<Unit> = viewModel::deleteCategory,
) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var presetSelection by remember { mutableStateOf<PresetSelection?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val syncErrorMessage = stringResource(R.string.preset_sync_error)
    val savedMessage = stringResource(R.string.saved)
    val deletedMessage = stringResource(R.string.deleted)
    LaunchedEffect(state.presetSyncError) {
        if (state.presetSyncError) {
            snackbarHostState.showSnackbar(syncErrorMessage)
            viewModel.consumePresetSyncError()
        }
    }
    fun navigateToListWithMessage(message: String) {
        presetSelection = null
        navController.navigate(Destinations.LIST) {
            popUpTo(Destinations.LIST) { inclusive = false }
            launchSingleTop = true
        }
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }
    fun navigateToCategoryWithMessage(message: String) {
        navController.navigate(Destinations.CATEGORY) {
            popUpTo(Destinations.CATEGORY) { inclusive = false }
            launchSingleTop = true
        }
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val current = currentBackStackEntry?.destination?.route
    val showBottomBar = current == Destinations.SUMMARY || current == Destinations.LIST ||
        current == Destinations.SETTINGS || current == Destinations.CATEGORY ||
        current == Destinations.CATEGORY_NEW || current == Destinations.CATEGORY_EDIT ||
        current == Destinations.PRESET_SEARCH
    val tabs = listOf(
        Destinations.LIST to R.string.tab_list,
        Destinations.SUMMARY to R.string.tab_summary,
        Destinations.CATEGORY to R.string.tab_category,
        Destinations.SETTINGS to R.string.settings,
    )

    Scaffold(
        modifier = Modifier.testTag("app_scaffold").semantics {
            this[UiDesignSemantics.ContainerColorRole] = "background"
        },
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    modifier = Modifier.imePadding().testTag("bottom_navigation"),
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    tabs.forEach { (route, labelRes) ->
                        val iconContentDescription = if (route == Destinations.SETTINGS) {
                            stringResource(R.string.settings)
                        } else {
                            null
                        }
                        NavigationBarItem(
                            selected = current == route,
                            modifier = Modifier.testTag("tab_$route").semantics {
                                iconContentDescription?.let { contentDescription = it }
                            },
                            onClick = {
                                // Leaving an edit/preset route discards any in-memory preset selection.
                                presetSelection = null
                                navController.navigate(route) {
                                    popUpTo(Destinations.LIST) { saveState = true }
                                    launchSingleTop = true
                                    // Restoring LIST here can also restore its saved child edit route,
                                    // making the List tab appear to do nothing while editing.
                                    restoreState = route != Destinations.LIST
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = when (route) {
                                        Destinations.LIST -> Icons.AutoMirrored.Filled.List
                                        Destinations.SUMMARY -> Icons.Default.Home
                                        Destinations.CATEGORY -> Icons.Default.Star
                                        else -> Icons.Default.Settings
                                    },
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Destinations.LIST,
            modifier = Modifier.padding(padding),
            enterTransition = {
                if (targetState.destination.route == Destinations.EDIT || targetState.destination.route == Destinations.EDIT_WITH_ID) EnterTransition.None else fadeIn()
            },
            exitTransition = {
                if (targetState.destination.route == Destinations.EDIT || targetState.destination.route == Destinations.EDIT_WITH_ID) ExitTransition.None else fadeOut()
            },
            popEnterTransition = {
                if (initialState.destination.route == Destinations.EDIT || initialState.destination.route == Destinations.EDIT_WITH_ID) EnterTransition.None else fadeIn()
            },
            popExitTransition = {
                if (initialState.destination.route == Destinations.EDIT || initialState.destination.route == Destinations.EDIT_WITH_ID) ExitTransition.None else fadeOut()
            },
        ) {
            composable(Destinations.SUMMARY) {
                SummaryScreen(
                    state = state,
                    onAdd = { navController.navigate(Destinations.EDIT) },
                )
            }
            composable(Destinations.LIST) {
                ListScreen(
                    state = state,
                    onEdit = { id -> navController.navigate("${Destinations.EDIT}/$id") },
                    onAdd = { navController.navigate(Destinations.EDIT) },
                    onDelete = deleteSubscription,
                    onDeleteSuccess = { coroutineScope.launch { snackbarHostState.showSnackbar(deletedMessage) } },
                )
            }
            composable(Destinations.EDIT) {
                EditScreen(
                    existing = null,
                    categories = state.categories,
                    categoriesLoaded = state.categoriesLoaded,
                    categoryLoadError = state.categoryLoadError,
                    onSave = { subscription, category ->
                        if (category == null) saveSubscription(subscription)
                        else saveSubscriptionWithCategory(subscription, category)
                    },
                    onSaveSuccess = { navigateToListWithMessage(savedMessage) },
                    presetSelection = presetSelection,
                    onPreset = { navController.navigate(Destinations.PRESET_SEARCH) },
                    onBack = { presetSelection = null; navController.popBackStack() },
                    onRetryCategories = viewModel::retryCategories,
                )
            }
            composable(
                Destinations.EDIT_WITH_ID,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val existing = state.subscriptions.firstOrNull { it.id == entry.arguments?.getString("id") }
                when {
                    !state.subscriptionsLoaded -> LoadingEditScreen(onBack = { navController.popBackStack() })
                    existing == null -> EditNotFoundScreen(onBack = { navController.popBackStack() })
                    else -> EditScreen(
                        existing = existing,
                        categories = state.categories,
                        categoriesLoaded = state.categoriesLoaded,
                        categoryLoadError = state.categoryLoadError,
                        onSave = { subscription, category ->
                            if (category == null) saveSubscription(subscription)
                            else saveSubscriptionWithCategory(subscription, category)
                        },
                        onSaveSuccess = { navigateToListWithMessage(savedMessage) },
                        presetSelection = presetSelection,
                        onPreset = { navController.navigate(Destinations.PRESET_SEARCH) },
                        onBack = { presetSelection = null; navController.popBackStack() },
                        onRetryCategories = viewModel::retryCategories,
                    )
                }
            }
            composable(Destinations.PRESET_SEARCH) {
                PresetSearchScreen(
                    presets = state.presets,
                    presetsLoaded = state.presetsLoaded,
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
                        onSaveSuccess = { navigateToListWithMessage(savedMessage) },
                    )
                } else {
                    SettingsLoadingScreen()
                }
            }
            composable(Destinations.CATEGORY) {
                CategoryManagementScreen(
                    categories = state.categories,
                    loaded = state.categoriesLoaded,
                    loadError = state.categoryLoadError,
                    onAdd = { navController.navigate(Destinations.CATEGORY_NEW) },
                    onEdit = { id -> navController.navigate("category/edit/$id") },
                    onDelete = deleteCategory,
                    onDeleted = { coroutineScope.launch { snackbarHostState.showSnackbar(deletedMessage) } },
                    onRetry = viewModel::retryCategories,
                )
            }
            composable(Destinations.CATEGORY_NEW) {
                when {
                    !state.categoriesLoaded -> CategoryEditorLoadingScreen(onBack = { navController.popBackStack() })
                    state.categoryLoadError -> CategoryEditorLoadErrorScreen(
                        onRetry = viewModel::retryCategories,
                        onBack = { navController.popBackStack() },
                    )
                    else -> CategoryEditorScreen(
                        existing = null,
                        categories = state.categories,
                        onSave = saveCategory,
                        onSaved = { navigateToCategoryWithMessage(savedMessage) },
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(
                Destinations.CATEGORY_EDIT,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val category = state.categories.firstOrNull { it.id == entry.arguments?.getString("id") }
                if (!state.categoriesLoaded) {
                    CategoryEditorLoadingScreen(onBack = { navController.popBackStack() })
                } else if (state.categoryLoadError) {
                    CategoryEditorLoadErrorScreen(
                        onRetry = viewModel::retryCategories,
                        onBack = { navController.popBackStack() },
                    )
                } else if (category == null) {
                    EditNotFoundScreen(onBack = { navController.popBackStack() })
                } else {
                    CategoryEditorScreen(
                        existing = category,
                        categories = state.categories,
                        onSave = saveCategory,
                        onSaved = { navigateToCategoryWithMessage(savedMessage) },
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SummaryScreen(state: com.simplesubscriptionmanager.ui.MainUiState, onAdd: () -> Unit) {
    var annual by rememberSaveable { mutableStateOf(false) }
    var selectedCategoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedItemKey by rememberSaveable { mutableStateOf<String?>(null) }
    var rootOtherSelected by rememberSaveable { mutableStateOf(false) }
    val addDescription = stringResource(R.string.add_subscription)
    val summaryResult = if (annual) state.annualSummary else state.monthlySummary
    val summary = summaryResult.getOrNull()
    val uncategorizedKey = "__uncategorized__"
    val otherKey = "__other__"
    val selectedCategory = summary?.categories?.firstOrNull {
        (it.categoryId ?: uncategorizedKey) == selectedCategoryKey
    }
    val detailChartItems = selectedCategory?.chartItems().orEmpty()
    val rootChartItems = summary?.chartItems().orEmpty()
    val neutralColor = MaterialTheme.colorScheme.outline
    val backgroundColor = MaterialTheme.colorScheme.background
    val fontScale = LocalDensity.current.fontScale
    val totalLabel = stringResource(if (annual) R.string.annual_total else R.string.monthly_total)
    val otherLabel = stringResource(R.string.summary_other)
    val categoryNoneLabel = stringResource(R.string.category_none)

    LaunchedEffect(selectedCategoryKey, summary) {
        if (selectedCategoryKey != null && selectedCategory == null) {
            selectedCategoryKey = null
            selectedItemKey = null
        }
    }
    LaunchedEffect(selectedItemKey, selectedCategory) {
        val key = selectedItemKey
        if (key != null && key != otherKey && selectedCategory?.subscriptions?.none { it.subscription.id == key } != false) {
            selectedItemKey = null
        }
    }
    LaunchedEffect(annual, selectedCategoryKey, selectedItemKey) {
        val selectedMovedToOther = detailChartItems.filterIsInstance<SummaryChartItem.Other>()
            .flatMap { it.items }
            .any { it.subscription.id == selectedItemKey }
        if (selectedMovedToOther) selectedItemKey = otherKey
    }

    fun leaveSummaryContext() {
        when {
            selectedCategoryKey != null -> {
                selectedCategoryKey = null
                selectedItemKey = null
            }
            rootOtherSelected -> rootOtherSelected = false
        }
    }
    BackHandler(selectedCategoryKey != null || rootOtherSelected) { leaveSummaryContext() }

    val selectedDetailItem = selectedCategory?.subscriptions?.firstOrNull { it.subscription.id == selectedItemKey }
    val selectedOther = detailChartItems.filterIsInstance<SummaryChartItem.Other>().firstOrNull()
    val centerAmount = when {
        selectedItemKey == otherKey -> selectedOther?.amount
        selectedDetailItem != null -> selectedDetailItem.amount
        selectedCategory != null -> selectedCategory.amount
        rootOtherSelected -> rootChartItems.filterIsInstance<SummaryCategoryChartItem.Other>().firstOrNull()?.amount
        else -> summary?.total
    }
    val centerTitle = when {
        selectedItemKey == otherKey || rootOtherSelected -> otherLabel
        selectedDetailItem != null -> selectedDetailItem.subscription.serviceName
        else -> totalLabel
    }
    val totalText = centerAmount?.display?.let { total ->
        if (total.isCapped) stringResource(R.string.capped_amount, total.amount.toString())
        else stringResource(R.string.yen_amount, formatYen(total.amount))
    }.orEmpty()
    val centerAmountText = summaryCenterAmountText(totalText, annual)
    val totalAccessibility = stringResource(R.string.summary_total_accessibility, centerTitle, totalText)
    Scaffold(
        floatingActionButton = {
            if (state.subscriptionsLoaded) {
                FloatingActionButton(
                    onClick = onAdd,
                    shape = CircleShape,
                    modifier = Modifier.offset(y = 8.dp).testTag("summary_fab").semantics {
                        contentDescription = addDescription
                        this[UiDesignSemantics.Shape] = "circle"
                        this[UiDesignSemantics.VerticalOffsetDp] = 8
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                }
            }
        },
    ) { innerPadding ->
        if (!state.subscriptionsLoaded) {
            Column(
                Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.summary_heading), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.fillMaxWidth().testTag("summary_heading"))
                CircularProgressIndicator(modifier = Modifier.testTag("summary_loading"))
                Text(stringResource(R.string.summary_loading))
            }
        } else if (summaryResult.isFailure) {
            Column(Modifier.fillMaxSize().padding(innerPadding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Text(stringResource(R.string.summary_heading), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("summary_heading"))
                Text(stringResource(R.string.summary_error), modifier = Modifier.testTag("summary_error"))
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (selectedCategoryKey != null) {
                        IconButton(onClick = ::leaveSummaryContext, modifier = Modifier.testTag("summary_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                    Text(
                        selectedCategory?.categoryName ?: if (selectedCategory != null) categoryNoneLabel else stringResource(R.string.summary_heading),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.testTag("summary_heading"),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val chartSlices = if (selectedCategory != null) {
                    detailChartItems.map { item ->
                        when (item) {
                            is SummaryChartItem.SubscriptionItem -> DonutSlice(
                                item.item.subscription.id,
                                item.item.subscription.serviceName,
                                item.amount.exactYen.toDouble(),
                                selectedCategory.categoryColor?.let(::parseCategoryColor) ?: neutralColor,
                                "${item.item.subscription.serviceName}、${summaryPeriodAmount(item.amount.display, annual)}、${if (item.item.subscription.billingCycle == BillingCycle.MONTHLY) stringResource(R.string.monthly) else stringResource(R.string.annual)}。${if (selectedItemKey == item.item.subscription.id) stringResource(R.string.summary_deselect_item, item.item.subscription.serviceName) else stringResource(R.string.summary_select_item, item.item.subscription.serviceName)}",
                            )
                            is SummaryChartItem.Other -> DonutSlice(otherKey, otherLabel, item.amount.exactYen.toDouble(), neutralColor, "${otherLabel}、${summaryPeriodAmount(item.amount.display, annual)}。${if (selectedItemKey == otherKey) stringResource(R.string.summary_deselect_item, otherLabel) else stringResource(R.string.summary_select_item, otherLabel)}")
                        }
                    }
                } else {
                    rootChartItems.map { item ->
                        when (item) {
                            is SummaryCategoryChartItem.CategoryItem -> DonutSlice(
                                item.item.categoryId ?: uncategorizedKey,
                                item.item.categoryName ?: categoryNoneLabel,
                                item.amount.exactYen.toDouble(),
                                item.item.categoryColor?.let(::parseCategoryColor) ?: neutralColor,
                                "${item.item.categoryName ?: categoryNoneLabel}、${summaryPeriodAmount(item.amount.display, annual)}。${stringResource(R.string.summary_open_category, item.item.categoryName ?: categoryNoneLabel)}",
                            )
                            is SummaryCategoryChartItem.Other -> DonutSlice(otherKey, otherLabel, item.amount.exactYen.toDouble(), neutralColor, "${otherLabel}、${summaryPeriodAmount(item.amount.display, annual)}。${if (rootOtherSelected) stringResource(R.string.summary_deselect_item, otherLabel) else stringResource(R.string.summary_select_item, otherLabel)}")
                        }
                    }
                }
                val chartSelectedKey = when {
                    selectedCategory != null && selectedDetailItem?.amount?.exactYen?.signum() == 0 -> null
                    selectedCategory != null -> selectedItemKey
                    rootOtherSelected -> otherKey
                    else -> null
                }
                SummaryDonutChart(
                    slices = chartSlices,
                    selectedKey = chartSelectedKey,
                    onSliceClick = { slice ->
                        if (selectedCategory != null) {
                            selectedItemKey = if (selectedItemKey == slice.key) null else slice.key
                        } else if (slice.key == otherKey) {
                            rootOtherSelected = !rootOtherSelected
                        } else {
                            selectedCategoryKey = slice.key
                            rootOtherSelected = false
                        }
                    },
                    onCenterClick = { annual = !annual },
                    centerDescription = totalAccessibility,
                    centerActionLabel = stringResource(R.string.toggle_period),
                    backgroundColor = backgroundColor,
                    diameter = if (fontScale >= 1.6f) 168.dp else 180.dp,
                    modifier = Modifier.testTag("summary_donut"),
                ) {
                    Column(
                        modifier = Modifier.clearAndSetSemantics { },
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    ) {
                        if (centerTitle != totalLabel) Text(centerTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            centerAmountText,
                            style = MaterialTheme.typography.headlineMedium,
                            fontSize = summaryCenterAmountFontSizeSp(centerAmountText).sp,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    stringResource(R.string.summary_toggle_hint),
                    modifier = Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.subscriptions.isEmpty()) {
                    Text(stringResource(R.string.empty_subscriptions), style = MaterialTheme.typography.bodyMedium)
                } else if (summary?.categories?.isEmpty() == true) {
                    Text(stringResource(R.string.summary_no_active), style = MaterialTheme.typography.bodyMedium)
                }

                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedCategory == null) {
                        val otherCategoryIds = rootChartItems.filterIsInstance<SummaryCategoryChartItem.Other>()
                            .flatMap { it.items }
                            .map { it.categoryId ?: uncategorizedKey }
                            .toSet()
                        summary?.categories?.forEach { category ->
                            SummaryAmountRow(
                                key = category.categoryId ?: uncategorizedKey,
                                label = category.categoryName ?: categoryNoneLabel,
                                amount = category.amount.display,
                                annual = annual,
                                color = category.categoryColor?.let(::parseCategoryColor) ?: neutralColor,
                                selected = rootOtherSelected && (category.categoryId ?: uncategorizedKey) in otherCategoryIds,
                                billingCycle = null,
                                onClick = {
                                    selectedCategoryKey = category.categoryId ?: uncategorizedKey
                                    rootOtherSelected = false
                                },
                            )
                        }
                    } else {
                        val otherSubscriptionIds = detailChartItems.filterIsInstance<SummaryChartItem.Other>()
                            .flatMap { it.items }
                            .map { it.subscription.id }
                            .toSet()
                        selectedCategory.subscriptions.forEach { item ->
                            val key = if (item.subscription.id in otherSubscriptionIds) otherKey else item.subscription.id
                            SummaryAmountRow(
                                key = item.subscription.id,
                                label = item.subscription.serviceName,
                                amount = item.amount.display,
                                annual = annual,
                                color = selectedCategory.categoryColor?.let(::parseCategoryColor) ?: neutralColor,
                                selected = selectedItemKey == key,
                                billingCycle = item.subscription.billingCycle,
                                onClick = { selectedItemKey = if (selectedItemKey == key) null else key },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryAmountRow(
    key: String,
    label: String,
    amount: com.simplesubscriptionmanager.domain.TotalYen,
    annual: Boolean,
    color: Color,
    selected: Boolean,
    billingCycle: BillingCycle?,
    onClick: () -> Unit,
) {
    val periodAmount = summaryPeriodAmount(amount, annual)
    val selectionLabel = stringResource(if (selected) R.string.summary_selected else R.string.summary_not_selected)
    val actionLabel = stringResource(if (selected) R.string.summary_deselect_item else R.string.summary_select_item, label)
    val cycleLabel = billingCycle?.let { stringResource(if (it == BillingCycle.MONTHLY) R.string.monthly else R.string.annual) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("summary_row_$key")
            .clickable(role = Role.Button, onClickLabel = actionLabel, onClick = onClick)
            .semantics {
                this.contentDescription = listOfNotNull(label, periodAmount, cycleLabel, selectionLabel).joinToString("、")
                this.selected = selected
            },
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        shadowElevation = 2.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(12.dp).background(color, androidx.compose.foundation.shape.CircleShape))
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(periodAmount, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun summaryPeriodAmount(amount: com.simplesubscriptionmanager.domain.TotalYen, annual: Boolean): String {
    val amountText = if (amount.isCapped) stringResource(R.string.capped_amount, amount.amount.toString()) else formatYen(amount.amount)
    return stringResource(if (annual) R.string.annual_yen_amount else R.string.monthly_yen_amount, amountText)
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ListScreen(
    state: com.simplesubscriptionmanager.ui.MainUiState,
    onEdit: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: suspend (Subscription) -> Result<Unit>,
    onDeleteSuccess: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showInactive by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val addDescription = stringResource(R.string.add_subscription)
    val inactiveDescription = stringResource(R.string.show_inactive)
    val clearDescription = stringResource(R.string.clear_search)
    val subscriptions = filterSubscriptions(state.subscriptions, query, showInactive)
    val pendingDelete = pendingDeleteId?.let { id -> state.subscriptions.firstOrNull { it.id == id } }
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.testTag("list_top_bar").semantics {
                    this[UiDesignSemantics.ContainerColorRole] = "background"
                },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.list_heading),
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.testTag("list_heading"),
                        )
                        Text(
                            stringResource(
                                R.string.active_subscription_count,
                                state.subscriptions.count { it.status == Status.ACTIVE },
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier.offset(y = 8.dp).testTag("list_fab").semantics {
                    contentDescription = addDescription
                    this[UiDesignSemantics.Shape] = "circle"
                    this[UiDesignSemantics.VerticalOffsetDp] = 8
                },
            ) { Icon(Icons.Default.Add, contentDescription = null) }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_service)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.semantics { contentDescription = clearDescription }) {
                                Icon(Icons.Default.Close, contentDescription = null)
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        disabledContainerColor = MaterialTheme.colorScheme.background,
                        errorContainerColor = MaterialTheme.colorScheme.background,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("search_service").semantics {
                        this[UiDesignSemantics.ContainerColorRole] = "background"
                        this[UiDesignSemantics.Shape] = "rounded"
                    },
                    shape = MaterialTheme.shapes.medium,
                )
            }
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Start) {
                    FilterChip(
                        selected = showInactive,
                        onClick = { showInactive = !showInactive },
                        label = { Text(stringResource(R.string.show_inactive)) },
                        modifier = Modifier.semantics { contentDescription = inactiveDescription },
                    )
                }
            }
            if (!state.subscriptionsLoaded) {
                item {
                    LoadingState(message = stringResource(R.string.list_loading), tag = "list_loading")
                }
            } else if (state.subscriptions.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.list_empty_unregistered), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("list_empty_unregistered"))
                        Text(stringResource(R.string.empty_subscriptions))
                        Text(stringResource(R.string.first_add_subscription))
                    }
                }
            } else if (subscriptions.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.list_empty_filter), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("list_empty_filter"))
                        Text(stringResource(R.string.empty_filter_hint))
                    }
                }
            } else {
                items(subscriptions, key = { it.id }) { subscription ->
                    SubscriptionRow(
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
                            onDeleteSuccess()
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
private fun SubscriptionRow(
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
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
            ) {
                if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                    Row(
                        Modifier.fillMaxSize()
                            .padding(horizontal = 20.dp)
                            .testTag("subscription_dismiss_background_${subscription.id}"),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
    ) {
        val inactive = subscription.status == Status.INACTIVE
        val amount = if (subscription.billingCycle == BillingCycle.MONTHLY) {
            monthlyAmountYenExact(subscription, exchangeRate).getOrNull()
        } else {
            annualAmountYenExact(subscription, exchangeRate).getOrNull()
        }
        val priceText = if (subscription.billingCycle == BillingCycle.MONTHLY) {
            stringResource(R.string.monthly_yen_amount, amount?.let(::formatYen).orEmpty())
        } else {
            stringResource(R.string.annual_yen_amount, amount?.let(::formatYen).orEmpty())
        }
        val metaText = subscription.categoryName
        val inactiveLabel = stringResource(R.string.inactive)
        val deleteActionLabel = stringResource(R.string.delete)
        val categoryBackground = subscription.categoryColor?.let(::categoryListBackgroundColor)?.let(::parseCategoryColor)
        val avatarBackground = subscription.categoryColor?.let(::parseCategoryColor) ?: MaterialTheme.colorScheme.secondary
        val avatarContent = categoryContentColor(avatarBackground)
        val cardContent = categoryBackground?.let(::categoryContentColor) ?: MaterialTheme.colorScheme.onSurface
        val largeText = LocalDensity.current.fontScale >= 1.5f
        val cardColors = categoryBackground?.let {
            CardDefaults.cardColors(containerColor = it, contentColor = cardContent)
        } ?: CardDefaults.cardColors()
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            colors = cardColors,
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onEdit)
                    .testTag("subscription_card_${subscription.id}")
                    .semantics {
                        this[UiDesignSemantics.CategoryColorHex] = subscription.categoryColor ?: "none"
                        this[UiDesignSemantics.Shape] = "rounded"
                        contentDescription = buildString {
                            append(subscription.serviceName)
                            append("、")
                            append(priceText)
                            metaText?.let { append("、"); append(it) }
                            if (inactive) { append("、"); append(inactiveLabel) }
                            append("、編集可能")
                        }
                        customActions = listOf(
                            CustomAccessibilityAction(deleteActionLabel) {
                                onRequestDelete()
                                true
                            },
                        )
                    }
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(avatarBackground, CircleShape)
                        .testTag("subscription_avatar_${subscription.id}")
                        .semantics {
                            this[UiDesignSemantics.AvatarColorRole] = if (subscription.categoryColor == null) {
                                "uncategorized-neutral"
                            } else {
                                "category"
                            }
                        },
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    Text(
                        subscription.serviceName.trim().firstOrNull()?.uppercase() ?: "?",
                        color = avatarContent,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        subscription.serviceName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = cardContent,
                        modifier = Modifier.testTag("subscription_service_${subscription.id}"),
                    )
                    Text(
                        metaText ?: if (subscription.billingCycle == BillingCycle.MONTHLY) stringResource(R.string.monthly) else stringResource(R.string.annual),
                        style = MaterialTheme.typography.bodySmall,
                        color = cardContent.copy(alpha = 0.66f),
                        modifier = Modifier.testTag("subscription_meta_${subscription.id}"),
                    )
                    if (largeText) {
                        Text(
                            priceText,
                            style = MaterialTheme.typography.titleMedium,
                            color = cardContent,
                            modifier = Modifier.testTag("subscription_amount_${subscription.id}"),
                        )
                    }
                    if (inactive) {
                        Text(inactiveLabel, style = MaterialTheme.typography.labelLarge, color = cardContent)
                    }
                }
                if (!largeText) {
                    Text(
                        priceText,
                        style = MaterialTheme.typography.titleMedium,
                        color = cardContent,
                        modifier = Modifier.wrapContentWidth().testTag("subscription_amount_${subscription.id}"),
                    )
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
        title = { Text(serviceName, modifier = Modifier.testTag("delete_title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.delete_message))
                if (showError) {
                    Text(
                        stringResource(R.string.delete_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("delete_error"),
                    )
                }
                if (isDeleting) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.height(20.dp).fillMaxWidth(0.08f), strokeWidth = 2.dp)
                        Text(stringResource(R.string.deleting))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isDeleting,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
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
private fun RowScope.RectangularChoiceToggle(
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
                    this[UiDesignSemantics.Shape] = "rectangle"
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
) {
    val presetSelectDescription = stringResource(R.string.preset_select)
    val backDescription = stringResource(R.string.back)
    val serviceNameLabel = stringResource(R.string.service_name)
    val amountLabel = stringResource(R.string.amount)
    val categoryNameLabel = stringResource(R.string.category_name)
    val initialServiceName = presetSelection?.serviceName ?: existing?.serviceName.orEmpty()
    val initialAmount = presetSelection?.amount?.toString() ?: existing?.amount?.toString().orEmpty()
    val initialCategoryName = presetSelection?.categoryName ?: existing?.categoryName.orEmpty()
    val initialCycle = presetSelection?.billingCycle?.name ?: existing?.billingCycle?.name ?: BillingCycle.MONTHLY.name
    val initialCurrency = presetSelection?.currency?.name ?: existing?.currency?.name ?: Currency.JPY.name
    val formKey = existing?.id ?: "new-registration"
    val presetKey = presetSelection?.key ?: "no-preset"
    var serviceName by rememberSaveable(formKey, presetKey) { mutableStateOf(initialServiceName) }
    var amountText by rememberSaveable(formKey, presetKey) { mutableStateOf(initialAmount) }
    var categoryName by rememberSaveable(formKey, presetKey) { mutableStateOf(initialCategoryName) }
    var cycle by rememberSaveable(formKey, presetKey) { mutableStateOf(initialCycle) }
    var currency by rememberSaveable(formKey, presetKey) { mutableStateOf(initialCurrency) }
    var status by rememberSaveable(existing?.id) { mutableStateOf(existing?.status?.name ?: Status.ACTIVE.name) }
    var serviceError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var amountError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var categoryError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    var saveError by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var saving by remember(existing?.id) { mutableStateOf(false) }
    var focusField by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val serviceFocusRequester = remember { FocusRequester() }
    val amountFocusRequester = remember { FocusRequester() }
    val categoryFocusRequester = remember { FocusRequester() }
    val initialForm = listOf(
        existing?.serviceName.orEmpty(),
        existing?.amount?.toString().orEmpty(),
        existing?.categoryName.orEmpty(),
        existing?.billingCycle?.name ?: BillingCycle.MONTHLY.name,
        existing?.currency?.name ?: Currency.JPY.name,
        existing?.status?.name ?: Status.ACTIVE.name,
    )
    val currentForm = listOf(serviceName, amountText, categoryName, cycle, currency, status)
    val isDirty = currentForm != initialForm
    val categoryResolution = resolveCategoryInput(categories, categoryName)
    val categoryReady = categoryName.trimEnd().isBlank() || (categoriesLoaded && !categoryLoadError)
    val currentInputValid = validateName(serviceName).isSuccess &&
        validateAmount(amountText).isSuccess &&
        validateOptionalName(categoryName).isSuccess && categoryReady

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
        focusField = when {
            validatedService.isFailure -> "service"
            validatedAmount.isFailure -> "amount"
            validatedCategory.isFailure -> "category"
            else -> null
        }
        if (!isDirty || validatedService.isFailure || validatedAmount.isFailure || validatedCategory.isFailure) return
        val subscription = Subscription(
            serviceName = validatedService.getOrThrow(),
            billingCycle = BillingCycle.valueOf(cycle),
            amount = validatedAmount.getOrThrow(),
            currency = Currency.valueOf(currency),
            categoryName = when (val resolution = categoryResolution) {
                CategoryInputResolution.None -> null
                is CategoryInputResolution.Existing -> resolution.category.name
                is CategoryInputResolution.New -> resolution.name
            },
            categoryId = (categoryResolution as? CategoryInputResolution.Existing)?.category?.id,
            categoryColor = when (val resolution = categoryResolution) {
                CategoryInputResolution.None -> null
                is CategoryInputResolution.Existing -> resolution.category.color
                is CategoryInputResolution.New -> resolution.color
            },
            status = Status.valueOf(status),
            id = existing?.id.orEmpty(),
        )
        saving = true
        coroutineScope.launch {
            val result = try {
                val requestedCategory = when (val resolution = categoryResolution) {
                    CategoryInputResolution.None -> null
                    is CategoryInputResolution.Existing -> resolution.category
                    is CategoryInputResolution.New -> Category(name = resolution.name, color = resolution.color)
                }
                onSave(subscription, requestedCategory)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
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
        // The app-level Scaffold already applies system bars. This nested Scaffold
        // only needs to contribute its TopAppBar height to innerPadding.
        contentWindowInsets = WindowInsets(0),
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
                        stringResource(if (existing == null) R.string.new_registration else R.string.edit_registration),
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
            Column(
                Modifier.weight(1f).verticalScroll(scrollState).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val inputColors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    disabledContainerColor = MaterialTheme.colorScheme.surface,
                    errorContainerColor = MaterialTheme.colorScheme.surface,
                )
                val unchangedCategoryInputColors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.background,
                    unfocusedContainerColor = MaterialTheme.colorScheme.background,
                    disabledContainerColor = MaterialTheme.colorScheme.background,
                    errorContainerColor = MaterialTheme.colorScheme.background,
                )
                Text(stringResource(R.string.service_name), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                    OutlinedTextField(
                        value = serviceName,
                        onValueChange = { serviceName = it; serviceError = validateName(it).exceptionOrNull()?.message; saveError = false },
                        label = null,
                        colors = inputColors,
                        isError = serviceError != null,
                        supportingText = { FieldSupportingText(serviceError, "service_name_error") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).focusRequester(serviceFocusRequester).testTag("service_name").semantics {
                            contentDescription = serviceNameLabel
                            this[UiDesignSemantics.Shape] = "rounded"
                            this[UiDesignSemantics.ContainerColorRole] = "surface"
                            serviceError?.let { message -> error(message); liveRegion = LiveRegionMode.Polite }
                        },
                    )
                    IconButton(
                        onClick = onPreset,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("preset_search_button").semantics { contentDescription = presetSelectDescription },
                    ) { Icon(Icons.Default.Search, contentDescription = null) }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.currency), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            RectangularChoiceToggle(
                                label = stringResource(R.string.jpy),
                                selected = currency == Currency.JPY.name,
                                tag = "currency_jpy",
                                accessibilityDescription = if (currency == Currency.JPY.name) {
                                    stringResource(R.string.currency_toggle_accessibility, stringResource(R.string.jpy), stringResource(R.string.usd))
                                } else {
                                    stringResource(R.string.toggle_unselected_accessibility, stringResource(R.string.jpy))
                                },
                                onClick = { currency = if (currency == Currency.JPY.name) Currency.USD.name else Currency.JPY.name },
                            )
                            RectangularChoiceToggle(
                                label = stringResource(R.string.usd),
                                selected = currency == Currency.USD.name,
                                tag = "currency_usd",
                                accessibilityDescription = if (currency == Currency.USD.name) {
                                    stringResource(R.string.currency_toggle_accessibility, stringResource(R.string.usd), stringResource(R.string.jpy))
                                } else {
                                    stringResource(R.string.toggle_unselected_accessibility, stringResource(R.string.usd))
                                },
                                onClick = { currency = if (currency == Currency.USD.name) Currency.JPY.name else Currency.USD.name },
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.billing_cycle), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            RectangularChoiceToggle(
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
                            RectangularChoiceToggle(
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

                Text(stringResource(R.string.amount), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Column(Modifier.fillMaxWidth().then(if (amountError != null) Modifier.testTag("amount_error") else Modifier)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it; amountError = validateAmount(it).exceptionOrNull()?.message; saveError = false },
                        label = null,
                        leadingIcon = { Text(if (currency == Currency.JPY.name) "￥" else "$", color = MaterialTheme.colorScheme.onSurface) },
                        trailingIcon = { Text(if (cycle == BillingCycle.MONTHLY.name) "/月" else "/年", color = MaterialTheme.colorScheme.onSurface) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = inputColors,
                        isError = amountError != null,
                        supportingText = { FieldSupportingText(amountError, "amount_error_supporting") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().focusRequester(amountFocusRequester).testTag("amount").semantics {
                            contentDescription = amountLabel
                            this[UiDesignSemantics.Shape] = "rounded"
                            this[UiDesignSemantics.ContainerColorRole] = "surface"
                            amountError?.let { message -> error(message); liveRegion = LiveRegionMode.Polite }
                        },
                    )
                }

                Text(stringResource(R.string.category_name), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                TextField(
                    value = categoryName,
                    onValueChange = { value ->
                        categoryName = value
                        categoryError = validateOptionalName(value).exceptionOrNull()?.message
                        saveError = false
                    },
                    label = null,
                    colors = unchangedCategoryInputColors,
                    enabled = categoriesLoaded && !categoryLoadError,
                    isError = categoryError != null,
                    supportingText = { FieldSupportingText(categoryError, "category_name_error") },
                    modifier = Modifier.fillMaxWidth().focusRequester(categoryFocusRequester).testTag("category_name").semantics {
                        contentDescription = categoryNameLabel
                        categoryError?.let { message -> error(message); liveRegion = LiveRegionMode.Polite }
                    },
                )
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
                    else -> {
                        val candidates = filterCategoryCandidates(categories, categoryName)
                        if (categoryResolution !is CategoryInputResolution.Existing) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                candidates.forEach { candidate ->
                                    CategoryCandidateRow(
                                        category = candidate,
                                        onClick = {
                                            categoryName = candidate.name
                                            categoryError = null
                                            saveError = false
                                        },
                                    )
                                }
                            }
                        }
                        when (val resolution = categoryResolution) {
                            is CategoryInputResolution.Existing -> SelectedCategoryColor(resolution.category)
                            is CategoryInputResolution.New -> Unit
                            CategoryInputResolution.None -> Unit
                        }
                    }
                }
                if (existing != null) {
                    Text(stringResource(R.string.status), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(status == Status.ACTIVE.name, { status = Status.ACTIVE.name }, SegmentedButtonDefaults.itemShape(0, 2), Modifier.testTag("status_active")) { Text(stringResource(R.string.active)) }
                        SegmentedButton(status == Status.INACTIVE.name, { status = Status.INACTIVE.name }, SegmentedButtonDefaults.itemShape(1, 2), Modifier.testTag("status_inactive")) { Text(stringResource(R.string.inactive)) }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .testTag("edit_save_footer")
                    .semantics { this[UiDesignSemantics.ContainerColorRole] = "background" },
            ) {
                Button(
                    onClick = ::save,
                    enabled = !saving && isDirty && currentInputValid,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 48.dp).testTag("save_subscription"),
                ) {
                    if (saving) CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.save))
                }
            }
        }
    }
}

@Composable
private fun CategoryCandidateRow(category: Category, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("category_candidate_${category.id}")
            .semantics { contentDescription = "${category.name}、${category.color}" }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        CategoryColorSwatch(category.color)
        Text(category.name, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SelectedCategoryColor(category: Category) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("selected_category_color")
            .semantics { contentDescription = "選択中のカテゴリ、${category.name}、${category.color}。色はカテゴリ画面で変更できます" },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        CategoryColorSwatch(category.color)
        Text(category.name, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.category_color_read_only), style = MaterialTheme.typography.bodySmall)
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
@OptIn(ExperimentalMaterial3Api::class)
private fun LoadingEditScreen(onBack: () -> Unit) {
    val backDescription = stringResource(R.string.back)
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = backDescription }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                title = { Text(stringResource(R.string.edit_registration), modifier = Modifier.testTag("edit_heading")) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(modifier = Modifier.height(24.dp))
            Text(stringResource(R.string.edit_loading), modifier = Modifier.testTag("edit_loading"))
        }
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
private fun ErrorMessage(message: String, tag: String, modifier: Modifier = Modifier) {
    Text(
        message,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.testTag(tag).semantics {
            error(message)
            liveRegion = LiveRegionMode.Polite
        },
    )
}

@Composable
private fun FieldSupportingText(message: String?, tag: String) {
    if (message != null) {
        Text(
            message,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag(tag).semantics {
                error(message)
                liveRegion = LiveRegionMode.Polite
            },
        )
    }
}

@Composable
private fun LoadingState(message: String, tag: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(modifier = Modifier.height(24.dp))
        Text(message, modifier = Modifier.testTag(tag))
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
private fun PresetSearchScreen(
    presets: List<PresetEntity>,
    presetsLoaded: Boolean,
    onBack: () -> Unit,
    onSelect: (PresetSelection) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var categoriesExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingPreset by remember { mutableStateOf<PresetEntity?>(null) }
    val filtered = filterPresets(presets, query, selectedCategory)
    val categories = presets.map { it.category }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
    val backDescription = stringResource(R.string.back)
    val clearDescription = stringResource(R.string.clear_search)
    val selectedCategoryDescription = selectedCategory ?: stringResource(R.string.preset_all_categories)
    val categoryFilterDescription = stringResource(R.string.preset_category_filter) +
        "、$selectedCategoryDescription" +
        if (categoriesExpanded) "、展開済み" else "、折りたたみ済み"
    val categoryFilterLabel = selectedCategory?.let { category ->
        stringResource(R.string.preset_category_selected, category)
    } ?: stringResource(R.string.preset_category_filter)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = backDescription }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                title = { Text(stringResource(R.string.preset_search_heading)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.preset_search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.semantics { contentDescription = clearDescription }) {
                            Icon(Icons.Default.Close, contentDescription = null)
                        }
                    }
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.background,
                    unfocusedContainerColor = MaterialTheme.colorScheme.background,
                    disabledContainerColor = MaterialTheme.colorScheme.background,
                    errorContainerColor = MaterialTheme.colorScheme.background,
                ),
                modifier = Modifier.fillMaxWidth().testTag("preset_search_field").semantics {
                    this[UiDesignSemantics.ContainerColorRole] = "background"
                },
            )
            FilterChip(
                selected = categoriesExpanded,
                onClick = { categoriesExpanded = !categoriesExpanded },
                label = { Text(categoryFilterLabel) },
                modifier = Modifier.testTag("preset_category_toggle").semantics {
                    contentDescription = categoryFilterDescription
                },
            )
            if (categoriesExpanded) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag("preset_category_filter"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text(stringResource(R.string.preset_all_categories)) },
                        modifier = Modifier.testTag("preset_category_all"),
                    )
                    categories.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category) },
                            modifier = Modifier.testTag("preset_category_$category"),
                        )
                    }
                }
            }
            if (!presetsLoaded) {
                LoadingState(message = stringResource(R.string.preset_loading), tag = "preset_loading")
            } else if (presets.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.preset_empty_unregistered), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("preset_empty_unregistered"))
                    Text(stringResource(R.string.preset_search_prompt))
                }
            } else if (filtered.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.preset_empty), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("preset_empty"))
                    Text(stringResource(R.string.empty_filter_hint))
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f).testTag("preset_results"),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    items(filtered, key = { "${it.service_id}:${it.plan_id}" }) { preset ->
                        PresetRow(preset = preset, onClick = {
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
    }

    pendingPreset?.let { preset ->
        val monthly = preset.monthly_price
        val annual = preset.annual_price
        var selectedCycle by remember(preset.service_id, preset.plan_id) { mutableStateOf<BillingCycle?>(null) }
        AlertDialog(
            onDismissRequest = { pendingPreset = null },
            title = { Text(stringResource(R.string.preset_choose_cycle)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(preset.service_name + if (preset.plan_name.isEmpty()) "" else "（${preset.plan_name}）", maxLines = 2)
                    monthly?.let { value ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { selectedCycle = BillingCycle.MONTHLY }.testTag("preset_choose_monthly")) {
                            RadioButton(selected = selectedCycle == BillingCycle.MONTHLY, onClick = { selectedCycle = BillingCycle.MONTHLY })
                            Text(stringResource(R.string.preset_choose_monthly, formatPresetAmount(value), preset.currency))
                        }
                    }
                    annual?.let { value ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { selectedCycle = BillingCycle.ANNUAL }.testTag("preset_choose_annual")) {
                            RadioButton(selected = selectedCycle == BillingCycle.ANNUAL, onClick = { selectedCycle = BillingCycle.ANNUAL })
                            Text(stringResource(R.string.preset_choose_annual, formatPresetAmount(value), preset.currency))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedCycle?.let { cycle ->
                            pendingPreset = null
                            onSelect(presetSelection(preset, cycle))
                        }
                    },
                    enabled = selectedCycle != null,
                    modifier = Modifier.testTag("preset_choose_confirm"),
                ) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingPreset = null }, modifier = Modifier.testTag("preset_choose_cancel")) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun PresetRow(preset: PresetEntity, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("preset_card_${preset.service_id}_${preset.plan_id}").padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(preset.service_name, style = MaterialTheme.typography.titleMedium)
        if (preset.plan_name.isNotEmpty()) Text(stringResource(R.string.preset_plan, preset.plan_name), style = MaterialTheme.typography.bodyMedium)
        Text(preset.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            preset.monthly_price?.let { Text(stringResource(R.string.preset_monthly_price, formatPresetAmount(it), preset.currency), style = MaterialTheme.typography.bodySmall) }
            preset.annual_price?.let { Text(stringResource(R.string.preset_annual_price, formatPresetAmount(it), preset.currency), style = MaterialTheme.typography.bodySmall) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
