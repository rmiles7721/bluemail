package io.github.rmiles7721.bluemail.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class FtpSecurity(val label: String) { NONE("FTP"), EXPLICIT("FTPS"), IMPLICIT("Implicit TLS") }

data class BbsProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val host: String = "",
    val port: Int = 21,
    val username: String = "",
    val password: String = "",
    val security: FtpSecurity = FtpSecurity.NONE,
    val passive: Boolean = true,
    val remoteDir: String = "",
    /** Packet to fetch; may contain * and ? wildcards. */
    val downloadName: String = "*.qwk",
    /** Reply packet name; blank means the name the packet asks for (e.g. MYBBS.REP). */
    val uploadName: String = "",
    /** Background sync on/off and its interval in minutes (WorkManager minimum is 15). */
    val autoSync: Boolean = false,
    val autoSyncMinutes: Int = 60,
    /** Post a notification when a sync brings new mail. */
    val notifyNewMail: Boolean = true,
    /** Optional folder on the phone (a SAF tree URI) that gets a copy of every downloaded packet. */
    val saveFolderUri: String = "",
    /** Nodelists to fetch from the BBS's FTP, one per line: "folder/FILE.Z*". */
    val nodelists: String = "",
    /** Days to keep read messages; null uses the global setting. */
    val keepDays: Int? = null,
)

/** AES-GCM with a key that never leaves the Android Keystore. */
internal object SecretBox {
    private const val ALIAS = "bluemail_profiles"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun seal(plain: String): String {
        if (plain.isEmpty()) return ""
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ct = c.doFinal(plain.toByteArray())
        return Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)
    }

    fun open(sealed: String): String {
        if (sealed.isEmpty()) return ""
        return try {
            val all = Base64.decode(sealed, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all.copyOfRange(0, 12)))
            String(c.doFinal(all.copyOfRange(12, all.size)))
        } catch (_: Exception) {
            "" // key lost (e.g. restored to another device): user re-enters the password
        }
    }
}

class ProfileStore(context: Context) {
    private val file = File(context.filesDir, "profiles.json")

    @Synchronized
    fun load(): List<BbsProfile> {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BbsProfile(
                id = o.getString("id"),
                name = o.optString("name"),
                host = o.optString("host"),
                port = o.optInt("port", 21),
                username = o.optString("username"),
                password = SecretBox.open(o.optString("password")),
                security = runCatching { FtpSecurity.valueOf(o.optString("security")) }.getOrDefault(FtpSecurity.NONE),
                passive = o.optBoolean("passive", true),
                remoteDir = o.optString("remoteDir"),
                downloadName = o.optString("downloadName", "*.qwk"),
                uploadName = o.optString("uploadName"),
                autoSync = o.optBoolean("autoSync", false),
                autoSyncMinutes = o.optInt("autoSyncMinutes", 60),
                notifyNewMail = o.optBoolean("notifyNewMail", true),
                saveFolderUri = o.optString("saveFolderUri"),
                nodelists = o.optString("nodelists"),
                keepDays = if (o.has("keepDays")) o.getInt("keepDays") else null,
            )
        }
    }

    @Synchronized
    fun save(profiles: List<BbsProfile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id).put("name", p.name).put("host", p.host).put("port", p.port)
                    .put("username", p.username).put("password", SecretBox.seal(p.password))
                    .put("security", p.security.name).put("passive", p.passive)
                    .put("remoteDir", p.remoteDir).put("downloadName", p.downloadName)
                    .put("uploadName", p.uploadName)
                    .put("autoSync", p.autoSync).put("autoSyncMinutes", p.autoSyncMinutes)
                    .put("notifyNewMail", p.notifyNewMail)
                    .put("saveFolderUri", p.saveFolderUri)
                    .put("nodelists", p.nodelists)
                    .apply { p.keepDays?.let { put("keepDays", it) } }
            )
        }
        val tmp = File(file.parentFile, "profiles.json.tmp")
        tmp.writeText(arr.toString(2))
        tmp.renameTo(file)
    }
}
