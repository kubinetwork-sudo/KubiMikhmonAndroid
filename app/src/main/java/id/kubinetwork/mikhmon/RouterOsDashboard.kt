package id.kubinetwork.mikhmon.routeros

import id.kubinetwork.mikhmon.data.DashboardData
import id.kubinetwork.mikhmon.data.RouterBoard
import id.kubinetwork.mikhmon.data.RouterResource

class RouterOsDashboard(private val client: RouterOsClient) {
    suspend fun read(): DashboardData {
        val resourceResponse = client.execute(listOf("/system/resource/print", "=.proplist=version,uptime,cpu-load,free-memory"))
        val pppSecrets = client.execute(listOf("/ppp/secret/print", "=.proplist=name"))
        val pppActive = client.execute(listOf("/ppp/active/print", "=.proplist=name"))
        val hotspotUsers = client.execute(listOf("/ip/hotspot/user/print", "=.proplist=name"))
        val hotspotActive = client.execute(listOf("/ip/hotspot/active/print", "=.proplist=user"))
        val resource = resourceResponse.rows.firstOrNull().orEmpty()
        return DashboardData(
            resource = RouterResource(
                version = resource["version"].orEmpty().ifBlank { "-" },
                cpuLoad = resource["cpu-load"]?.toIntOrNull() ?: 0,
                freeMemory = resource["free-memory"]?.toLongOrNull() ?: 0,
                uptime = resource["uptime"].orEmpty().ifBlank { "-" }
            ),
            routerboard = RouterBoard(),
            pppoe_total = pppSecrets.rows.size,
            pppoe_active = pppActive.rows.size,
            hotspot_users = hotspotUsers.rows.size,
            hotspot_active = hotspotActive.rows.size
        )
    }
}

