package com.gritnative.app.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * REST client for the self-hosted Panadoro server (`server/panadoro_server.py`).
 *
 * Every function here is blocking and is called from a background dispatcher
 * by AuthService, FirestoreSync and LeaderboardService. The self-hosted flavor
 * never reaches Firebase; the cloud flavor never calls this object.
 */
object SelfHostedApi {
    private val mediaJson = "application/json; charset=utf-8".toMediaType()

    class HttpError(
        val code: Int,
        val errorCode: String,
        override val message: String
    ) : IOException(message)

    data class AuthTokens(
        val uid: String,
        val email: String,
        val idToken: String,
        val refreshToken: String,
        val expiresIn: Long
    )

    data class RemoteDocument(
        val store: Store?,
        val revision: Int,
        val updateTime: String
    )

    data class PushResult(
        val ok: Boolean,
        val conflict: Boolean,
        val message: String
    )

    data class RemoteBoard(
        val updateTime: String,
        val displayName: String,
        val nameUpdatedAt: Long,
        val tags: List<LeaderboardTag>,
        val tagsUpdatedAt: Long,
        val dayKey: String,
        val weekKey: String,
        val monthKey: String,
        val updatedAt: Long
    )

    data class PutOutcome(
        val ok: Boolean,
        val conflict: Boolean,
        val message: String
    )

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun send(
        method: String,
        path: String,
        token: String? = null,
        body: JSONObject? = null,
        accept404: Boolean = false
    ): JSONObject? {
        val base = Backend.serverUrl
        if (base.isBlank()) {
            throw HttpError(0, "NO_SERVER", "Set your self-hosted server URL first")
        }
        val builder = Request.Builder()
            .url("$base/api/v1$path")
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        val requestBody = body?.toString()?.toRequestBody(mediaJson)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(requestBody ?: "{}".toRequestBody(mediaJson))
            "PUT" -> builder.put(requestBody ?: "{}".toRequestBody(mediaJson))
            "DELETE" -> if (requestBody != null) builder.delete(requestBody) else builder.delete()
            else -> builder.get()
        }
        Backend.client().newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (accept404 && response.code == 404) return null
            if (!response.isSuccessful) throw errorFrom(response.code, text)
            if (text.isBlank()) return JSONObject()
            return try {
                JSONObject(text)
            } catch (_: Exception) {
                throw HttpError(
                    response.code,
                    "BAD_RESPONSE",
                    "The server returned something unexpected"
                )
            }
        }
    }

    private fun errorFrom(code: Int, body: String): HttpError {
        var errorCode = ""
        var message = ""
        try {
            val error = JSONObject(body).optJSONObject("error")
            if (error != null) {
                errorCode = error.optString("code")
                message = error.optString("message")
            }
        } catch (_: Exception) {
            // Fall through to the HTTP fallback below.
        }
        if (message.isBlank()) {
            message = when (code) {
                401 -> "Your session ended. Sign in again."
                403 -> "The server rejected this account"
                404 -> "The server endpoint was not found — is this a Panadoro server?"
                409, 412 -> "The data changed on another device"
                else -> "Server request failed (HTTP $code)"
            }
        }
        return HttpError(code, errorCode, message)
    }

    private fun parseTokens(json: JSONObject): AuthTokens {
        val uid = json.optString("uid")
        val idToken = json.optString("idToken")
        val refresh = json.optString("refreshToken")
        if (uid.isBlank() || idToken.isBlank() || refresh.isBlank()) {
            throw HttpError(500, "BAD_RESPONSE", "The server returned an incomplete session")
        }
        return AuthTokens(
            uid = uid,
            email = json.optString("email"),
            idToken = idToken,
            refreshToken = refresh,
            expiresIn = json.optLong("expiresIn", 3600L).coerceAtLeast(60L)
        )
    }

    fun authRegister(email: String, password: String): AuthTokens {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        return parseTokens(send("POST", "/auth/register", body = body) ?: JSONObject())
    }

    fun authLogin(email: String, password: String): AuthTokens {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        return parseTokens(send("POST", "/auth/login", body = body) ?: JSONObject())
    }

    fun authRefresh(refreshToken: String): AuthTokens {
        val body = JSONObject().put("refreshToken", refreshToken)
        return parseTokens(send("POST", "/auth/refresh", body = body) ?: JSONObject())
    }

    fun authLogout(refreshToken: String) {
        runCatching {
            send("POST", "/auth/logout", body = JSONObject().put("refreshToken", refreshToken))
        }
    }

    fun syncPull(token: String): RemoteDocument {
        val json = send("GET", "/sync", token = token, accept404 = true)
            ?: return RemoteDocument(null, 0, "")
        val payload = json.optString("payload")
        val revision = json.optInt("revision", 0)
        val store = if (payload.isBlank()) {
            null
        } else {
            try {
                GritNetJson.decodeFromString(Store.serializer(), payload)
            } catch (_: Exception) {
                throw HttpError(
                    500,
                    "BAD_DOCUMENT",
                    "The server document does not contain a valid Panadoro store"
                )
            }
        }
        return RemoteDocument(store, revision, json.optString("updateTime"))
    }

    fun syncPush(
        token: String,
        updateTime: String,
        revision: Int,
        payload: String
    ): PushResult {
        val body = JSONObject()
            .put("payload", payload)
            .put("revision", revision)
            .put("updatedAt", System.currentTimeMillis())
            .put("baseUpdateTime", updateTime)
        return try {
            send("PUT", "/sync", token = token, body = body)
            PushResult(true, false, "")
        } catch (error: HttpError) {
            if (error.code == 409 || error.code == 412) {
                PushResult(
                    false,
                    true,
                    "The data changed on another device while syncing"
                )
            } else {
                PushResult(false, false, error.message)
            }
        }
    }

    // ── Leaderboard ─────────────────────────────────────────────────────

    private fun tagToJson(tag: LeaderboardTag): JSONObject = JSONObject()
        .put("id", tag.id)
        .put("name", tag.name)
        .put("accent", tag.accent)
        .put("color", tag.color)
        .put("shape", tag.shape)
        .put("icon", tag.icon)
        .put("updatedAt", tag.updatedAt)
        .put("day", tag.daySeconds)
        .put("week", tag.weekSeconds)
        .put("month", tag.monthSeconds)
        .put("all", tag.allSeconds)

    private fun tagFromJson(json: JSONObject): LeaderboardTag = LeaderboardTag(
        id = json.optString("id"),
        name = json.optString("name").ifBlank { "Focus" },
        accent = json.optString("accent").ifBlank { "primary" },
        color = json.optString("color"),
        shape = json.optString("shape").ifBlank { "Cookie7Sided" },
        icon = json.optString("icon").ifBlank { "local_fire_department" },
        updatedAt = json.optLong("updatedAt"),
        daySeconds = json.optLong("day"),
        weekSeconds = json.optLong("week"),
        monthSeconds = json.optLong("month"),
        allSeconds = json.optLong("all")
    )

    private fun tagsFromJson(array: JSONArray?): List<LeaderboardTag> {
        if (array == null) return emptyList()
        val tags = ArrayList<LeaderboardTag>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val tag = tagFromJson(item)
            if (tag.id.isNotBlank()) tags.add(tag)
        }
        return tags
    }

    fun entryJson(
        displayName: String,
        nameUpdatedAt: Long,
        tagsUpdatedAt: Long,
        dayKey: String,
        weekKey: String,
        monthKey: String,
        updatedAt: Long,
        device: String,
        tags: List<LeaderboardTag>
    ): JSONObject {
        val array = JSONArray()
        tags.forEach { array.put(tagToJson(it)) }
        return JSONObject()
            .put("displayName", displayName.take(80))
            .put("nameUpdatedAt", nameUpdatedAt)
            .put("tagsUpdatedAt", tagsUpdatedAt)
            .put("dayKey", dayKey)
            .put("weekKey", weekKey)
            .put("monthKey", monthKey)
            .put("updatedAt", updatedAt)
            .put("device", device)
            .put("tags", array)
    }

    fun leaderboardFetch(uid: String, token: String): RemoteBoard? {
        val json = send("GET", "/leaderboard/${encode(uid)}", token = token, accept404 = true)
            ?: return null
        return RemoteBoard(
            updateTime = json.optString("updateTime"),
            displayName = json.optString("displayName"),
            nameUpdatedAt = json.optLong("nameUpdatedAt"),
            tags = tagsFromJson(json.optJSONArray("tags")),
            tagsUpdatedAt = json.optLong("tagsUpdatedAt"),
            dayKey = json.optString("dayKey"),
            weekKey = json.optString("weekKey"),
            monthKey = json.optString("monthKey"),
            updatedAt = json.optLong("updatedAt")
        )
    }

    fun leaderboardPut(
        uid: String,
        token: String,
        baseUpdateTime: String,
        entry: JSONObject
    ): PutOutcome {
        val body = JSONObject()
            .put("entry", entry)
            .put("baseUpdateTime", baseUpdateTime)
        return try {
            send("PUT", "/leaderboard/${encode(uid)}", token = token, body = body)
            PutOutcome(true, false, "")
        } catch (error: HttpError) {
            if (error.code == 409 || error.code == 412) {
                PutOutcome(false, true, "The leaderboard changed on another device")
            } else {
                PutOutcome(false, false, error.message)
            }
        }
    }

    /**
     * @return true when deleted, null when the updateTime precondition failed,
     *         false for a real error.
     */
    fun leaderboardDelete(uid: String, token: String, updateTime: String): Boolean? {
        val path = buildString {
            append("/leaderboard/")
            append(encode(uid))
            if (updateTime.isNotBlank()) {
                append("?baseUpdateTime=")
                append(encode(updateTime))
            }
        }
        return try {
            send("DELETE", path, token = token, accept404 = true)
            true
        } catch (error: HttpError) {
            if (error.code == 409 || error.code == 412) null else false
        }
    }

    fun leaderboardList(token: String): List<LeaderboardEntry> {
        val json = send("GET", "/leaderboard", token = token) ?: return emptyList()
        val array = json.optJSONArray("entries") ?: return emptyList()
        val entries = ArrayList<LeaderboardEntry>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val uid = item.optString("uid")
            val tags = tagsFromJson(item.optJSONArray("tags"))
            if (uid.isBlank() || tags.isEmpty()) continue
            entries.add(
                LeaderboardEntry(
                    uid = uid,
                    displayName = item.optString("displayName")
                        .ifBlank { "Panadoro user" },
                    tags = tags,
                    updatedAt = item.optLong("updatedAt"),
                    nameUpdatedAt = item.optLong("nameUpdatedAt"),
                    tagsUpdatedAt = item.optLong("tagsUpdatedAt"),
                    dayKey = item.optString("dayKey"),
                    weekKey = item.optString("weekKey"),
                    monthKey = item.optString("monthKey")
                )
            )
        }
        return entries
    }
}
