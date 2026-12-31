package com.hienao.magicprompt

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Connection(val base: String = official, val options: Options = Options(), val secured: Boolean = false)

fun credentialFor(saved: Connection, destination: String, entered: String, existing: () -> String): String {
    if (entered.isNotBlank()) return entered.trim().also { require(it.all { c -> c.code in 33..126 }) }
    return if (saved.secured && saved.base == endpoint(destination)) existing() else ""
}

class Vault(context: Context) {
    private val file = File(context.noBackupFilesDir, "provider")
    private val alias = "MagicPrompt.v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey ?:
            KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                generateKey()
            }
    }

    fun load() = runCatching {
        val o = JSONObject(file.readText())
        Connection(endpoint(o.getString("base")), Options.read(o), o.has("sealed"))
    }.getOrDefault(Connection())

    fun save(base: String, options: Options, value: String): Connection {
        val address = endpoint(base)
        val o = options.json().put("base", address)
        if (value.isNotBlank()) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(address.toByteArray())
            val encoded = cipher.iv + cipher.doFinal(value.toByteArray())
            o.put("sealed", Base64.getEncoder().encodeToString(encoded))
        }
        file.atomic(o.toString())
        return Connection(address, options, value.isNotBlank())
    }

    fun read(address: String): String = try {
        val o = JSONObject(file.readText())
        require(o.getString("base") == address)
        val data = Base64.getDecoder().decode(o.getString("sealed"))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        cipher.updateAAD(address.toByteArray())
        String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    } catch (_: Exception) {
        throw Problem("密钥不可用，请在设置中重新填写")
    }
}
