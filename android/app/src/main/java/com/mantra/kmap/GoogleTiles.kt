package com.mantra.kmap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GoogleTiles {

    @Volatile
    var context: android.content.Context? = null

    private const val CREATE = "https://tile.googleapis.com/v1/createSession"
    private const val LIFETIME_MS = 6L * 3600 * 1000

    private data class Session(val token: String, val madeMs: Long)

    private val sessions = HashMap<String, Session>()

    data class Result(val token: String?, val problem: String?)

    fun token(mapType: String): String? =
        sessions[mapType]?.takeIf { System.currentTimeMillis() - it.madeMs < LIFETIME_MS }?.token

    suspend fun session(mapType: String, withRoads: Boolean, key: String): Result = withContext(Dispatchers.IO) {
        token(mapType)?.let { return@withContext Result(it, null) }
        try {
            val body = JSONObject().put("mapType", mapType).put("language", "en").put("region", "HR")
            if (withRoads || mapType == "terrain") body.put("layerTypes", JSONArray().put("layerRoadmap"))
            val connection = URL("$CREATE?key=$key").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Content-Type", "application/json")
            context?.let { ctx -> AndroidCaller.headers(ctx).forEach { (k, v) -> connection.setRequestProperty(k, v) } }
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                val said = runCatching { connection.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                connection.disconnect()
                val googleSays = runCatching {
                    JSONObject(said ?: "").getJSONObject("error").optString("message", "")
                }.getOrNull()?.takeIf { it.isNotBlank() }
                return@withContext Result(
                    null,
                    when {
                        googleSays != null && eeaRefusal(googleSays) ->
                            "Google refuses satellite pictures to accounts in the EU. Use Google map or terrain, or the DGU aerial."
                        googleSays != null -> "Google: $googleSays"
                        code == 429 -> "Google is limiting this key. Try again a little later."
                        code == 401 || code == 403 -> "Google refused the key ($code). Switch on the Map Tiles API for its project."
                        else -> "Google answered $code"
                    },
                )
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            connection.disconnect()
            val token = JSONObject(text).optString("session", "")
            if (token.isEmpty()) return@withContext Result(null, "Google gave no session")
            sessions[mapType] = Session(token, System.currentTimeMillis())
            Result(token, null)
        } catch (e: Exception) {
            Result(null, "Google is not reachable: ${e.javaClass.simpleName}")
        }
    }

    fun eeaRefusal(said: String): Boolean =
        said.contains("not available for your account and region", ignoreCase = true) ||
            said.contains("satellite tiles and 3D tiles", ignoreCase = true)

    fun forget() {
        sessions.clear()
    }
}
