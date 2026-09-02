package com.simplesubscriptionmanager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.simplesubscriptionmanager.data.PreferencesRepository
import com.simplesubscriptionmanager.data.PresetEntity
import com.simplesubscriptionmanager.data.PresetReader
import com.simplesubscriptionmanager.data.SubscriptionRepository
import com.simplesubscriptionmanager.domain.Subscription
import com.simplesubscriptionmanager.domain.totalAnnualYenDisplayResult
import com.simplesubscriptionmanager.domain.totalMonthlyYenDisplayResult
import com.simplesubscriptionmanager.domain.TotalYen
import com.simplesubscriptionmanager.sync.PresetSyncRunner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class MainUiState(
    val subscriptions: List<Subscription> = emptyList(),
    val categories: List<String> = emptyList(),
    val presets: List<PresetEntity> = emptyList(),
    val subscriptionsLoaded: Boolean = false,
    val presetsLoaded: Boolean = false,
    val exchangeRate: Long = PreferencesRepository.DEFAULT_EXCHANGE_RATE,
    val exchangeRateLoaded: Boolean = false,
    val presetSyncError: Boolean = false,
    val monthlyTotal: Result<TotalYen> = Result.success(TotalYen(0L)),
    val annualTotal: Result<TotalYen> = Result.success(TotalYen(0L)),
)

class MainViewModel(
    private val subscriptionsRepository: SubscriptionRepository,
    private val preferencesRepository: PreferencesRepository,
    private val presetSynchronizer: PresetSyncRunner? = null,
    private val presetReader: PresetReader? = null,
) : ViewModel() {
    private val presetSyncError = MutableStateFlow(false)

    private val baseState: StateFlow<MainUiState> = combine(
        subscriptionsRepository.subscriptions,
        subscriptionsRepository.categories,
        preferencesRepository.exchangeRate,
        presetSyncError,
    ) { subscriptions, categories, exchangeRate, syncError ->
        MainUiState(
            subscriptions = subscriptions,
            categories = categories,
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
    ) { state, presets -> state.copy(presets = presets, presetsLoaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        presetSynchronizer?.let { synchronizer ->
            viewModelScope.launch {
                if (synchronizer.synchronize().isFailure) presetSyncError.value = true
            }
        }
    }

    suspend fun save(subscription: Subscription): Result<Unit> =
        if (subscription.id.isBlank()) subscriptionsRepository.add(subscription) else subscriptionsRepository.update(subscription)

    suspend fun delete(subscription: Subscription): Result<Unit> = try {
        subscriptionsRepository.delete(subscription)
        Result.success(Unit)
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

    companion object {
        fun factory(
            subscriptionsRepository: SubscriptionRepository,
            preferencesRepository: PreferencesRepository,
            presetSynchronizer: PresetSyncRunner? = null,
            presetReader: PresetReader? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(subscriptionsRepository, preferencesRepository, presetSynchronizer, presetReader) as T
        }
    }
}
