package com.celinium.app

import android.content.Context
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class SyncConnection(
    val address: String = "",
    val username: String = "",
    val password: String = "",
    val allowPlain: Boolean = false,
    val library: String = ""
) {
    fun coreJson() = JSONObject().put("address",address).put("username",username)
        .put("password",password).put("allowPlain",allowPlain)
}

internal object SyncNative {
    init {
        System.loadLibrary("celinium_sync")
    }
    external fun nativePrepare(root: String, temp: String, connection: String, options: String): String
}

/** Server passwords are sealed with a non-exportable Android Keystore key. */
internal class SyncCredentials(context: Context, name: String = "celinium.sync.auth") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val alias = "$name.connection"
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }
    fun save(value: SyncConnection) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val data = cipher.doFinal(JSONObject().put("address",value.address).put("username",value.username)
            .put("password",value.password).put("allowPlain",value.allowPlain).put("library",value.library)
            .toString().toByteArray(Charsets.UTF_8))
        if (!prefs.edit().putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP))
            .putString("data",Base64.encodeToString(data,Base64.NO_WRAP)).commit()) error("无法保存同步连接。")
    }
    fun load(): SyncConnection? {
        val iv = prefs.getString("iv", null) ?: return null
        val data = prefs.getString("data", null) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
        val obj = JSONObject(String(cipher.doFinal(Base64.decode(data,Base64.NO_WRAP)),Charsets.UTF_8))
        // Never display or automatically retry an obsolete connection after an upgrade.
        val address = obj.optString("address")
        when (address.trim().substringBefore("://", "").lowercase(Locale.ROOT)) {
            "https", "http", "smb" -> Unit
            else -> return null
        }
        return SyncConnection(address,obj.optString("username"),obj.optString("password"),
            obj.optBoolean("allowPlain"),obj.optString("library"))
    }
    fun clear() {
        check(prefs.edit().clear().commit()) { "无法移除本机同步凭据。" }
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias) }
    }
}

private fun String.sha256File(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    File(this).inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer,0,n) }
    }
    return digest.digest().joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }
}

private fun JSONObject.syncProgress(): Progress {
    val grade = if (isNull("lastGrade")) null else Grade.valueOf(getString("lastGrade").uppercase(Locale.ROOT))
    val last = if (isNull("last")) null else LocalDate.parse(getString("last"))
    return Progress(LocalDate.parse(getString("due")), getInt("interval"), getDouble("ease"),
        getInt("reps"), getInt("lapses"), last, grade)
}

private fun JSONObject.syncMasks(): List<Mask> {
    val masks = getJSONArray("masks")
    require(masks.length() <= 64) { "同步遮挡数据异常。" }
    return List(masks.length()) { i ->
        val m = masks.getJSONArray(i)
        Mask(m.getDouble(0).toFloat(), m.getDouble(1).toFloat(), m.getDouble(2).toFloat(), m.getDouble(3).toFloat())
    }
}

private fun validateProcess(file: File, width: Int, height: Int) {
    val message = "服务器过程图与题目不符，已停止同步。"
    require(file.length() in 1..160L * 1024 * 1024) { message }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    require(options.outMimeType == "image/png" && options.outWidth == width && options.outHeight == height) { message }
    options.inJustDecodeBounds = false
    // Bound the temporary bitmap on small watches. The file itself is copied intact.
    options.inSampleSize = 1
    while (maxOf(width, height) / options.inSampleSize > 2048) options.inSampleSize *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, options) ?: error(message)
    bitmap.recycle()
}

/** Each successful installation has an undo operation until state.json commits. */
private class MediaTransaction(private val root: File) {
    private val installed = mutableListOf<Pair<File, File?>>()

    fun install(target: File, replace: Boolean = false, write: () -> Unit) {
        val backup = if (replace && target.isFile) {
            val temp = File.createTempFile(".sync-prior-", ".tmp", root)
            try { target.copyTo(temp, overwrite = true) } catch (t: Throwable) { temp.delete(); throw t }
        } else {
            check(target.createNewFile()) { "题目名称发生冲突，请重新同步。" }
            null
        }
        installed.add(target to backup)
        write()
        Bitmaps.invalidate(target)
    }

    fun copy(target: File, source: File, replace: Boolean = false) = install(target, replace) {
        target.replaceWith { out -> source.inputStream().use { it.copyTo(out) } }
    }

    fun commit() {
        installed.forEach { it.second?.delete() }
        installed.clear()
    }

    fun rollback() {
        for ((target, previous) in installed.asReversed()) {
            // If restoration fails, keep the backup on disk for recovery.
            if (previous == null) target.delete() else previous.renameTo(target)
            Bitmaps.invalidate(target)
        }
        installed.clear()
    }
}

/** Apply under the model's IO mutex, after the native core has verified every downloaded digest. */
internal fun Library.applySync(plan: JSONObject, temp: File): JSONObject {
    val report = plan.getJSONObject("report")
    check(report.getJSONArray("conflicts").length() == 0) { "请先选择需要保留的修改。" }
    require(plan.getString("expected") == state.path.sha256File()) { "同步期间题库有变化，请再同步一次。" }
    val changes = plan.getJSONArray("changes")
    val removals = plan.getJSONArray("remove")
    if (changes.length() > 0 || removals.length() > 0) applyCards(changes, removals, temp)
    plan.optJSONObject("cursor")?.let { cursor ->
        File(root,"sync.json").replaceWith { out -> out.write(cursor.toString().toByteArray(Charsets.UTF_8)) }
    }
    return report
}

private fun Library.applyCards(changes: JSONArray, removals: JSONArray, temp: File) {
    val next = LinkedHashMap(snapshot.cards)
    val media = MediaTransaction(root)
    val cleanup = mutableSetOf<File>()
    try {
        for (i in 0 until changes.length()) {
            val change = changes.getJSONObject(i)
            val name = change.getString("name")
            require(safeFile(name) && (name.endsWith(".png") || name.endsWith(".jpg"))) { "同步题图名称无效。" }
            val oldKey = if (change.isNull("key")) null else change.getString("key")
            val old = next[name]
            check(oldKey == old?.key) { "本机题目发生变化，请重新同步。" }
            val progress = change.syncProgress()
            val card = old ?: run {
                val file = File(temp,change.getString("photo"))
                val picture = decodePicture(file)
                try {
                    val width = picture.bitmap.width
                    val height = picture.bitmap.height
                    require(width == change.getInt("width") && height == change.getInt("height") &&
                        picture.extension == name.substringAfterLast('.')) { "服务器题图与记录不符，已停止同步。" }
                    media.copy(image(name), file)
                    media.install(thumb(name)) { picture.saveThumbnail(thumb(name)) }
                    StudyCard(name, picture.hash, width, height, progress)
                } finally { picture.bitmap.recycle() }
            }
            var ink = card.ink
            var revision = card.revision
            if (change.getBoolean("replaceInk")) {
                val downloaded = if (change.isNull("ink")) null else File(temp,change.getString("ink"))
                val newInk = downloaded?.let { "$name.png" }
                if (downloaded != null) {
                    validateProcess(downloaded,card.width,card.height)
                    media.copy(File(root,"过程图/$newInk"), downloaded, ink == newInk)
                }
                if (ink != null && ink != newInk) cleanup.add(process(card))
                ink = newInk
                revision++
            }
            next[name] = card.copy(progress = progress, masks = change.syncMasks(), subject = change.optString("subject"),
                ink = ink, revision = revision)
        }
        for (i in 0 until removals.length()) {
            val name = removals.getString(i)
            val card = next.remove(name) ?: error("待移除的题目不存在，请重新同步。")
            cleanup.add(image(name))
            cleanup.add(thumb(name))
            if (card.ink != null) cleanup.add(process(card))
        }
        val today = LocalDate.now()
        val round = snapshot.round?.let { current ->
            // A peer may already have reviewed a question in this device's queue.
            val queue = current.queue.filter { key -> next[key]?.progress?.due?.let { it <= today } == true }
            val done = current.done.filter(next::containsKey)
            if (queue.isEmpty() && done.isEmpty()) null else current.copy(
                queue = queue, done = done, index = queue.indexOf(current.current).coerceAtLeast(0),
                repeats = current.repeats.filterKeys { it in queue })
        } ?: Round.start(next,settings.limit,today)
        save(Snapshot(next,round))
        media.commit()
    } catch (t: Throwable) {
        media.rollback()
        throw t
    }
    for (path in cleanup) {
        Bitmaps.invalidate(path)
        if (path.exists() && !path.delete()) warn("已同步，部分旧文件暂时无法清理。")
    }
}
