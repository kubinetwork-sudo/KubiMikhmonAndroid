package id.kubinetwork.mikhmon.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.sessionDataStore by preferencesDataStore(name = "session")

class SessionStore(private val context: Context) {
    private val tokenKey = stringPreferencesKey("token")
    private val routerKey = stringPreferencesKey("router")

    suspend fun read(): Pair<String, String> {
        val values = context.sessionDataStore.data.first()
        return (values[tokenKey] ?: "") to (values[routerKey] ?: "")
    }

    suspend fun save(token: String, router: String) {
        context.sessionDataStore.edit { it[tokenKey] = token; it[routerKey] = router }
    }

    suspend fun clear() = context.sessionDataStore.edit { it.clear() }
}
