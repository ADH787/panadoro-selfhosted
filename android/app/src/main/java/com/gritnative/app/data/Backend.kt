package com.gritnative.app.data

import android.content.Context
import android.content.SharedPreferences
import com.gritnative.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Selects the sync backend for the current build flavor and keeps the
 * self-hosted server settings in their own preferences file.
 *
 * The default `firebase` flavor talks to Firebase Auth + Firestore exactly as
 * before. The `selfhosted` flavor talks only to the Panadoro server in
 * `server/` at the URL the user configures here; nothing in that build ever
 * contacts Firebase.
 */
object Backend {
    const val MODE_FIREBASE = "firebase"
    const val MODE_SELF_HOSTED = "selfhosted"

    val isSelfHosted: Boolean get() = BuildConfig.BACKEND == MODE_SELF_HOSTED
    val label: String get() = if (isSelfHosted) "your server" else "Firebase"

    private const val PREFS = "panadoro_backend"
    private const val PREF_SERVER_URL = "serverUrl"
    private const val PREF_INSECURE_TLS = "allowInsecureTls"
    private const val PREF_SYNC_INTERVAL = "syncIntervalSec"

    private lateinit var prefs: SharedPreferences

    @Volatile
    private var cachedClient: OkHttpClient? = null
    @Volatile
    private var cachedClientInsecure: Boolean = false

    val defaultServerUrl: String get() = BuildConfig.DEFAULT_SERVER_URL

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** Normalizes user input into a bare base URL (no trailing slash). */
    fun normalizeUrl(input: String): String {
        var value = input.trim()
        if (value.isEmpty()) return ""
        if (!value.startsWith("http://", ignoreCase = true) &&
            !value.startsWith("https://", ignoreCase = true)
        ) {
            value = "http://$value"
        }
        return value.trimEnd('/')
    }

    var serverUrl: String
        get() {
            if (!::prefs.isInitialized) return ""
            return normalizeUrl(prefs.getString(PREF_SERVER_URL, defaultServerUrl).orEmpty())
        }
        set(value) {
            if (!::prefs.isInitialized) return
            prefs.edit().putString(PREF_SERVER_URL, normalizeUrl(value)).apply()
        }

    /** Trust self-signed/private certificates — only for a server you run. */
    var allowInsecureTls: Boolean
        get() = if (!::prefs.isInitialized) false else prefs.getBoolean(PREF_INSECURE_TLS, false)
        set(value) {
            if (!::prefs.isInitialized) return
            prefs.edit().putBoolean(PREF_INSECURE_TLS, value).apply()
            synchronized(this) {
                cachedClient = null
            }
        }

    /** Seconds between background sync checks in the self-hosted build. */
    var syncIntervalSec: Int
        get() = if (!::prefs.isInitialized) 5 else prefs.getInt(PREF_SYNC_INTERVAL, 5).coerceIn(5, 3600)
        set(value) {
            if (!::prefs.isInitialized) return
            prefs.edit().putInt(PREF_SYNC_INTERVAL, value.coerceIn(5, 3600)).apply()
        }

    fun client(): OkHttpClient {
        val insecure = allowInsecureTls
        val existing = cachedClient
        if (existing != null && cachedClientInsecure == insecure) return existing
        synchronized(this) {
            val again = cachedClient
            if (again != null && cachedClientInsecure == insecure) return again
            val built = buildClient(insecure)
            cachedClient = built
            cachedClientInsecure = insecure
            return built
        }
    }

    private fun buildClient(insecure: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .callTimeout(50, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
        if (insecure) {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
            builder.sslSocketFactory(sslContext.socketFactory, trustAll)
            builder.hostnameVerifier { _, _ -> true }
        }
        return builder.build()
    }

    data class ServerHealth(
        val ok: Boolean,
        val version: String = "",
        val allowRegistration: Boolean = true,
        val message: String = ""
    )

    /** Calls GET /api/v1/health on the configured (or supplied) server. */
    suspend fun testConnection(url: String = serverUrl): ServerHealth = withContext(Dispatchers.IO) {
        val base = normalizeUrl(url)
        if (base.isEmpty()) {
            return@withContext ServerHealth(false, message = "Enter your server URL first")
        }
        val request = Request.Builder()
            .url("$base/api/v1/health")
            .header("Accept", "application/json")
            .get()
            .build()
        try {
            client().newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ServerHealth(
                        false,
                        message = "Server answered HTTP ${response.code}"
                    )
                }
                val json = try {
                    JSONObject(body)
                } catch (_: Exception) {
                    return@withContext ServerHealth(false, message = "That address is not a Panadoro server")
                }
                if (!json.optBoolean("ok", false)) {
                    return@withContext ServerHealth(false, message = "That address is not a Panadoro server")
                }
                ServerHealth(
                    ok = true,
                    version = json.optString("version", ""),
                    allowRegistration = json.optBoolean("allowRegistration", true),
                    message = "Connected"
                )
            }
        } catch (error: Exception) {
            ServerHealth(false, message = networkMessage(error))
        }
    }

    fun networkMessage(error: Exception): String = when (error) {
        is SocketTimeoutException -> "The server did not answer in time"
        is UnknownHostException -> "Could not find that server"
        is IOException -> "Could not reach the server"
        else -> error.message?.takeIf { it.isNotBlank() } ?: "Connection failed"
    }
}
