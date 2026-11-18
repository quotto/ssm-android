package com.simplesubscriptionmanager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.simplesubscriptionmanager.BuildConfig
import com.simplesubscriptionmanager.data.CategoryRepository
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetReader
import com.simplesubscriptionmanager.data.SharingCategorySnapshot
import com.simplesubscriptionmanager.data.SharingOperationType
import com.simplesubscriptionmanager.data.SharingRepository
import com.simplesubscriptionmanager.data.SharingRole
import com.simplesubscriptionmanager.data.SharingSubscriptionSnapshot
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.Category
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.SummaryBreakdown
import com.simplesubscriptionmanager.domain.SummaryPeriod
import com.simplesubscriptionmanager.domain.TotalYen
import com.simplesubscriptionmanager.domain.summarizeCategories
import com.simplesubscriptionmanager.domain.totalAnnualYenDisplayResult
import com.simplesubscriptionmanager.domain.totalMonthlyYenDisplayResult
import com.simplesubscriptionmanager.domain.validateCategory
import com.simplesubscriptionmanager.domain.validateSubscription
import com.simplesubscriptionmanager.network.SharingApiException
import com.simplesubscriptionmanager.network.SharingInvitationCreated
import com.simplesubscriptionmanager.network.SharingInvitationPreview
import com.simplesubscriptionmanager.network.SharingInviteLink
import com.simplesubscriptionmanager.network.SharingItemConflictException
import com.simplesubscriptionmanager.service.PresetSyncRunner
import com.simplesubscriptionmanager.service.SharingConsent
import com.simplesubscriptionmanager.service.SharingCoordinator
import com.simplesubscriptionmanager.service.SharingCrudCoordinator
import com.simplesubscriptionmanager.service.SharingJoinCoordinator
import com.simplesubscriptionmanager.service.SharingLifecycleCoordinator
import com.simplesubscriptionmanager.service.SharingStartCoordinator
import com.simplesubscriptionmanager.service.SharingSyncOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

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
    private val sharingCrudCoordinator: SharingCrudCoordinator? = null,
    private val sharingLifecycleCoordinator: SharingLifecycleCoordinator? = null,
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
            val result =
                sharingJoinCoordinator?.preview(token)
                    ?: Result.failure(IllegalStateException("招待を確認できません"))
            if (_inviteToken.value == token) {
                _inviteUiState.value =
                    InviteUiState(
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
        if (result.isSuccess) {
            clearInviteToken()
        } else {
            _inviteUiState.value =
                _inviteUiState.value.copy(
                    joining = false,
                    error = inviteError(requireNotNull(result.exceptionOrNull())),
                )
        }
        return result
    }

    private fun inviteError(error: Throwable): InviteError =
        when {
            error is SharingApiException && error.errorCode == "WORKSPACE_FULL" -> InviteError.WORKSPACE_FULL
            error is SharingApiException && error.errorCode == "INVITATION_UNAVAILABLE" -> InviteError.UNAVAILABLE
            else -> InviteError.FAILED
        }

    enum class SharingStartError { EXPIRED, API_FAILED }

    data class SharingUiState(
        val role: SharingRole? = null,
        val selfMembershipId: String? = null,
        val members: List<com.simplesubscriptionmanager.data.SharingMemberEntity> = emptyList(),
        val pendingOperationType: SharingOperationType? = null,
        val busy: Boolean = false,
        val error: String? = null,
        val errorKind: SharingStartError? = null,
        val invitation: SharingInvitationCreated? = null,
        val revocationGeneration: Int = 0,
        val mutationBlockedReason: String? = null,
        val refreshing: Boolean = false,
        val refreshErrorGeneration: Int = 0,
    ) {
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
    private val categoryState =
        categoryReloadRequests.flatMapLatest {
            categoryRepository
                ?.categories
                ?.map { CategoryCollectionState(categories = it, loaded = true) }
                ?.onStart { emit(CategoryCollectionState()) }
                ?.catch { emit(CategoryCollectionState(loaded = true, error = true)) }
                ?: flowOf(CategoryCollectionState(loaded = true))
        }

    private val baseState: StateFlow<MainUiState> =
        combine(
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
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    val uiState: StateFlow<MainUiState> =
        combine(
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
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        presetSynchronizer?.let { synchronizer ->
            viewModelScope.launch {
                if (synchronizer.synchronize().isFailure) presetSyncError.value = true
            }
        }
        viewModelScope.launch {
            refreshSharingStatus()
            sharingJoinCoordinator?.recover()
            sharingCrudCoordinator?.recover()
            sharingLifecycleCoordinator?.recover()
            sharingCoordinator?.startup()
            refreshSharingStatus()
            if (_sharingUiState.value.pendingOperationType == SharingOperationType.START_UPLOAD) {
                preferencesRepository.latestSharingConsent()?.let { consent ->
                    sharingStartCoordinator?.start(consent)
                    refreshSharingStatus()
                }
            }
        }
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch {
                coordinator.revocationEvents.collect {
                    val localState = sharingRepository?.currentState()
                    val pending = sharingRepository?.pendingLifecycleOperation()
                    val result =
                        if (localState?.role == SharingRole.OWNER.name &&
                            pending?.operation_type == SharingOperationType.CLOUD_DELETE.name
                        ) {
                            sharingLifecycleCoordinator?.recover()
                        } else {
                            sharingLifecycleCoordinator?.initializeAfterExplicitRevocation()
                        } ?: Result.failure(IllegalStateException("共有データを初期化できません"))
                    if (result.isSuccess) {
                        refreshSharingStatus()
                        _sharingUiState.value =
                            _sharingUiState.value.copy(
                                revocationGeneration = _sharingUiState.value.revocationGeneration + 1,
                            )
                    } else {
                        _sharingUiState.value = _sharingUiState.value.copy(error = "共有データを初期化できません")
                    }
                }
            }
        }
    }

    fun onAppForeground() {
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch {
                coordinator.onForeground()
                refreshSharingStatus()
            }
        }
    }

    fun onAppBackground() {
        sharingCoordinator?.onBackground()
    }

    fun refreshSharing() {
        if (_sharingUiState.value.role == null || _sharingUiState.value.refreshing) return
        sharingCoordinator?.let { coordinator ->
            _sharingUiState.value = _sharingUiState.value.copy(refreshing = true)
            viewModelScope.launch {
                try {
                    val recovered = recoverPendingCrud()
                    val failed =
                        if (recovered.isSuccess) {
                            coordinator.manualRefresh().outcome in setOf(SharingSyncOutcome.OFFLINE, SharingSyncOutcome.FAILED)
                        } else {
                            true
                        }
                    refreshSharingStatus()
                    if (failed) {
                        _sharingUiState.value =
                            _sharingUiState.value.copy(
                                refreshErrorGeneration = _sharingUiState.value.refreshErrorGeneration + 1,
                            )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    _sharingUiState.value =
                        _sharingUiState.value.copy(
                            refreshErrorGeneration = _sharingUiState.value.refreshErrorGeneration + 1,
                        )
                } finally {
                    _sharingUiState.value = _sharingUiState.value.copy(refreshing = false)
                }
            }
        }
    }

    fun consumeSharingRefreshError() {
        _sharingUiState.value = _sharingUiState.value.copy(refreshErrorGeneration = 0)
    }

    suspend fun startSharing(): Result<Unit> {
        val coordinator = sharingStartCoordinator ?: return Result.failure(IllegalStateException("共有開始を利用できません"))
        _sharingUiState.value = _sharingUiState.value.copy(busy = true, error = null, errorKind = null)
        val result = coordinator.start(SharingConsent("sharing-consent-v1", System.currentTimeMillis()))
        refreshSharingStatus()
        val error = result.exceptionOrNull()
        val kind =
            when {
                error is SharingApiException &&
                    error.errorCode == "UPLOAD_INCOMPLETE" &&
                    !_sharingUiState.value.pending -> SharingStartError.EXPIRED

                error is SharingApiException -> SharingStartError.API_FAILED

                else -> null
            }
        _sharingUiState.value =
            _sharingUiState.value.copy(busy = false, error = if (kind == null) error?.message else null, errorKind = kind)
        return result
    }

    private suspend fun refreshSharingStatus() {
        val repository = sharingRepository ?: return
        val state = repository.currentState()
        val members = if (state == null) emptyList() else repository.currentMembers()
        val pending =
            repository
                .pendingOperation()
                ?.operation_type
                ?.let { runCatching { SharingOperationType.valueOf(it) }.getOrNull() }
        _sharingUiState.value =
            _sharingUiState.value.copy(
                role =
                    state?.let { current ->
                        members
                            .singleOrNull {
                                it.membership_id == current.self_membership_id && it.role == current.role
                            }?.role
                            ?.let { runCatching { SharingRole.valueOf(it) }.getOrNull() }
                    },
                selfMembershipId = state?.self_membership_id,
                members = members,
                pendingOperationType = pending,
                mutationBlockedReason = sharingCoordinator?.canMutate()?.takeUnless { it.allowed }?.reason,
            )
    }

    suspend fun createSharingInvitation(label: String): Result<Unit> =
        lifecycleAction {
            val created =
                sharingLifecycleCoordinator?.createInvitation(label)
                    ?: return@lifecycleAction Result.failure(IllegalStateException("招待を作成できません"))
            created.map { invitation ->
                check(SharingInviteLink.tokenFrom(invitation.inviteUrl, BuildConfig.SHARING_LINK_HOST) != null) {
                    "招待URLを検証できません"
                }
                _sharingUiState.value = _sharingUiState.value.copy(invitation = invitation)
            }
        }

    fun clearSharingInvitation() {
        _sharingUiState.value = _sharingUiState.value.copy(invitation = null, error = null)
    }

    suspend fun removeSharingMember(membershipId: String): Result<Unit> =
        lifecycleAction {
            sharingLifecycleCoordinator?.removeMember(membershipId)
                ?: Result.failure(IllegalStateException("メンバーを削除できません"))
        }

    suspend fun updateSharingMemberLabel(
        membershipId: String,
        label: String,
    ): Result<Unit> =
        lifecycleAction {
            sharingLifecycleCoordinator?.updateMemberLabel(membershipId, label)
                ?: Result.failure(IllegalStateException("参加者ラベルを変更できません"))
        }

    suspend fun prepareSharingCloudDelete(): Result<Unit> =
        lifecycleAction {
            sharingLifecycleCoordinator?.refreshBeforeCloudDelete()
                ?: Result.failure(IllegalStateException("最新の共有情報を取得できません"))
        }

    suspend fun leaveSharing(): Result<Unit> =
        lifecycleAction {
            sharingLifecycleCoordinator?.leave()
                ?: Result.failure(IllegalStateException("共有を解除できません"))
        }

    suspend fun deleteSharingCloudData(): Result<Unit> =
        lifecycleAction {
            sharingLifecycleCoordinator?.deleteCloudData()
                ?: Result.failure(IllegalStateException("クラウドデータを削除できません"))
        }

    private suspend fun lifecycleAction(block: suspend () -> Result<Unit>): Result<Unit> {
        sharingMutationBlockReason()?.let { reason ->
            _sharingUiState.value = _sharingUiState.value.copy(error = reason, mutationBlockedReason = reason)
            return Result.failure(IllegalStateException(reason))
        }
        _sharingUiState.value = _sharingUiState.value.copy(busy = true, error = null)
        val result =
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
        val failure = result.exceptionOrNull()
        if (failure is SharingApiException && failure.kind == com.simplesubscriptionmanager.network.SharingApiFailureKind.REVOCATION) {
            val reset =
                sharingLifecycleCoordinator?.initializeAfterExplicitRevocation()
                    ?: Result.failure(IllegalStateException("共有データを初期化できません"))
            if (reset.isSuccess) {
                refreshSharingStatus()
                _sharingUiState.value =
                    _sharingUiState.value.copy(
                        revocationGeneration = _sharingUiState.value.revocationGeneration + 1,
                    )
            }
        }
        refreshSharingStatus()
        _sharingUiState.value =
            _sharingUiState.value.copy(
                busy = false,
                error = result.exceptionOrNull()?.let(::lifecycleErrorMessage),
            )
        return result
    }

    private fun lifecycleErrorMessage(error: Throwable): String =
        when {
            error is SharingApiException && error.errorCode == "WORKSPACE_FULL" -> {
                "共有メンバーが上限に達しています"
            }

            error is SharingApiException && error.kind == com.simplesubscriptionmanager.network.SharingApiFailureKind.REVOCATION -> {
                "共有が解除されています。再読み込みしてください"
            }

            error is SharingApiException -> {
                "共有操作を完了できませんでした"
            }

            else -> {
                error.message ?: "共有操作を完了できませんでした"
            }
        }

    fun onListReloaded() {
        sharingCoordinator?.let { coordinator ->
            viewModelScope.launch { coordinator.synchronize() }
        }
    }

    suspend fun save(subscription: Subscription): Result<Unit> {
        if (sharingRepository?.currentState() != null) return saveSharedSubscription(subscription)
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        return afterLocalMutation(
            if (subscription.id.isBlank()) subscriptionsRepository.add(subscription) else subscriptionsRepository.update(subscription),
        )
    }

    suspend fun saveWithCategory(
        subscription: Subscription,
        category: Category?,
    ): Result<Unit> {
        if (sharingRepository?.currentState() != null) return saveSharedSubscription(subscription.copy(categoryId = category?.id))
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
        if (sharingRepository?.currentState() != null) {
            val coordinator = sharingCrudCoordinator ?: return Result.failure(IllegalStateException("共有カテゴリを保存できません"))
            val recovery = recoverPendingCrud()
            if (recovery.isFailure) return Result.failure(requireNotNull(recovery.exceptionOrNull()))
            if (recovery.getOrThrow()) return Result.failure(previousCrudCompleted())
            sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
            val normalized = validateCategory(category).getOrElse { return Result.failure(it) }
            val old =
                if (category.id.isBlank()) {
                    null
                } else {
                    categoryRepository?.findEntity(category.id)
                        ?: return Result.failure(IllegalStateException("カテゴリの最新版を確認してください"))
                }
            val now = System.currentTimeMillis()
            val value =
                SharingCategorySnapshot(
                    id = old?.id ?: UUID.randomUUID().toString(),
                    name = normalized.name,
                    color = normalized.color,
                    revision = old?.server_revision ?: 1,
                    createdAt = old?.created_at ?: now,
                    updatedAt = now,
                )
            return sharedResult(
                if (old == null) {
                    coordinator.createCategory(value)
                } else {
                    coordinator.updateCategory(
                        value,
                        old.server_revision ?: return Result.failure(IllegalStateException("カテゴリのrevisionがありません")),
                    )
                },
            ).map { normalized.copy(id = value.id) }
        }
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        val repository =
            categoryRepository
                ?: return Result.failure(IllegalStateException("カテゴリを保存できません"))
        return afterLocalMutation(
            if (category.id.isBlank()) {
                repository.add(category)
            } else {
                repository.update(category).map { category }
            },
        )
    }

    suspend fun deleteCategory(category: Category): Result<Unit> {
        if (sharingRepository?.currentState() != null) {
            val recovery = recoverPendingCrud()
            if (recovery.isFailure) return Result.failure(requireNotNull(recovery.exceptionOrNull()))
            if (recovery.getOrThrow()) return Result.failure(previousCrudCompleted())
            sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
            val old =
                categoryRepository?.findEntity(category.id)
                    ?: return Result.failure(IllegalStateException("カテゴリの最新版を確認してください"))
            val revision = old.server_revision ?: return Result.failure(IllegalStateException("カテゴリのrevisionがありません"))
            val coordinator = sharingCrudCoordinator ?: return Result.failure(IllegalStateException("共有カテゴリを削除できません"))
            return sharedResult(coordinator.deleteCategory(category.id, revision))
        }
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        val repository =
            categoryRepository
                ?: return Result.failure(IllegalStateException("カテゴリを削除できません"))
        return afterLocalMutation(repository.delete(category))
    }

    suspend fun delete(subscription: Subscription): Result<Unit> =
        try {
            if (sharingRepository?.currentState() != null) {
                val recovery = recoverPendingCrud()
                if (recovery.isFailure) return Result.failure(requireNotNull(recovery.exceptionOrNull()))
                if (recovery.getOrThrow()) return Result.failure(previousCrudCompleted())
                sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
                val old =
                    subscriptionsRepository.findEntity(subscription.id)
                        ?: return Result.failure(IllegalStateException("登録の最新版を確認してください"))
                val revision = old.server_revision ?: return Result.failure(IllegalStateException("登録のrevisionがありません"))
                val coordinator = sharingCrudCoordinator ?: return Result.failure(IllegalStateException("共有登録を削除できません"))
                return sharedResult(coordinator.deleteSubscription(subscription.id, revision))
            }
            sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
            subscriptionsRepository.delete(subscription)
            afterLocalMutation(Result.success(Unit))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }

    fun setExchangeRate(rate: Long) = viewModelScope.launch { preferencesRepository.setExchangeRate(rate) }

    suspend fun saveExchangeRate(rate: Long): Result<Unit> =
        runCatching {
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

    private suspend fun saveSharedSubscription(subscription: Subscription): Result<Unit> {
        val recovery = recoverPendingCrud()
        if (recovery.isFailure) return Result.failure(requireNotNull(recovery.exceptionOrNull()))
        if (recovery.getOrThrow()) return Result.failure(previousCrudCompleted())
        sharingMutationBlockReason()?.let { return Result.failure(IllegalStateException(it)) }
        val coordinator = sharingCrudCoordinator ?: return Result.failure(IllegalStateException("共有登録を保存できません"))
        val normalized = validateSubscription(subscription).getOrElse { return Result.failure(it) }
        val old =
            if (subscription.id.isBlank()) {
                null
            } else {
                subscriptionsRepository.findEntity(subscription.id)
                    ?: return Result.failure(IllegalStateException("登録の最新版を確認してください"))
            }
        val now = System.currentTimeMillis()
        val value =
            SharingSubscriptionSnapshot(
                id = old?.id ?: UUID.randomUUID().toString(),
                serviceName = normalized.serviceName,
                billingCycle = normalized.billingCycle,
                amount = normalized.amount,
                currency = normalized.currency,
                categoryId = normalized.categoryId,
                status = normalized.status,
                revision = old?.server_revision ?: 1,
                createdAt = old?.created_at ?: now,
                updatedAt = now,
            )
        return sharedResult(
            if (old == null) {
                coordinator.createSubscription(value)
            } else {
                coordinator.updateSubscription(
                    value,
                    old.server_revision ?: return Result.failure(IllegalStateException("登録のrevisionがありません")),
                )
            },
        )
    }

    private suspend fun sharedResult(result: Result<Unit>): Result<Unit> {
        refreshSharingStatus()
        if (result.exceptionOrNull() is SharingItemConflictException) sharingCoordinator?.manualRefresh()
        return result
    }

    private suspend fun sharingMutationBlockReason(): String? {
        if (sharingRepository?.pendingOperation() != null) return "共有操作の完了まで変更できません"
        return sharingCoordinator?.canMutate()?.takeUnless { it.allowed }?.reason
    }

    /** 通信失敗後は新しい入力で上書きせず、永続化済みのCRUDを同一内容で完了させる。 */
    private suspend fun recoverPendingCrud(): Result<Boolean> {
        val repository = sharingRepository ?: return Result.success(false)
        val pending = repository.pendingOperation()?.operation_type?.startsWith("CRUD_") == true
        if (!pending) return Result.success(false)
        val coordinator =
            sharingCrudCoordinator
                ?: return Result.failure(IllegalStateException("共有操作を再開できません"))
        val result = coordinator.recover()
        refreshSharingStatus()
        return result.map { true }
    }

    private fun previousCrudCompleted() =
        IllegalStateException(
            "前の共有操作を完了しました。最新版を確認して、もう一度操作してください",
        )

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
            sharingCrudCoordinator: SharingCrudCoordinator? = null,
            sharingLifecycleCoordinator: SharingLifecycleCoordinator? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MainViewModel(
                        subscriptionsRepository,
                        preferencesRepository,
                        presetSynchronizer,
                        presetReader,
                        categoryRepository,
                        sharingCoordinator,
                        sharingStartCoordinator,
                        sharingRepository,
                        sharingJoinCoordinator,
                        sharingCrudCoordinator,
                        sharingLifecycleCoordinator,
                    ) as T
            }
    }
}
