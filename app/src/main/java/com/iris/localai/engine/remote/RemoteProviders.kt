package com.iris.localai.engine.remote

import android.content.Context
import com.iris.localai.data.LocalModel
import com.iris.localai.data.ModelFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 3.3.6：一个外部模型供应商（OpenAI 兼容）。密钥不在这里，见 [RemoteKeys]。 */
@Serializable
data class RemoteProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val models: List<String> = emptyList(),
)

/** 供应商列表（普通偏好）+ 密钥（Android Keystore AES-GCM 加密）。应用不参与备份（allowBackup=false）。 */
class RemoteProviders private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("iris_remote", Context.MODE_PRIVATE)
    private val keys = RemoteKeys(context)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _providers = MutableStateFlow(load())
    val providers: StateFlow<List<RemoteProvider>> = _providers.asStateFlow()
    private val _models = MutableStateFlow(toModels(_providers.value))
    /** 模型切换处用的条目（每个供应商的每个模型一条）。 */
    val models: StateFlow<List<LocalModel>> = _models.asStateFlow()

    private fun load(): List<RemoteProvider> = runCatching {
        json.decodeFromString(ListSerializer(RemoteProvider.serializer()), prefs.getString("providers", null) ?: "[]")
    }.getOrDefault(emptyList())

    private fun save(list: List<RemoteProvider>) {
        prefs.edit().putString("providers", json.encodeToString(ListSerializer(RemoteProvider.serializer()), list)).apply()
        _providers.value = list
        _models.value = toModels(list)
    }

    fun get(id: String): RemoteProvider? = _providers.value.firstOrNull { it.id == id }
    fun key(id: String): String = keys.get(id)

    /** [key] = null → 不改密钥。 */
    @Synchronized
    fun upsert(p: RemoteProvider, key: String?) {
        val list = _providers.value
        save(if (list.any { it.id == p.id }) list.map { if (it.id == p.id) p else it } else list + p)
        if (key != null) keys.put(p.id, key.trim())
    }

    @Synchronized
    fun delete(id: String) {
        save(_providers.value.filterNot { it.id == id })
        keys.remove(id)
    }

    fun find(fileName: String?): LocalModel? = fileName?.let { f -> _models.value.firstOrNull { it.fileName == f } }

    companion object {
        @Volatile private var instance: RemoteProviders? = null
        fun get(context: Context): RemoteProviders =
            instance ?: synchronized(this) { instance ?: RemoteProviders(context.applicationContext).also { instance = it } }

        fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(10)

        fun toModels(list: List<RemoteProvider>): List<LocalModel> = list.flatMap { p ->
            p.models.map { m ->
                val f = RemoteIds.fileName(p.id, m)
                LocalModel(f, RemoteIds.PATH_PREFIX + f.removePrefix(RemoteIds.PREFIX), 0L, ModelFormat.REMOTE, alias = m)
            }
        }
    }
}

/** API Key：AES-GCM，密钥在 Android Keystore 里不可导出。 */
class RemoteKeys(context: Context) {
    private val prefs = context.getSharedPreferences("iris_remote_keys", Context.MODE_PRIVATE)

    fun get(id: String): String = prefs.getString(id, null)?.let { runCatching { decrypt(it) }.getOrNull() }.orEmpty()

    fun put(id: String, key: String) {
        if (key.isBlank()) prefs.edit().remove(id).apply()
        else prefs.edit().putString(id, encrypt(key)).apply()
    }

    fun remove(id: String) = prefs.edit().remove(id).apply()

    private fun secret(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? java.security.KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, secret())
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(out, android.util.Base64.NO_WRAP)
    }

    private fun decrypt(enc: String): String {
        val raw = android.util.Base64.decode(enc, android.util.Base64.NO_WRAP)
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.DECRYPT_MODE, secret(), javax.crypto.spec.GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        return String(c.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
    }

    private companion object { const val ALIAS = "iridis_remote_keys" }
}
