package com.simplesubscriptionmanager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetReader
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.totalAnnualYenDisplayResult
import com.simplesubscriptionmanager.domain.totalMonthlyYenDisplayResult
import com.simplesubscriptionmanager.domain.TotalYen
import com.simplesubscriptionmanager.domain.SummaryBreakdown
import com.simplesubscriptionmanager.domain.SummaryPeriod
import com.simplesubscriptionmanager.domain.summarizeCategories
import com.simplesubscriptionmanager.sync.PresetSyncRunner
import com.simplesubscriptionmanager.sync.SharingCoordinator
import com.simplesubscriptionmanager.sync.SharingStartCoordinator
import com.simplesubscriptionmanager.sync.SharingJoinCoordinator
import com.simplesubscriptionmanager.sync.SharingConsent
import com.simplesubscriptionmanager.data.SharingRepository
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingInvitationPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class MainUiState(
    val subscriptions: List<Subscription> = emptyList(),
    val categories: List<Category> = emptyList(),
    val categoriesLoaded: Boolean = false,
    val categoryLoadError: Boolean = false,
    val presets: List<PresetEntity> = emptyList(),
    val subscriptionsLoaded: Boolean = false,
    val presetsLoaded: Boolean = false,
    val exchangeRate: Long = PreferencesRepository.DEFAULT_EXCHANGE_RATE,
    val exchangeRateLoaded: Boolean = false,
    val presetSyncError: Boolean = false,
    val monthlyTotal: Result<TotalYen> = Result.success(TotalYen(0L)),
    val annualTotal: Result<TotalYen> = Result.success(TotalYen(0L)),
    val monthlySummary: Result<SummaryBreakdown> = summarizeCategories(emptyList(), exchangeRate, SummaryPeriod.MONTHLY),
    val annualSummary: Result<SummaryBreakdown> = summarizeCategories(emptyList(), exchangeRate, SummaryPeriod.ANNUAL),
)

class MainViewModel(
    private val subscriptionsRepository: SubscriptionRepository,
    private val preferencesRepository: PreferencesRepository,
    private val presetSynchronizer: PresetSyncRunner? = null,
    private val presetReader: PresetReader? = null,
    private val categoryRepository: CategoryRepository? = null,
    private val sharingCoordinator: SharingCoordinator? = null,
    private val sharingStartCoordinator: SharingStartCoordinator? = null,
    private val sharingRepository: SharingRepository? = null,
    private val sharingJoinCoordinator: SharingJoinCoordinator? = null,
) : ViewModel() {
    private val _inviteToken = MutableStateFlow<String?>(null)
    val inviteToken: StateFlow<String?> = _inviteToken

    enum class InviteError { UNAVAILABLE, WORKSPACE_FULL, FAILED }
    data class InviteUiState(
        val loading: Boolean = false,
        val preview: SharingInvitationPreview? = null,
        val joining: Boolean = false,
        val error: InviteError? = null,
    )
    private val _inviteUiState = MutableStateFlow(InviteUiState())
    val inviteUiState: StateFlow<InviteUiState> = _inviteUiState

    fun receiveInviteToken(token: String) {
        if (_inviteUiState.value.joining) return
        _inviteToken.value = token
        _inviteUiState.value = InviteUiState(loading = true)
        viewModelScope.launch {
            val result = sharingJoinCoordinator?.preview(token)
                ?: Result.failure(IllegalStateException("招待を確認できません"))
            if (_inviteToken.value == token) {
                _inviteUiState.value = InviteUiState(
                    preview = result.getOrNull(),
                    error = result.exceptionOrNull()?.let(::inviteError),
                )
            }
        }
    }

    fun clearInviteToken() {
        _inviteToken.value = null
        _inviteUiState.value = InviteUiState()
    }

    suspend fun acceptInvitation(): Result<Unit> {
        val token = _inviteToken.value ?: return Result.failure(IllegalStateException("招待がありません"))
        val coordinator = sharingJoinCoordinator ?: return Result.failure(IllegalStateException("招待へ参加できません"))
        _inviteUiState.value = _inviteUiState.value.copy(joining = true, error = null)
        val result = coordinator.join(token)
        refreshSharingStatus()
        if (result.isSuccess) clearInviteToken()
        else _inviteUiState.value = _inviteUiState.value.copy(
            joining = false,
            error = inviteError(requireNotNull(result.exceptionOrNull())),
        )
        return result
    }

    private fun inviteError(error: Throwable): InviteError = when {
        error is SharingApiException && error.errorCode == "WORKSPACE_FULL" -> InviteError.WORKSPACE_FULL
        error is SharingApiException && error.errorCode == "INVITATION_UNAVAILABLE" -> InviteError.UNAVAILABLE
        else -> InviteError.FAILED
    }

    enum class SharingStartError { EXPIRED, API_FAILED }
    data class SharingUiState(val role: SharingRole? = null, val pendingOperationType: SharingOperationType? = null, val busy: Boolean = false, val error: String? = null, val errorKind: SharingStartError? = null) {
        val pending: Boolean get() = pendingOperationType != null
    }
    private val _sharingUiState = MutableStateFlow(SharingUiState())
    val sharingUiState: StateFlow<SharingUiState> = _sharingUiState
    private val presetSyncError = MutableStateFlow(false)
    private val categoryReloadRequests = MutableStateFlow(0)

    private data class CategoryCollectionState(
        val categories: List<Category> = emptyList(),
        val loaded: Boolean = false,
        val error: Boolean = false,
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val categoryState = categoryReloadRequests.flatMapLatest {
        categoryRepository?.categories
            ?.map { CategoryCollectionState(categories = it, loaded = true) }
            ?.onStart { emit(CategoryCollectionState()) }
            ?.catch { emit(CategoryCollectionState(loaded = true, error = true)) }
            ?: flowOf(CategoryCollectionState(loaded = true))
    }

    private val baseState: StateFlow<MainUiState> = combine(
        subscriptionsRepository.subscriptions,
        preferencesRepository.exchangeRate,
        presetSyncError,
    ) { subscriptions, exchangeRate, syncError ->
        MainUiState(
            subscriptions = subscriptions,
            subscriptionsLoaded = true,
            exchangeRate = exchangeRate,
            exchangeRateLoaded = true,
            presetSyncError = syncError,
            monthlyTotal = totalMonthlyYenDisplayResult(subscriptions, exchangeRate),
            annualTotal = totalAnnualYenDisplayResult(subscriptions, exchangeRate),
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    val uiState: StateFlow<MainUiState> = combine(
        baseState,
        presetReader?.presets ?: flowOf(emptyList()),
        categoryState,
    ) { state, presets, categories ->
        state.copy(
            presets = presets,
            presetsLoaded = true,
            categories = categories.categories,
            categoriesLoaded = categories.loaded,
            categoryLoadError = categories.error,
            monthlySummary = summarizeCategories(state.subscriptions, state.exchangeRate, SummaryPeriod.MONTHLY, categories.categories),
            annualSummary = summarizeCategories(state.subscriptions, state.exchangeRate, SummaryPeriod.ANNUAL, categories.categories),
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        presetSynchronizer?.let { synchronizer ->
            viewModelScope.launch {
                if (synchronizer.synchronize().isFailure) presetSyncError.value = true
            }
        }
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch { coordinator.startup() }
        }
        viewModelScope.launch {
            refreshSharingStatus()
            sharingJoinCoordinator?.recover()
            refreshSharingStatus()
            if (_sharingUiState.value.pendingOperationType == SharingOperationType.START_UPLOAD) {
                preferencesRepository.latestSharingConsent()?.let { consent ->
                    sharingStartCoordinator?.start(consent)
                    refreshSharingStatus()
                }
            }
        }
    }

    fun onAppForeground() {
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch { coordinator.onForeground() }
        }
    }

    fun onAppBackground() {
        sharingCoordinator?.onBackground()
    }

    fun refreshSharing() {
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch { coordinator.manualRefresh() }
        }
    }

    suspend fun startSharing(): Result<Unit> {
        val coordinator = sharingStartCoordinator ?: return Result.failure(IllegalStateException("共有開始を利用できません"))
        _sharingUiState.value = _sharingUiState.value.copy(busy = true, error = null, errorKind = null)
        val result = coordinator.start(SharingConsent("sharing-consent-v1", System.currentTimeMillis()))
        refreshSharingStatus()
        val error = result.exceptionOrNull()
        val kind = when {
            error is SharingApiException && error.errorCode == "UPLOAD_INCOMPLETE" && !_sharingUiState.value.pending -> SharingStartError.EXPIRED
            error is SharingApiException -> SharingStartError.API_FAILED
            else -> null
        }
        _sharingUiState.value = _sharingUiState.value.copy(busy = false, error = if (kind == null) error?.message else null, errorKind = kind)
        return result
    }

    private suspend fun refreshSharingStatus() {
        val repository = sharingRepository ?: return
        val state = repository.currentState()
        val pending = repository.pendingOperation()?.operation_type
            ?.let { runCatching { SharingOperationType.valueOf(it) }.getOrNull() }
        _sharingUiState.value = _sharingUiState.value.copy(
            role = state?.role?.let { runCatching { SharingRole.valueOf(it) }.getOrNull() },
            pendingOperationType = pending,
        )
    }

    fun onListReloaded() {
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch { coordinator.synchronize() }
        }
    }

    suspend fun save(subscription: Subscription): Result<Unit> {
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        return afterLocalMutation(
            if (subscription.id.isBlank()) subscriptionsRepository.add(subscription) else subscriptionsRepository.update(subscription),
        )
    }

    suspend fun saveWithCategory(subscription: Subscription, category: Category?): Result<Unit> {
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        return afterLocalMutation(
            if (subscription.id.isBlank()) {
                subscriptionsRepository.addWithCategory(subscription, category)
            } else {
                subscriptionsRepository.updateWithCategory(subscription, category)
            },
        )
    }

    suspend fun saveCategory(category: Category): Result<Category> {
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        val repository = categoryRepository
            ?: return Result.failure(IllegalStateException("カテゴリを保存できません"))
        return afterLocalMutation(if (category.id.isBlank()) {
            repository.add(category)
        } else {
            repository.update(category).map { category }
        })
    }

    suspend fun deleteCategory(category: Category): Result<Unit> {
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        val repository = categoryRepository
            ?: return Result.failure(IllegalStateException("カテゴリを削除できません"))
        return afterLocalMutation(repository.delete(category))
    }

    suspend fun delete(subscription: Subscription): Result<Unit> = try {
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        subscriptionsRepository.delete(subscription)
        afterLocalMutation(Result.success(Unit))
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    fun setExchangeRate(rate: Long) = viewModelScope.launch { preferencesRepository.setExchangeRate(rate) }

    suspend fun saveExchangeRate(rate: Long): Result<Unit> = runCatching {
        preferencesRepository.setExchangeRate(rate)
    }

    fun consumePresetSyncError() {
        presetSyncError.value = false
    }

    fun retryCategories() {
        categoryReloadRequests.value += 1
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch { coordinator.synchronize() }
        }
    }

    private fun <T> afterLocalMutation(result: Result<T>): Result<T> {
        if (result.isSuccess) {
            sharingCoordinator?.let { coordinator ->
                viewModelScope.launch { coordinator.afterMutation() }
            }
        }
        return result
    }

    private suspend fun sharingMutationBlockReason(): String? {
        if (sharingRepository?.pendingOperation() != null) return "共有操作の完了まで変更できません"
        return sharingCoordinator?.canMutate()?.takeUnless { it.allowed }?.reason
    }

    companion object {
        fun factory(
            subscriptionsRepository: SubscriptionRepository,
            preferencesRepository: PreferencesRepository,
            presetSynchronizer: PresetSyncRunner? = null,
            presetReader: PresetReader? = null,
            categoryRepository: CategoryRepository? = null,
            sharingCoordinator: SharingCoordinator? = null,
            sharingStartCoordinator: SharingStartCoordinator? = null,
            sharingRepository: SharingRepository? = null,
            sharingJoinCoordinator: SharingJoinCoordinator? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(
                subscriptionsRepository,
                preferencesRepository,
                presetSynchronizer,
                presetReader,
                categoryRepository,
                sharingCoordinator,
                sharingStartCoordinator,
                sharingRepository,
                sharingJoinCoordinator,
            ) as T
        }
    }
}
