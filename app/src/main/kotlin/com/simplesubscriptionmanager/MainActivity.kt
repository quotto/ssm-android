@file:Suppress("ktlint:standard:function-naming")

package com.simplesubscriptionmanager

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.simplesubscriptionmanager.data.AppDatabase
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetRepository
import com.simplesubscriptionmanager.data.SharingRepository
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.SummaryCategoryChartItem
import com.simplesubscriptionmanager.domain.SummaryChartItem
import com.simplesubscriptionmanager.domain.annualAmountYenExact
import com.simplesubscriptionmanager.domain.categoryListBackgroundColor
import com.simplesubscriptionmanager.domain.chartItems
import com.simplesubscriptionmanager.domain.monthlyAmountYenExact
import com.simplesubscriptionmanager.network.FirebaseAnonymousAuthProvider
import com.simplesubscriptionmanager.network.PresetApiClient
import com.simplesubscriptionmanager.network.SharingApiClient
import com.simplesubscriptionmanager.network.SharingCrudApiClient
import com.simplesubscriptionmanager.network.SharingInvitationApiClient
import com.simplesubscriptionmanager.network.SharingInviteLink
import com.simplesubscriptionmanager.network.SharingLifecycleApiClient
import com.simplesubscriptionmanager.network.SharingUploadClient
import com.simplesubscriptionmanager.service.PresetSynchronizer
import com.simplesubscriptionmanager.service.SharingCoordinator
import com.simplesubscriptionmanager.service.SharingCrudCoordinator
import com.simplesubscriptionmanager.service.SharingJoinCoordinator
import com.simplesubscriptionmanager.service.SharingLifecycleCoordinator
import com.simplesubscriptionmanager.service.SharingStartCoordinator
import com.simplesubscriptionmanager.ui.MainViewModel
import com.simplesubscriptionmanager.ui.availablePresetCycles
import com.simplesubscriptionmanager.ui.categoryContentColor
import com.simplesubscriptionmanager.ui.composePresetServiceName
import com.simplesubscriptionmanager.ui.filterPresets
import com.simplesubscriptionmanager.ui.filterSubscriptions
import com.simplesubscriptionmanager.ui.parseCategoryColor
import com.simplesubscriptionmanager.ui.presetPrice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale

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
        val sharingRepository = SharingRepository(database)
        val sharingApi = SharingApiClient(tokenProvider = FirebaseAnonymousAuthProvider())
        val invitationApi = SharingInvitationApiClient(sharingApi)
        val synchronizer =
            PresetSynchronizer(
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
            sharingCoordinator =
                SharingCoordinator(
                    api = sharingApi,
                    store = sharingRepository,
                    networkAvailable = { isNetworkAvailable(applicationContext) },
                ),
            sharingStartCoordinator =
                SharingStartCoordinator(
                    api = SharingUploadClient(sharingApi),
                    store = sharingRepository,
                    consentWriter = { consent -> preferences.recordSharingConsent(consent.version, consent.atEpochMillis) },
                    snapshotApi = sharingApi,
                ),
            sharingRepository = sharingRepository,
            sharingJoinCoordinator = SharingJoinCoordinator(invitationApi, sharingApi, sharingRepository),
            sharingCrudCoordinator = SharingCrudCoordinator(SharingCrudApiClient(sharingApi), sharingRepository),
            sharingLifecycleCoordinator = SharingLifecycleCoordinator(SharingLifecycleApiClient(sharingApi), sharingRepository),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SubscriptionManagerTheme { SubscriptionManagerApp(viewModel) } }
        receiveInviteIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveInviteIntent(intent)
        setIntent(intent)
    }

    private fun receiveInviteIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val rawUrl = intent.dataString
        intent.data = null
        val verification =
            runCatching {
                getSystemService(DomainVerificationManager::class.java)
                    ?.getDomainVerificationUserState(packageName)
            }.getOrNull() ?: return
        if (!verification.isLinkHandlingAllowed ||
            verification.hostToStateMap[BuildConfig.SHARING_LINK_HOST] != DomainVerificationUserState.DOMAIN_STATE_VERIFIED
        ) {
            return
        }
        SharingInviteLink.tokenFrom(rawUrl, BuildConfig.SHARING_LINK_HOST)?.let(viewModel::receiveInviteToken)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
    }

    override fun onStop() {
        viewModel.onAppBackground()
        super.onStop()
    }
}

private fun isNetworkAvailable(context: Context): Boolean {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val network = connectivity.activeNetwork ?: return false
    val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

private object Destinations {
    const val SUMMARY = "summary"
    const val LIST = "list"
    const val EDIT = "edit"
    const val EDIT_WITH_ID = "edit/{id}"
    const val PRESET_SEARCH = "preset_search"
    const val SETTINGS = "settings"
    const val OPEN_SOURCE_LICENSES = "open_source_licenses"
    const val SHARING = "sharing"
    const val CATEGORY = "category"
    const val CATEGORY_NEW = "category/new"
    const val CATEGORY_NEW_FROM_EDIT = "category/new/from-edit"
    const val CATEGORY_EDIT = "category/edit/{id}"
    const val CREATED_CATEGORY_ID = "createdCategoryId"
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
    saveCategory: suspend (Category) -> Result<Category> = viewModel::saveCategory,
    deleteCategory: suspend (Category) -> Result<Unit> = viewModel::deleteCategory,
) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sharingState by viewModel.sharingUiState.collectAsStateWithLifecycle()
    val inviteToken by viewModel.inviteToken.collectAsStateWithLifecycle()
    val inviteState by viewModel.inviteUiState.collectAsStateWithLifecycle()
    var presetSelection by remember { mutableStateOf<PresetSelection?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val syncErrorMessage = stringResource(R.string.preset_sync_error)
    val savedMessage = stringResource(R.string.saved)
    val deletedMessage = stringResource(R.string.deleted)
    val sharingItemDeletedMessage = stringResource(R.string.sharing_item_deleted)
    val sharingConflictMessage = stringResource(R.string.sharing_item_conflict)
    val sharingRevokedMessage = stringResource(R.string.sharing_revoked_notice)
    val sharingRefreshErrorMessage = stringResource(R.string.sharing_refresh_failed)
    LaunchedEffect(state.presetSyncError) {
        if (state.presetSyncError) {
            snackbarHostState.showSnackbar(syncErrorMessage)
            viewModel.consumePresetSyncError()
        }
    }
    LaunchedEffect(sharingState.refreshErrorGeneration) {
        if (sharingState.refreshErrorGeneration > 0) {
            snackbarHostState.showSnackbar(sharingRefreshErrorMessage)
            viewModel.consumeSharingRefreshError()
        }
    }

    fun navigateToList() {
        presetSelection = null
        navController.navigate(Destinations.LIST) {
            popUpTo(Destinations.LIST) { inclusive = false }
            launchSingleTop = true
        }
    }

    fun showSavedMessage() {
        coroutineScope.launch { snackbarHostState.showSnackbar(savedMessage) }
    }

    fun navigateToCategory() {
        navController.navigate(Destinations.CATEGORY) {
            popUpTo(Destinations.CATEGORY) { inclusive = false }
            launchSingleTop = true
        }
    }
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val current = currentBackStackEntry?.destination?.route
    LaunchedEffect(current) {
        if (current == Destinations.LIST || current == Destinations.CATEGORY) {
            viewModel.onListReloaded()
        }
    }
    LaunchedEffect(inviteToken) {
        if (inviteToken != null && current != Destinations.SHARING) {
            navController.navigate(Destinations.SHARING) { launchSingleTop = true }
        }
    }
    LaunchedEffect(sharingState.revocationGeneration) {
        if (sharingState.revocationGeneration > 0) {
            presetSelection = null
            navController.navigate(Destinations.SHARING) {
                popUpTo(Destinations.LIST)
                launchSingleTop = true
            }
            snackbarHostState.showSnackbar(sharingRevokedMessage)
        }
    }
    val showBottomBar =
        current == Destinations.SUMMARY || current == Destinations.LIST ||
            current == Destinations.SETTINGS || current == Destinations.CATEGORY || current == Destinations.SHARING
    val tabs =
        listOf(
            Destinations.LIST to R.string.tab_list,
            Destinations.SUMMARY to R.string.tab_summary,
            Destinations.CATEGORY to R.string.tab_category,
            Destinations.SHARING to R.string.sharing,
            Destinations.SETTINGS to R.string.settings,
        )

    Scaffold(
        modifier =
            Modifier.testTag("app_scaffold").semantics {
                this[UiDesignSemantics.ContainerColorRole] = "background"
            },
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { snackbarData ->
                val warning = snackbarData.visuals.message == sharingConflictMessage
                Snackbar(
                    snackbarData = snackbarData,
                    containerColor =
                        if (warning) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.inverseSurface,
                    contentColor =
                        if (warning) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    modifier = Modifier.imePadding().testTag("bottom_navigation"),
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    tabs.forEach { (route, labelRes) ->
                        val iconContentDescription =
                            if (route == Destinations.SETTINGS) {
                                stringResource(R.string.settings)
                            } else {
                                null
                            }
                        NavigationBarItem(
                            selected = current == route,
                            modifier =
                                Modifier.testTag("tab_$route").semantics {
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
                                when (route) {
                                    Destinations.SUMMARY -> {
                                        Icon(painterResource(R.drawable.ic_tab_summary), contentDescription = null)
                                    }

                                    Destinations.CATEGORY -> {
                                        Icon(painterResource(R.drawable.ic_tab_category), contentDescription = null)
                                    }

                                    else -> {
                                        Icon(
                                            imageVector =
                                                when (route) {
                                                    Destinations.LIST -> Icons.AutoMirrored.Filled.List
                                                    Destinations.SHARING -> Icons.Default.Share
                                                    else -> Icons.Default.Settings
                                                },
                                            contentDescription = null,
                                        )
                                    }
                                }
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
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = {
                if (targetState.destination.route == Destinations.EDIT ||
                    targetState.destination.route == Destinations.EDIT_WITH_ID
                ) {
                    EnterTransition.None
                } else {
                    fadeIn()
                }
            },
            exitTransition = {
                if (targetState.destination.route == Destinations.EDIT ||
                    targetState.destination.route == Destinations.EDIT_WITH_ID
                ) {
                    ExitTransition.None
                } else {
                    fadeOut()
                }
            },
            popEnterTransition = {
                if (initialState.destination.route == Destinations.EDIT ||
                    initialState.destination.route == Destinations.EDIT_WITH_ID
                ) {
                    EnterTransition.None
                } else {
                    fadeIn()
                }
            },
            popExitTransition = {
                if (initialState.destination.route == Destinations.EDIT ||
                    initialState.destination.route == Destinations.EDIT_WITH_ID
                ) {
                    ExitTransition.None
                } else {
                    fadeOut()
                }
            },
        ) {
            composable(Destinations.SUMMARY) {
                SummaryScreen(
                    state = state,
                    onAdd = { navController.navigate(Destinations.EDIT) },
                    shared = sharingState.role != null,
                    refreshing = sharingState.refreshing,
                    onRefresh = viewModel::refreshSharing,
                )
            }
            composable(Destinations.LIST) {
                ListScreen(
                    state = state,
                    shared = sharingState.role != null,
                    refreshing = sharingState.refreshing,
                    onRefresh = viewModel::refreshSharing,
                    onEdit = { id -> navController.navigate("${Destinations.EDIT}/$id") },
                    onAdd = { navController.navigate(Destinations.EDIT) },
                    onDelete = deleteSubscription,
                    onDeleteSuccess = { coroutineScope.launch { snackbarHostState.showSnackbar(deletedMessage) } },
                    onDeletedConflict = { coroutineScope.launch { snackbarHostState.showSnackbar(sharingConflictMessage) } },
                    onRetryCategories = viewModel::retryCategories,
                )
            }
            composable(Destinations.EDIT) { entry ->
                val createdCategoryId by entry.savedStateHandle
                    .getStateFlow<String?>(Destinations.CREATED_CATEGORY_ID, null)
                    .collectAsStateWithLifecycle()
                EditScreen(
                    existing = null,
                    categories = state.categories,
                    categoriesLoaded = state.categoriesLoaded,
                    categoryLoadError = state.categoryLoadError,
                    onSave = { subscription, category ->
                        if (category == null) {
                            saveSubscription(subscription)
                        } else {
                            saveSubscriptionWithCategory(subscription, category)
                        }
                    },
                    onSaveSuccess = ::navigateToList,
                    presetSelection = presetSelection,
                    onPreset = { navController.navigate(Destinations.PRESET_SEARCH) },
                    onBack = {
                        presetSelection = null
                        navController.popBackStack()
                    },
                    onRetryCategories = viewModel::retryCategories,
                    onCreateCategory = { navController.navigate(Destinations.CATEGORY_NEW_FROM_EDIT) },
                    createdCategoryId = createdCategoryId,
                    onCreatedCategoryConsumed = { entry.savedStateHandle.remove<String>(Destinations.CREATED_CATEGORY_ID) },
                    onDeletedConflict = {
                        navigateToList()
                        coroutineScope.launch { snackbarHostState.showSnackbar(sharingConflictMessage) }
                    },
                )
            }
            composable(
                Destinations.EDIT_WITH_ID,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val existing = state.subscriptions.firstOrNull { it.id == entry.arguments?.getString("id") }
                val createdCategoryId by entry.savedStateHandle
                    .getStateFlow<String?>(Destinations.CREATED_CATEGORY_ID, null)
                    .collectAsStateWithLifecycle()
                when {
                    !state.subscriptionsLoaded -> {
                        LoadingEditScreen(onBack = { navController.popBackStack() })
                    }

                    existing == null -> {
                        EditNotFoundScreen(onBack = { navController.popBackStack() })
                    }

                    else -> {
                        EditScreen(
                            existing = existing,
                            categories = state.categories,
                            categoriesLoaded = state.categoriesLoaded,
                            categoryLoadError = state.categoryLoadError,
                            onSave = { subscription, category ->
                                if (category == null) {
                                    saveSubscription(subscription)
                                } else {
                                    saveSubscriptionWithCategory(subscription, category)
                                }
                            },
                            onSaveSuccess = ::navigateToList,
                            presetSelection = presetSelection,
                            onPreset = { navController.navigate(Destinations.PRESET_SEARCH) },
                            onBack = {
                                presetSelection = null
                                navController.popBackStack()
                            },
                            onRetryCategories = viewModel::retryCategories,
                            onCreateCategory = { navController.navigate(Destinations.CATEGORY_NEW_FROM_EDIT) },
                            createdCategoryId = createdCategoryId,
                            onCreatedCategoryConsumed = { entry.savedStateHandle.remove<String>(Destinations.CREATED_CATEGORY_ID) },
                            onDeletedConflict = {
                                navigateToList()
                                coroutineScope.launch { snackbarHostState.showSnackbar(sharingConflictMessage) }
                            },
                        )
                    }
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
                        onSaveSuccess = {
                            navigateToList()
                            showSavedMessage()
                        },
                        onOpenLicenses = { navController.navigate(Destinations.OPEN_SOURCE_LICENSES) },
                    )
                } else {
                    SettingsLoadingScreen(onOpenLicenses = { navController.navigate(Destinations.OPEN_SOURCE_LICENSES) })
                }
            }
            composable(Destinations.OPEN_SOURCE_LICENSES) {
                OpenSourceLicensesScreen(onBack = { navController.popBackStack() })
            }
            composable(Destinations.SHARING) {
                SharingScreen(
                    state = sharingState,
                    onRefresh = viewModel::refreshSharing,
                    inviteToken = inviteToken,
                    invite = inviteState,
                    onStart = viewModel::startSharing,
                    onAcceptInvite = viewModel::acceptInvitation,
                    onDismissInvite = viewModel::clearInviteToken,
                    onCreateInvitation = viewModel::createSharingInvitation,
                    onClearInvitation = viewModel::clearSharingInvitation,
                    onUpdateMemberLabel = viewModel::updateSharingMemberLabel,
                    onRemoveMember = viewModel::removeSharingMember,
                    onLeave = viewModel::leaveSharing,
                    onPrepareCloudDelete = viewModel::prepareSharingCloudDelete,
                    onDeleteCloudData = viewModel::deleteSharingCloudData,
                )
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
                    onDeletedConflict = { coroutineScope.launch { snackbarHostState.showSnackbar(sharingItemDeletedMessage) } },
                    onRetry = viewModel::retryCategories,
                    shared = sharingState.role != null,
                    onRefresh = viewModel::refreshSharing,
                )
            }
            composable(Destinations.CATEGORY_NEW) {
                when {
                    !state.categoriesLoaded -> {
                        CategoryEditorLoadingScreen(onBack = { navController.popBackStack() })
                    }

                    state.categoryLoadError -> {
                        CategoryEditorLoadErrorScreen(
                            onRetry = viewModel::retryCategories,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    else -> {
                        CategoryEditorScreen(
                            existing = null,
                            categories = state.categories,
                            onSave = saveCategory,
                            onSaved = ::navigateToCategory,
                            onBack = { navController.popBackStack() },
                            onDeletedConflict = {
                                navigateToCategory()
                                coroutineScope.launch { snackbarHostState.showSnackbar(sharingItemDeletedMessage) }
                            },
                        )
                    }
                }
            }
            composable(Destinations.CATEGORY_NEW_FROM_EDIT) {
                when {
                    !state.categoriesLoaded -> {
                        CategoryEditorLoadingScreen(onBack = { navController.popBackStack() })
                    }

                    state.categoryLoadError -> {
                        CategoryEditorLoadErrorScreen(
                            onRetry = viewModel::retryCategories,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    else -> {
                        CategoryEditorScreen(
                            existing = null,
                            categories = state.categories,
                            onSave = saveCategory,
                            onSaved = {},
                            onBack = { navController.popBackStack() },
                            onSavedCategory = { category ->
                                navController.previousBackStackEntry?.savedStateHandle?.set(
                                    Destinations.CREATED_CATEGORY_ID,
                                    category.id,
                                )
                                navController.popBackStack()
                            },
                        )
                    }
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
                        onSaved = ::navigateToCategory,
                        onBack = { navController.popBackStack() },
                        onDeletedConflict = {
                            navigateToCategory()
                            coroutineScope.launch { snackbarHostState.showSnackbar(sharingItemDeletedMessage) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SummaryScreen(
    state: com.simplesubscriptionmanager.ui.MainUiState,
    onAdd: () -> Unit,
    shared: Boolean = false,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    var annual by rememberSaveable { mutableStateOf(false) }
    var selectedCategoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedItemKey by rememberSaveable { mutableStateOf<String?>(null) }
    var rootOtherSelected by rememberSaveable { mutableStateOf(false) }
    val addDescription = stringResource(R.string.add_subscription)
    val summaryResult = if (annual) state.annualSummary else state.monthlySummary
    val summary = summaryResult.getOrNull()
    val uncategorizedKey = "__uncategorized__"
    val otherKey = "__other__"
    val selectedCategory =
        summary?.categories?.firstOrNull {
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
        val selectedMovedToOther =
            detailChartItems
                .filterIsInstance<SummaryChartItem.Other>()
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

            rootOtherSelected -> {
                rootOtherSelected = false
            }
        }
    }
    BackHandler(selectedCategoryKey != null || rootOtherSelected) { leaveSummaryContext() }

    val selectedDetailItem = selectedCategory?.subscriptions?.firstOrNull { it.subscription.id == selectedItemKey }
    val selectedOther = detailChartItems.filterIsInstance<SummaryChartItem.Other>().firstOrNull()
    val centerAmount =
        when {
            selectedItemKey == otherKey -> selectedOther?.amount
            selectedDetailItem != null -> selectedDetailItem.amount
            selectedCategory != null -> selectedCategory.amount
            rootOtherSelected -> rootChartItems.filterIsInstance<SummaryCategoryChartItem.Other>().firstOrNull()?.amount
            else -> summary?.total
        }
    val centerTitle =
        when {
            selectedItemKey == otherKey || rootOtherSelected -> otherLabel
            selectedDetailItem != null -> selectedDetailItem.subscription.serviceName
            else -> totalLabel
        }
    val totalText =
        centerAmount
            ?.display
            ?.let { total ->
                if (total.isCapped) {
                    stringResource(R.string.capped_amount, total.amount.toString())
                } else {
                    stringResource(R.string.yen_amount, formatYen(total.amount))
                }
            }.orEmpty()
    val centerAmountText = summaryCenterAmountText(totalText, annual)
    val totalAccessibility = stringResource(R.string.summary_total_accessibility, centerTitle, totalText)
    Scaffold(
        floatingActionButton = {
            if (state.subscriptionsLoaded) {
                FloatingActionButton(
                    onClick = onAdd,
                    shape = CircleShape,
                    modifier =
                        Modifier.offset(y = 8.dp).testTag("summary_fab").semantics {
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
        SharedRefreshContainer(
            shared = shared,
            refreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("summary_pull_refresh"),
        ) {
            if (!state.subscriptionsLoaded) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    SummaryRefreshHeader(stringResource(R.string.summary_heading), shared, refreshing, onRefresh)
                    CircularProgressIndicator(modifier = Modifier.testTag("summary_loading"))
                    Text(stringResource(R.string.summary_loading))
                }
            } else if (summaryResult.isFailure) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    SummaryRefreshHeader(stringResource(R.string.summary_heading), shared, refreshing, onRefresh)
                    Text(stringResource(R.string.summary_error), modifier = Modifier.testTag("summary_error"))
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    SummaryRefreshHeader(
                        title =
                            selectedCategory?.categoryName
                                ?: if (selectedCategory != null) categoryNoneLabel else stringResource(R.string.summary_heading),
                        shared = shared,
                        refreshing = refreshing,
                        onRefresh = onRefresh,
                        onBack = if (selectedCategoryKey != null) ::leaveSummaryContext else null,
                    )
                    val chartSlices =
                        if (selectedCategory != null) {
                            detailChartItems.map { item ->
                                when (item) {
                                    is SummaryChartItem.SubscriptionItem -> {
                                        DonutSlice(
                                            item.item.subscription.id,
                                            item.item.subscription.serviceName,
                                            item.amount.exactYen.toDouble(),
                                            selectedCategory.categoryColor?.let(::parseCategoryColor) ?: neutralColor,
                                            "${item.item.subscription.serviceName}、${summaryPeriodAmount(
                                                item.amount.display,
                                                annual,
                                            )}、${if (item.item.subscription.billingCycle == BillingCycle.MONTHLY) {
                                                stringResource(
                                                    R.string.monthly,
                                                )
                                            } else {
                                                stringResource(
                                                    R.string.annual,
                                                )
                                            }}。${if (selectedItemKey == item.item.subscription.id) {
                                                stringResource(
                                                    R.string.summary_deselect_item,
                                                    item.item.subscription.serviceName,
                                                )
                                            } else {
                                                stringResource(R.string.summary_select_item, item.item.subscription.serviceName)
                                            }}",
                                        )
                                    }

                                    is SummaryChartItem.Other -> {
                                        DonutSlice(
                                            otherKey,
                                            otherLabel,
                                            item.amount.exactYen.toDouble(),
                                            neutralColor,
                                            "$otherLabel、${summaryPeriodAmount(
                                                item.amount.display,
                                                annual,
                                            )}。${if (selectedItemKey == otherKey) {
                                                stringResource(
                                                    R.string.summary_deselect_item,
                                                    otherLabel,
                                                )
                                            } else {
                                                stringResource(R.string.summary_select_item, otherLabel)
                                            }}",
                                        )
                                    }
                                }
                            }
                        } else {
                            rootChartItems.map { item ->
                                when (item) {
                                    is SummaryCategoryChartItem.CategoryItem -> {
                                        DonutSlice(
                                            item.item.categoryId ?: uncategorizedKey,
                                            item.item.categoryName ?: categoryNoneLabel,
                                            item.amount.exactYen.toDouble(),
                                            item.item.categoryColor?.let(::parseCategoryColor) ?: neutralColor,
                                            "${item.item.categoryName ?: categoryNoneLabel}、${summaryPeriodAmount(
                                                item.amount.display,
                                                annual,
                                            )}。${stringResource(
                                                R.string.summary_open_category,
                                                item.item.categoryName ?: categoryNoneLabel,
                                            )}",
                                        )
                                    }

                                    is SummaryCategoryChartItem.Other -> {
                                        DonutSlice(
                                            otherKey,
                                            otherLabel,
                                            item.amount.exactYen.toDouble(),
                                            neutralColor,
                                            "$otherLabel、${summaryPeriodAmount(
                                                item.amount.display,
                                                annual,
                                            )}。${if (rootOtherSelected) {
                                                stringResource(
                                                    R.string.summary_deselect_item,
                                                    otherLabel,
                                                )
                                            } else {
                                                stringResource(R.string.summary_select_item, otherLabel)
                                            }}",
                                        )
                                    }
                                }
                            }
                        }
                    val chartSelectedKey =
                        when {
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
                            if (centerTitle !=
                                totalLabel
                            ) {
                                Text(
                                    centerTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                            val otherCategoryIds =
                                rootChartItems
                                    .filterIsInstance<SummaryCategoryChartItem.Other>()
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
                            val otherSubscriptionIds =
                                detailChartItems
                                    .filterIsInstance<SummaryChartItem.Other>()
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
}

@Composable
private fun SummaryRefreshHeader(
    title: String,
    shared: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("summary_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f).testTag("summary_heading"),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (shared) {
            IconButton(onClick = onRefresh, enabled = !refreshing, modifier = Modifier.testTag("summary_refresh")) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh_shared_data))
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
        modifier =
            Modifier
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
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(periodAmount, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun summaryPeriodAmount(
    amount: com.simplesubscriptionmanager.domain.TotalYen,
    annual: Boolean,
): String {
    val amountText = if (amount.isCapped) stringResource(R.string.capped_amount, amount.amount.toString()) else formatYen(amount.amount)
    return stringResource(if (annual) R.string.annual_yen_amount else R.string.monthly_yen_amount, amountText)
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ListScreen(
    state: com.simplesubscriptionmanager.ui.MainUiState,
    shared: Boolean = false,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onEdit: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: suspend (Subscription) -> Result<Unit>,
    onDeleteSuccess: () -> Unit,
    onRetryCategories: () -> Unit,
    onDeletedConflict: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showInactive by rememberSaveable { mutableStateOf(false) }
    var selectedCategoryIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var includeUncategorized by rememberSaveable { mutableStateOf(false) }
    var categoryFilterExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by rememberSaveable { mutableStateOf(false) }
    var deleteConflict by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val addDescription = stringResource(R.string.add_subscription)
    val inactiveDescription = stringResource(R.string.show_inactive)
    val clearDescription = stringResource(R.string.clear_search)
    val selectedCategoryIdSet = selectedCategoryIds.toSet()
    LaunchedEffect(state.categoriesLoaded, state.categories) {
        if (state.categoriesLoaded && !state.categoryLoadError) {
            val availableIds = state.categories.map { it.id }.toSet()
            val validSelection = selectedCategoryIds.filter { it in availableIds }
            if (validSelection != selectedCategoryIds) selectedCategoryIds = validSelection
        }
    }
    val selectedCategories = state.categories.filter { it.id in selectedCategoryIdSet }
    val selectedCategoryCount = selectedCategoryIds.size + if (includeUncategorized) 1 else 0
    val subscriptions =
        filterSubscriptions(
            state.subscriptions,
            query,
            showInactive,
            selectedCategoryIds = selectedCategoryIdSet,
            includeUncategorized = includeUncategorized,
        )
    val pendingDelete = pendingDeleteId?.let { id -> state.subscriptions.firstOrNull { it.id == id } }
    Scaffold(
        topBar = {
            TopAppBar(
                modifier =
                    Modifier.testTag("list_top_bar").semantics {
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
                expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 112.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    if (shared) {
                        IconButton(onClick = onRefresh, enabled = !refreshing, modifier = Modifier.testTag("subscription_refresh")) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh_shared_data))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier =
                    Modifier.offset(y = 8.dp).testTag("list_fab").semantics {
                        contentDescription = addDescription
                        this[UiDesignSemantics.Shape] = "circle"
                        this[UiDesignSemantics.VerticalOffsetDp] = 8
                    },
            ) { Icon(Icons.Default.Add, contentDescription = null) }
        },
    ) { innerPadding ->
        SharedRefreshContainer(
            shared,
            refreshing,
            onRefresh,
            modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("subscription_pull_refresh"),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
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
                                IconButton(
                                    onClick = { query = "" },
                                    modifier = Modifier.semantics { contentDescription = clearDescription },
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null)
                                }
                            }
                        },
                        singleLine = true,
                        colors = appOutlinedFieldColors(),
                        modifier =
                            Modifier.fillMaxWidth().testTag("search_service").semantics {
                                this[UiDesignSemantics.ContainerColorRole] = "surface"
                                this[UiDesignSemantics.Shape] = "rounded"
                            },
                        shape = MaterialTheme.shapes.medium,
                    )
                }
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val expansionDescription =
                            if (categoryFilterExpanded) {
                                stringResource(R.string.category_filter_expanded)
                            } else {
                                stringResource(R.string.category_filter_collapsed)
                            }
                        FilterChip(
                            selected = showInactive,
                            onClick = { showInactive = !showInactive },
                            label = { Text(stringResource(R.string.show_inactive)) },
                            modifier = Modifier.semantics { contentDescription = inactiveDescription },
                        )
                        val selectedCategoryNames =
                            buildList {
                                addAll(selectedCategories.map { it.name })
                                val unresolvedCategoryName =
                                    when {
                                        !state.categoriesLoaded -> stringResource(R.string.category_filter_name_loading)
                                        state.categoryLoadError -> stringResource(R.string.category_filter_name_unavailable)
                                        else -> stringResource(R.string.category_filter_name_unresolved)
                                    }
                                repeat((selectedCategoryIds.size - selectedCategories.size).coerceAtLeast(0)) {
                                    add(unresolvedCategoryName)
                                }
                                if (includeUncategorized) add(stringResource(R.string.category_none))
                                if (isEmpty()) add(stringResource(R.string.category_all))
                            }.joinToString("、")
                        val categoryDescription =
                            stringResource(
                                R.string.category_filter_selected,
                                selectedCategoryCount,
                                selectedCategoryNames,
                            )
                        val categoryErrorDescription =
                            if (state.categoryLoadError) {
                                "、${stringResource(R.string.category_filter_load_failed)}"
                            } else {
                                ""
                            }
                        FilterChip(
                            selected = selectedCategoryCount > 0,
                            enabled = state.categoriesLoaded,
                            onClick = { categoryFilterExpanded = !categoryFilterExpanded },
                            label = {
                                Text(
                                    if (selectedCategoryCount > 0) {
                                        stringResource(R.string.category_filter_count, selectedCategoryCount)
                                    } else {
                                        stringResource(R.string.category_filter)
                                    },
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector =
                                        if (categoryFilterExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                )
                            },
                            modifier =
                                Modifier
                                    .semantics {
                                        contentDescription = "$categoryDescription、$expansionDescription$categoryErrorDescription"
                                    }.testTag("category_filter_toggle"),
                        )
                    }
                }
                if (!state.categoriesLoaded) {
                    item {
                        LoadingState(message = stringResource(R.string.category_loading), tag = "category_filter_loading")
                    }
                } else if (state.categoryLoadError) {
                    item {
                        CategoryFilterLoadError(onRetry = onRetryCategories)
                    }
                } else if (categoryFilterExpanded) {
                    item {
                        CategoryFilterOptions(
                            categories = state.categories,
                            selectedCategoryIds = selectedCategoryIdSet,
                            includeUncategorized = includeUncategorized,
                            onAllClick = {
                                selectedCategoryIds = emptyList()
                                includeUncategorized = false
                            },
                            onCategoryClick = { categoryId ->
                                selectedCategoryIds =
                                    if (categoryId in selectedCategoryIdSet) {
                                        selectedCategoryIds.filterNot { it == categoryId }
                                    } else {
                                        selectedCategoryIds + categoryId
                                    }
                            },
                            onUncategorizedClick = { includeUncategorized = !includeUncategorized },
                        )
                    }
                }
                if (!state.subscriptionsLoaded) {
                    item {
                        LoadingState(message = stringResource(R.string.list_loading), tag = "list_loading")
                    }
                } else if (state.subscriptions.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.empty_subscriptions),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                } else if (subscriptions.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.list_empty_filter),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.testTag("list_empty_filter"),
                            )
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
                                deleteConflict = false
                            },
                        )
                    }
                }
            }
        }
    }
    pendingDelete?.let { subscription ->
        DeleteConfirmationDialog(
            serviceName = subscription.serviceName,
            isDeleting = deleting,
            showError = deleteError,
            conflict = deleteConflict,
            onReviewLatest = {
                pendingDeleteId = null
                deleteConflict = false
            },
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
                        val result =
                            try {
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
                            deleteConflict = false
                            onDeleteSuccess()
                        } else {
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
        )
    }
}

@Composable
private fun CategoryFilterLoadError(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.category_load_error),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("category_filter_error"),
        )
        TextButton(onClick = onRetry, modifier = Modifier.testTag("category_filter_retry")) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun CategoryFilterOptions(
    categories: List<Category>,
    selectedCategoryIds: Set<String>,
    includeUncategorized: Boolean,
    onAllClick: () -> Unit,
    onCategoryClick: (String) -> Unit,
    onUncategorizedClick: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().testTag("category_filter_options"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedCategoryIds.isEmpty() && !includeUncategorized,
            onClick = onAllClick,
            label = { Text(stringResource(R.string.category_all)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("category_filter_all"),
        )
        categories.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }).forEach { category ->
            FilterChip(
                selected = category.id in selectedCategoryIds,
                onClick = { onCategoryClick(category.id) },
                label = { Text(category.name) },
                leadingIcon = {
                    Box(
                        modifier =
                            Modifier
                                .size(12.dp)
                                .background(parseCategoryColor(category.color) ?: MaterialTheme.colorScheme.primary, CircleShape),
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("category_filter_option_${category.id}"),
            )
        }
        FilterChip(
            selected = includeUncategorized,
            onClick = onUncategorizedClick,
            label = { Text(stringResource(R.string.category_none)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("category_filter_uncategorized"),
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
    val dismissState =
        rememberSwipeToDismissBoxState(confirmValueChange = { value ->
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
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                            .testTag("subscription_dismiss_background_${subscription.id}"),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            stringResource(R.string.delete),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
    ) {
        val inactive = subscription.status == Status.INACTIVE
        val amount =
            if (subscription.billingCycle == BillingCycle.MONTHLY) {
                monthlyAmountYenExact(subscription, exchangeRate).getOrNull()
            } else {
                annualAmountYenExact(subscription, exchangeRate).getOrNull()
            }
        val priceText =
            if (subscription.billingCycle == BillingCycle.MONTHLY) {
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
        val cardColors =
            categoryBackground?.let {
                CardDefaults.cardColors(containerColor = it, contentColor = cardContent)
            } ?: CardDefaults.cardColors()
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            colors = cardColors,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onEdit)
                    .testTag("subscription_card_${subscription.id}")
                    .semantics {
                        this[UiDesignSemantics.CategoryColorHex] = subscription.categoryColor ?: "none"
                        this[UiDesignSemantics.Shape] = "rounded"
                        contentDescription =
                            buildString {
                                append(subscription.serviceName)
                                append("、")
                                append(priceText)
                                metaText?.let {
                                    append("、")
                                    append(it)
                                }
                                if (inactive) {
                                    append("、")
                                    append(inactiveLabel)
                                }
                                append("、編集可能")
                            }
                        customActions =
                            listOf(
                                CustomAccessibilityAction(deleteActionLabel) {
                                    onRequestDelete()
                                    true
                                },
                            )
                    }.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(48.dp)
                            .background(avatarBackground, CircleShape)
                            .testTag("subscription_avatar_${subscription.id}")
                            .semantics {
                                this[UiDesignSemantics.AvatarColorRole] =
                                    if (subscription.categoryColor == null) {
                                        "uncategorized-neutral"
                                    } else {
                                        "category"
                                    }
                            },
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    Text(
                        subscription.serviceName
                            .trim()
                            .firstOrNull()
                            ?.uppercase() ?: "?",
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
                        metaText
                            ?: if (subscription.billingCycle ==
                                BillingCycle.MONTHLY
                            ) {
                                stringResource(R.string.monthly)
                            } else {
                                stringResource(R.string.annual)
                            },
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
    conflict: Boolean = false,
    onReviewLatest: () -> Unit = onCancel,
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
                if (conflict) {
                    Text(
                        stringResource(R.string.sharing_item_conflict),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("delete_conflict"),
                    )
                    TextButton(onClick = onReviewLatest, modifier = Modifier.testTag("delete_review_latest")) {
                        Text(stringResource(R.string.sharing_review_latest))
                    }
                }
                if (isDeleting) {
                    Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.height(20.dp).fillMaxWidth(0.08f), strokeWidth = 2.dp)
                        Text(stringResource(R.string.deleting))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isDeleting && !conflict,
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
                modifier =
                    Modifier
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
                title = {
                    Text(
                        stringResource(R.string.edit_registration),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.testTag("edit_heading"),
                    )
                },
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
    val categoryFilterDescription =
        stringResource(R.string.preset_category_filter) +
            "、$selectedCategoryDescription" +
            if (categoriesExpanded) "、展開済み" else "、折りたたみ済み"
    val categoryFilterLabel =
        selectedCategory?.let { category ->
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
                title = { Text(stringResource(R.string.preset_search_heading), style = MaterialTheme.typography.headlineSmall) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding().imePadding(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Text(
                    text = stringResource(R.string.preset_information_notice),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag("preset_information_notice"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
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
                colors = appOutlinedFieldColors(),
                shape = MaterialTheme.shapes.medium,
                modifier =
                    Modifier.fillMaxWidth().testTag("preset_search_field").semantics {
                        this[UiDesignSemantics.ContainerColorRole] = "surface"
                    },
            )
            FilterChip(
                selected = categoriesExpanded,
                onClick = { categoriesExpanded = !categoriesExpanded },
                label = { Text(categoryFilterLabel) },
                modifier =
                    Modifier.testTag("preset_category_toggle").semantics {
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
                    Text(
                        stringResource(R.string.preset_empty_unregistered),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("preset_empty_unregistered"),
                    )
                    Text(stringResource(R.string.preset_search_prompt))
                }
            } else if (filtered.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.preset_empty),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("preset_empty"),
                    )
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
                        Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedCycle =
                                            BillingCycle.MONTHLY
                                    }.testTag("preset_choose_monthly"),
                        ) {
                            RadioButton(
                                selected = selectedCycle == BillingCycle.MONTHLY,
                                onClick = { selectedCycle = BillingCycle.MONTHLY },
                            )
                            Text(
                                stringResource(R.string.preset_choose_monthly, formatPresetAmount(value, preset.currency), preset.currency),
                            )
                        }
                    }
                    annual?.let { value ->
                        Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedCycle =
                                            BillingCycle.ANNUAL
                                    }.testTag("preset_choose_annual"),
                        ) {
                            RadioButton(selected = selectedCycle == BillingCycle.ANNUAL, onClick = { selectedCycle = BillingCycle.ANNUAL })
                            Text(stringResource(R.string.preset_choose_annual, formatPresetAmount(value, preset.currency), preset.currency))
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
                TextButton(onClick = {
                    pendingPreset = null
                }, modifier = Modifier.testTag("preset_choose_cancel")) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun PresetRow(
    preset: PresetEntity,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(
                onClick = onClick,
            ).testTag("preset_card_${preset.service_id}_${preset.plan_id}")
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(preset.service_name, style = MaterialTheme.typography.titleMedium)
        if (preset.plan_name.isNotEmpty()) {
            Text(
                stringResource(R.string.preset_plan, preset.plan_name),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(preset.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            preset.monthly_price?.let {
                Text(
                    stringResource(R.string.preset_monthly_price, formatPresetAmount(it, preset.currency), preset.currency),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            preset.annual_price?.let {
                Text(
                    stringResource(R.string.preset_annual_price, formatPresetAmount(it, preset.currency), preset.currency),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun presetSelection(
    preset: PresetEntity,
    cycle: BillingCycle,
): PresetSelection =
    PresetSelection(
        key = "${preset.service_id}:${preset.plan_id}:${cycle.name}",
        serviceName = composePresetServiceName(preset),
        amount = presetPrice(preset, cycle) ?: error("選択した支払周期の価格がありません"),
        billingCycle = cycle,
        currency = Currency.valueOf(preset.currency),
        categoryName = preset.category,
    )

private fun formatPresetAmount(
    amount: Long,
    currency: String,
): String =
    when (Currency.valueOf(currency)) {
        Currency.JPY -> NumberFormat.getIntegerInstance(Locale.JAPAN).format(amount)
        Currency.USD -> com.simplesubscriptionmanager.domain.formatAmountForInput(amount, Currency.USD)
    }

private fun formatYen(amount: Long): String = NumberFormat.getIntegerInstance(Locale.JAPAN).format(amount)

private fun formatYen(amount: BigInteger): String = NumberFormat.getIntegerInstance(Locale.JAPAN).format(amount)
