package id.kubinetwork.mikhmon.data

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

@Serializable
data class LoginBody(val username: String, val password: String)

@Serializable
data class PaymentConfirmBody(
    val account: String,
    val payment_method: String,
    val notes: String = ""
)

@Serializable
data class IsolationBody(val account: String, val operation: String)

@Serializable
data class CustomerSaveBody(
    val account: String,
    val customer_name: String,
    val phone: String = "",
    val start_date: String = "",
    val due_date: String = "",
    val amount: String = "",
    val billing_status: String = "unpaid",
    val auto_isolir: Boolean = false
)

interface ApiService {
    @POST("index.php?action=login")
    suspend fun login(@Body body: LoginBody): ApiResponse<Unit>

    @POST("index.php?action=logout")
    suspend fun logout(): ApiResponse<Unit>

    @GET("index.php")
    suspend fun routers(@Query("action") action: String = "routers"): ApiResponse<Unit>

    @GET("index.php")
    suspend fun dashboard(@Query("action") action: String = "dashboard", @Query("router") router: String): ApiResponse<Unit>

    @GET("index.php")
    suspend fun billing(@Query("action") action: String = "billing-pppoe", @Query("router") router: String): ApiResponse<Unit>

    @POST("index.php?action=pppoe-payment-confirm")
    suspend fun confirmPayment(@Query("router") router: String, @Body body: PaymentConfirmBody): ApiResponse<Unit>

    @POST("index.php?action=pppoe-isolation-action")
    suspend fun isolationAction(@Query("router") router: String, @Body body: IsolationBody): ApiResponse<Unit>

    @POST("index.php?action=pppoe-customer-save")
    suspend fun saveCustomer(@Query("router") router: String, @Body body: CustomerSaveBody): ApiResponse<Unit>
}

