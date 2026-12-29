package id.kubinetwork.mikhmon

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.kubinetwork.mikhmon.data.ApiClient
import id.kubinetwork.mikhmon.data.BillingItem
import id.kubinetwork.mikhmon.data.DashboardData
import id.kubinetwork.mikhmon.data.LoginBody
import id.kubinetwork.mikhmon.data.PaymentConfirmBody
import id.kubinetwork.mikhmon.data.IsolationBody
import id.kubinetwork.mikhmon.data.CustomerSaveBody
import id.kubinetwork.mikhmon.data.RouterItem
import id.kubinetwork.mikhmon.data.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

data class MainUiState(
    val loading: Boolean = true,
    val loggedIn: Boolean = false,
    val username: String = "",
    val dashboard: DashboardData? = null,
    val billing: List<BillingItem> = emptyList(),
    val routers: List<RouterItem> = emptyList(),
    val selectedRouter: RouterItem? = null,
    val error: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val api = ApiClient()
    private val session = SessionStore(application)
    private var routerId = ""
    private var pendingToken = ""
    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val (token, savedRouter) = session.read()
            if (token.isNotBlank() && savedRouter.isNotBlank()) {
                api.token = token
                routerId = savedRouter
                _state.value = _state.value.copy(loading = false, loggedIn = true)
                viewModelScope.launch {
                    runCatching { api.service.routers() }
                        .onSuccess { response ->
                            val available = response.routers
                            _state.value = _state.value.copy(
                                routers = available,
                                selectedRouter = available.firstOrNull { it.id == savedRouter }
                            )
                        }
                    refresh()
                }
            } else _state.value = _state.value.copy(loading = false)
        }
    }

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            _state.value = _state.value.copy(error = "Username dan password wajib diisi.")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { api.service.login(LoginBody(username.trim(), password)) }
                .onSuccess { response ->
                    val token = response.token
                    val router = response.routers.singleOrNull()
                    if (!response.success || token.isNullOrBlank() || response.routers.isEmpty()) {
                        _state.value = _state.value.copy(loading = false, error = response.error ?: "Router belum terdaftar di Mikhmon hosting.")
                    } else if (router == null) {
                        pendingToken = token
                        _state.value = _state.value.copy(loading = false, error = null, username = username.trim(), routers = response.routers)
                    } else {
                        activateRouter(token, username.trim(), router)
                    }
                }
                .onFailure { _state.value = _state.value.copy(loading = false, error = readableError(it)) }
        }
    }

    fun selectRouter(router: RouterItem) {
        if (pendingToken.isBlank()) return
        activateRouter(pendingToken, _state.value.username, router)
        pendingToken = ""
    }

    private fun activateRouter(token: String, username: String, router: RouterItem) {
        api.token = token
        routerId = router.id
        viewModelScope.launch {
            session.save(token, router.id)
            _state.value = _state.value.copy(loading = false, loggedIn = true, username = username, selectedRouter = router)
            refresh()
        }
    }

    fun changeRouter(router: RouterItem) {
        if (router.id.isBlank() || router.id == routerId || api.token.isBlank()) return
        routerId = router.id
        viewModelScope.launch {
            session.save(api.token, router.id)
            _state.value = _state.value.copy(loading = true, selectedRouter = router, error = null)
            refresh()
        }
    }

    fun refresh() {
        if (routerId.isBlank()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val (dashboard, billing) = coroutineScope {
                    val dashboardCall = async { api.service.dashboard(router = routerId) }
                    val billingCall = async { api.service.billing(router = routerId) }
                    dashboardCall.await() to billingCall.await()
                }
                if (!dashboard.success || !billing.success) {
                    _state.value = _state.value.copy(loading = false, error = dashboard.error ?: billing.error ?: "Data gagal dimuat.")
                } else {
                    _state.value = _state.value.copy(loading = false, dashboard = dashboard.dashboard, billing = billing.items)
                }
            } catch (error: Throwable) {
                _state.value = _state.value.copy(loading = false, error = readableError(error))
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            runCatching { api.service.logout() }
            api.token = ""
            routerId = ""
            session.clear()
            _state.value = MainUiState(loading = false)
        }
    }

    fun confirmPayment(account: String, method: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { api.service.confirmPayment(routerId, PaymentConfirmBody(account, method)) }
                .onSuccess { response ->
                    if (response.success) refresh()
                    else _state.value = _state.value.copy(loading = false, error = response.error ?: "Konfirmasi pembayaran gagal.")
                }
                .onFailure { _state.value = _state.value.copy(loading = false, error = readableError(it)) }
        }
    }

    fun isolationAction(account: String, operation: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { api.service.isolationAction(routerId, IsolationBody(account, operation)) }
                .onSuccess { response ->
                    if (response.success) refresh()
                    else _state.value = _state.value.copy(loading = false, error = response.error ?: "Perubahan isolir gagal.")
                }
                .onFailure { _state.value = _state.value.copy(loading = false, error = readableError(it)) }
        }
    }

    fun saveCustomer(body: CustomerSaveBody) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { api.service.saveCustomer(routerId, body) }
                .onSuccess { response ->
                    if (response.success) refresh()
                    else _state.value = _state.value.copy(loading = false, error = response.error ?: "Data pelanggan gagal disimpan.")
                }
                .onFailure { _state.value = _state.value.copy(loading = false, error = readableError(it)) }
        }
    }

    private fun readableError(error: Throwable): String = error.message ?: "Tidak dapat terhubung ke server."
}

