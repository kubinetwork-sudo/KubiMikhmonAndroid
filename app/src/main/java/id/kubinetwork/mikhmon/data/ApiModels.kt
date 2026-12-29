package id.kubinetwork.mikhmon.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ApiResponse<T>(
    val success: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val token: String? = null,
    val expires_at: Long? = null,
    val routers: List<RouterItem> = emptyList(),
    val dashboard: DashboardData? = null,
    val items: List<BillingItem> = emptyList(),
    val count: Int = 0
)

@Serializable
data class RouterItem(val id: String = "", val name: String = "", val host: String = "")

@Serializable
data class DashboardData(
    val resource: RouterResource = RouterResource(),
    val routerboard: RouterBoard = RouterBoard(),
    val hotspot_users: Int = 0,
    val hotspot_active: Int = 0,
    val pppoe_total: Int = 0,
    val pppoe_active: Int = 0
)

@Serializable
data class RouterResource(
    val version: String = "-",
    @SerialName("board-name") val boardName: String = "-",
    @SerialName("cpu-load") val cpuLoad: Int = 0,
    @SerialName("free-memory") val freeMemory: Long = 0,
    val uptime: String = "-"
)

@Serializable data class RouterBoard(val model: String = "-")

@Serializable
data class BillingItem(
    val account: String = "",
    val customer_name: String = "",
    val customer_phone: String = "",
    val phone: String = "",
    val service_type: String = "pppoe",
    val amount: String = "",
    val due_date: String = "",
    val billing_status: String = "unset",
    val paid: Boolean = false,
    val online: Boolean = false,
    val payment_method: String = "",
    val receipt_url: String = "",
    val invoice_url: String = "",
    val isolated: Boolean = false,
    val start_date: String = "",
    val auto_isolir: Boolean = false
)
