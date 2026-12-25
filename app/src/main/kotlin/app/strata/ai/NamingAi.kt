package app.strata.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The optional online AI that suggests names, made the same way as Lede's: off until the person
 * turns it on and gives a key of their own for the company they choose. The key is kept encrypted
 * with the Android Keystore and is only ever sent to that company's address. While it is on, the
 * file's name, type, size and date, and (if allowed) the first lines of its text, go to that company.
 */
enum class AiProvider(
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val format: Format,
    val keyPage: String,
) {
    Gemini("Gemini (Google)", "https://generativelanguage.googleapis.com", "gemini-2.5-flash", Format.Gemini, "https://aistudio.google.com/apikey"),
    ChatGpt("ChatGPT (OpenAI)", "https://api.openai.com/v1", "gpt-4o-mini", Format.OpenAi, "https://platform.openai.com/api-keys"),
    Claude("Claude (Anthropic)", "https://api.anthropic.com", "claude-haiku-5-5", Format.Anthropic, "https://console.anthropic.com/settings/keys"),
    Compatible("OpenAI compatible", "", "", Format.OpenAi, "");

    enum class Format { OpenAi, Anthropic, Gemini }
}

data class AiConfig(
    val enabled: Boolean = false,
    val provider: AiProvider = AiProvider.Gemini,
    val baseUrl: String = AiProvider.Gemini.baseUrl,
    val model: String = AiProvider.Gemini.defaultModel,
    val hasKey: Boolean = false,
    /** Send the first lines of a document's text, for names that say what is in it. */
    val readContent: Boolean = true,
)

object NamingAi {
    private const val PREFS = "naming_ai"
    private lateinit var appContext: Context
    private val _config = MutableStateFlow(AiConfig())
    val config: StateFlow<AiConfig> = _config.asStateFlow()

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        _config.value = read()
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun provider(): AiProvider =
        runCatching { AiProvider.valueOf(prefs().getString("provider", null) ?: "") }.getOrDefault(AiProvider.Gemini)

    private fun read(): AiConfig {
        val p = provider()
        val prefs = prefs()
        return AiConfig(
            enabled = prefs.getBoolean("enabled", false),
            provider = p,
            baseUrl = prefs.getString("${p.name}_base", null) ?: p.baseUrl,
            model = prefs.getString("${p.name}_model", null) ?: p.defaultModel,
            hasKey = !prefs.getString("${p.name}_key", null).isNullOrEmpty(),
            readContent = prefs.getBoolean("read_content", true),
        )
    }

    private fun edit(block: android.content.SharedPreferences.Editor.(AiProvider) -> Unit) {
        val p = provider()
        prefs().edit().apply { block(p) }.apply()
        _config.value = read()
    }

    fun setEnabled(on: Boolean) = edit { putBoolean("enabled", on) }
    fun setProvider(p: AiProvider) { prefs().edit().putString("provider", p.name).apply(); _config.value = read() }
    fun setReadContent(on: Boolean) = edit { putBoolean("read_content", on) }
    fun setBaseUrl(url: String) = edit { p -> url.trim().let { if (it.isEmpty() || it == p.baseUrl) remove("${p.name}_base") else putString("${p.name}_base", it) } }
    fun setModel(model: String) = edit { p -> model.trim().let { if (it.isEmpty() || it == p.defaultModel) remove("${p.name}_model") else putString("${p.name}_model", it) } }
    fun setKey(key: String) = edit { p -> key.trim().let { if (it.isEmpty()) remove("${p.name}_key") else putString("${p.name}_key", KeyVault.encrypt(it)) } }

    private fun key(p: AiProvider): String = prefs().getString("${p.name}_key", null)?.let { KeyVault.decrypt(it) }.orEmpty()

    /** Whether suggestions can come from the online AI now. */
    fun active(): Boolean {
        if (!::appContext.isInitialized) return false
        val c = _config.value
        return c.enabled && (c.hasKey || c.provider == AiProvider.Compatible) && c.model.isNotBlank() &&
            (c.baseUrl.startsWith("https://") || c.baseUrl.startsWith("http://"))
    }

    /** The company's answer to [user], or an exception with a message that can be shown. */
    suspend fun complete(system: String, user: String): String = withContext(Dispatchers.IO) {
        val c = _config.value
        val p = c.provider
        val key = key(p)
        val base = c.baseUrl.trim().trimEnd('/')
        val model = c.model.trim().removePrefix("models/")
        val (url, body, headers) = when (p.format) {
            AiProvider.Format.OpenAi -> Triple(
                "$base/chat/completions",
                JSONObject().put("model", model).put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", system))
                        .put(JSONObject().put("role", "user").put("content", user)),
                ),
                if (key.isNotEmpty()) mapOf("Authorization" to "Bearer $key") else emptyMap(),
            )
            AiProvider.Format.Anthropic -> Triple(
                "$base/v1/messages",
                JSONObject().put("model", model).put("max_tokens", 400).put("system", system)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user))),
                mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
            )
            AiProvider.Format.Gemini -> Triple(
                "$base/v1beta/models/$model:generateContent",
                JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
                    .put("generationConfig", JSONObject().put("thinkingConfig", JSONObject().put("thinkingBudget", 0))),
                mapOf("x-goog-api-key" to key),
            )
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException(errorMessage(code, text))
            val json = JSONObject(text)
            when (p.format) {
                AiProvider.Format.OpenAi -> json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
                AiProvider.Format.Anthropic -> json.getJSONArray("content").let { parts ->
                    buildString { for (i in 0 until parts.length()) append(parts.getJSONObject(i).optString("text")) }
                }
                AiProvider.Format.Gemini -> json.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").let { parts ->
                    buildString {
                        for (i in 0 until parts.length()) parts.getJSONObject(i).let { if (!it.optBoolean("thought")) append(it.optString("text")) }
                    }
                }
            }
        } catch (e: java.net.UnknownHostException) {
            throw IllegalStateException("The service can't be reached. Check the internet connection", e)
        } catch (e: java.net.SocketTimeoutException) {
            throw IllegalStateException("The service took too long to answer. Try again soon", e)
        } catch (e: java.io.IOException) {
            throw IllegalStateException("The connection to the service broke off. Try again", e)
        } catch (e: org.json.JSONException) {
            throw IllegalStateException("The service answered with something Strata can't read. Check the address and model in AI naming", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        val said = runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: json.optString("message")
        }.getOrNull().orEmpty().take(160)
        return when (code) {
            400 -> "The service didn't accept the request" + if (said.isNotEmpty()) ": $said" else ""
            401, 403 -> "The key was refused. Check it in AI naming"
            404 -> "That model isn't offered. Check the model name in AI naming"
            429 -> "Too many requests or no credit left with the service"
            in 500..599 -> "The service is having trouble; try again soon"
            else -> "The service answered $code" + if (said.isNotEmpty()) ": $said" else ""
        }
    }
}

/** Keeps API keys encrypted with a key that never leaves the Android Keystore. */
private object KeyVault {
    private const val ALIAS = "strata_naming_ai"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.doFinal(value.toByteArray())
        return Base64.encodeToString(cipher.iv + sealed, Base64.NO_WRAP)
    }

    fun decrypt(value: String): String? = runCatching {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        }
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrNull()
}
