package com.enjoyyourtime.globalfitness.ui.account

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.enjoyyourtime.globalfitness.AppContainer
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.UiText
import com.enjoyyourtime.globalfitness.account.AccountUser
import com.enjoyyourtime.globalfitness.account.AuthResult
import com.enjoyyourtime.globalfitness.ads.AdSuppression
import com.enjoyyourtime.globalfitness.cloud.CloudSyncStatus
import com.enjoyyourtime.globalfitness.cloud.ConflictChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AccountAction { SIGN_IN, SIGN_OUT }

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModel(private val container: AppContainer) : ViewModel() {
    // The account and its cloud sync are built right after the first frame (the onboarding shows this view model
    // in it): until then signed out and idle, and they are built at the latest when a button uses them.
    private val engine get() = container.cloudSync

    val user: StateFlow<AccountUser?> = afterDeferred(null) { container.account.user }
    val status: StateFlow<CloudSyncStatus> = afterDeferred(CloudSyncStatus(signedIn = false)) { container.cloudSync.status }

    private val _busy = MutableStateFlow<AccountAction?>(null)
    val busy: StateFlow<AccountAction?> = _busy.asStateFlow()

    private val _message = MutableStateFlow<UiText?>(null)

    /** One-shot feedback (this screen's actions and sync notices), cleared with [consumeMessage]. */
    val message: StateFlow<UiText?> = combine(_message, afterDeferred(null) { container.cloudSync.messages }) { own, engineMessage -> own ?: engineMessage }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun signIn(activity: Activity) = perform(AccountAction.SIGN_IN, AdSuppression.SIGN_IN) {
        when (val result = container.account.signIn(activity)) {
            AuthResult.Success -> UiText.res(R.string.account_signed_in)
            AuthResult.Cancelled -> null
            is AuthResult.Failure -> result.message
        }
    }

    fun signOut() = perform(AccountAction.SIGN_OUT, null) {
        engine.signOut()
        UiText.res(R.string.account_signed_out)
    }

    fun syncNow() = engine.syncNow()

    fun resolveConflict(choice: ConflictChoice) = engine.resolveConflict(choice)

    /** Runs in the app scope (keeps going if this screen closes); progress in [status], result in [message]. */
    fun deleteCloudDataAndAccount(activity: Activity) = engine.deleteCloudDataAndAccount(activity)

    fun consumeMessage() {
        _message.value = null
        engine.consumeMessage()
    }

    private fun perform(action: AccountAction, suppressAds: String?, block: suspend () -> UiText?) {
        if (_busy.value != null) return
        _busy.value = action
        suppressAds?.let { container.adSuppression.set(it, true) }
        viewModelScope.launch {
            try {
                _message.value = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = UiText.res(R.string.account_unexpected_error, UiText.detailOf(e))
            } finally {
                suppressAds?.let { container.adSuppression.set(it, false) }
                _busy.value = null
            }
        }
    }

    /** [module]'s flow once the deferred modules are built, [neutral] before. */
    private fun <T> afterDeferred(neutral: T, module: () -> StateFlow<T>): StateFlow<T> =
        container.deferredReady
            .flatMapLatest { ready -> if (ready) module() else flowOf(neutral) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, neutral)

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as GlobalFitnessApp
                AccountViewModel(app.container)
            }
        }
    }
}
