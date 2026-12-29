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
import id.kubinetwork.mikhmon.routeros.EncryptedRouterStore
import id.kubinetwork.mikhmon.routeros.RouterOsClient
import id.kubinetwork.mikhmon.routeros.RouterOsDashboard
import id.kubinetwork.mikhmon.routeros.RouterProfile
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MainUiState(
    val loading: Boolean = true,
    val loggedIn: Boolean = false,
    val username: String = "",
    val dashboard: DashboardData? = null,
    val billing: List<BillingItem> = emptyList(),
    val routers: List<RouterItem> = emptyList(),
    val selectedRouter: RouterItem? = null,
    val routerProfiles: List<RouterProfile> = emptyList(),
    val directRouter: RouterProfile? = null,
    val routerStatus: String? = null,
    val error: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val api = ApiClient()
    private val session = SessionStore(application)
    private val routerStore = EncryptedRouterStore(application)
    private val routerClient = RouterOsClient()
    private var routerId = ""
    private var pendingToken = ""
    private var directRouter: RouterProfile? = null
    private val _state = MutableStateFlow(MainUiState(routerProfiles = routerStore.list()))
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val (token, savedRouter) = session.read()
            if (token.isNotBlank() && savedRouter.isNotBlank()) {
                api.token = token
                routerId = savedRouter
                _state.value = _state.value.copy(loading = false, loggedIn = true)
                launch {
                    runCatching { api.service.routers() }.onSuccess { response ->
                        _state.value = _state.value.copy(routers = response.routers, selectedRouter = response.routers.firstOrNull { it.id == savedRouter })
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
                        _state.value = _state.value.copy(loading = false, username = username.trim(), routers = response.routers)
                    } else activateRouter(token, username.trim(), router)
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
        directRouter = null
        viewModelScope.launch {
            session.save(token, router.id)
            _state.value = _state.value.copy(loading = false, loggedIn = true, username = username, selectedRouter = router, directRouter = null)
            refresh()
        }
    }

    fun changeRouter(router: RouterItem) {
        if (router.id.isBlank() || router.id == routerId || api.token.isBlank()) return
        routerId = router.id
        directRouter = null
        viewModelScope.launch {
            session.save(api.token, router.id)
            _state.value = _state.value.copy(loading = true, selectedRouter = router, directRouter = null, error = null)
            refresh()
        }
    }

    fun saveRouterProfile(profile: RouterProfile) {
        routerStore.save(profile)
        _state.value = _state.value.copy(routerProfiles = routerStore.list())
    }

    fun deleteRouterProfile(id: String) {
        routerStore.delete(id)
        if (directRouter?.id == id) {
            directRouter = null
            viewModelScope.launch { routerClient.close() }
        }
        _state.value = _state.value.copy(routerProfiles = routerStore.list(), directRouter = directRouter)
    }

    fun testRouterConnection(profile: RouterProfile) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, routerStatus = "Menghubungkan ke RouterOSâ€¦", error = null)
            runCatching { routerClient.testConnection(profile) }
                .onSuccess { response ->
                    val version = response.rows.firstOrNull()?.get("version").orEmpty()
                    directRouter = profile
                    saveRouterProfile(profile)
                    _state.value = _state.value.copy(loading = false, loggedIn = true, username = profile.username, directRouter = profile, routerStatus = "Terhubung${version.takeIf { it.isNotBlank() }?.let { " · RouterOS $it" } ?: ""}")
                    refresh()
                }
                .onFailure { _state.value = _state.value.copy(loading = false, routerStatus = "Router offline atau kredensial salah.", error = readableError(it)) }
        }
    }

    fun refresh() {
        directRouter?.let { refreshDirect(it); return }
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
                } else _state.value = _state.value.copy(loading = false, dashboard = dashboard.dashboard, billing = billing.items, routerStatus = "Terhubung melalui Mobile API")
            } catch (error: Throwable) {
                _state.value = _state.value.copy(loading = false, error = readableError(error), routerStatus = "Mobile API tidak dapat menghubungi router")
            }
        }
    }

    private fun refreshDirect(@Suppress("UNUSED_PARAMETER") profile: RouterProfile) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { RouterOsDashboard(routerClient).read() }
                .onSuccess { dashboard -> _state.value = _state.value.copy(loading = false, dashboard = dashboard, routerStatus = _state.value.routerStatus ?: "Terhubung langsung") }
                .onFailure { _state.value = _state.value.copy(loading = false, error = readableError(it), routerStatus = "Router offline") }
        }
    }

    fun logout() {
        viewModelScope.launch {
            runCatching { api.service.logout() }
            routerClient.close()
            api.token = ""
            routerId = ""
            directRouter = null
            session.clear()
            _state.value = MainUiState(loading = false, routerProfiles = routerStore.list())
        }
    }

    fun confirmPayment(account: String, method: String) = action { api.service.confirmPayment(routerId, PaymentConfirmBody(account, method)) }
    fun isolationAction(account: String, operation: String) = action { api.service.isolationAction(routerId, IsolationBody(account, operation)) }
    fun saveCustomer(body: CustomerSaveBody) = action { api.service.saveCustomer(routerId, body) }

    private fun action(call: suspend () -> id.kubinetwork.mikhmon.data.ApiResponse<Unit>) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { call() }.onSuccess { response ->
                if (response.success) refresh() else _state.value = _state.value.copy(loading = false, error = response.error ?: "Aksi gagal dijalankan.")
            }.onFailure { _state.value = _state.value.copy(loading = false, error = readableError(it)) }
        }
    }

    private fun readableError(error: Throwable): String = error.message ?: "Tidak dapat terhubung ke server atau router."

    override fun onCleared() {
        viewModelScope.launch { routerClient.close() }
        super.onCleared()
    }
}

