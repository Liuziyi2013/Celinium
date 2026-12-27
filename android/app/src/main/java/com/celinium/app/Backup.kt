package com.celinium.app

import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Back up only committed library data. Folder grants, drafts and lock files belong to this device. */
internal fun Library.writeBackup(output: OutputStream) {
    ZipOutputStream(output.buffered()).use { zip ->
        fun entry(name: String, write: (OutputStream) -> Unit) {
            zip.putNextEntry(ZipEntry(name))
            write(zip)
            zip.closeEntry()
        }
        val state = snapshot.encode().toByteArray()
        entry("state.json") { it.write(state) }
        entry("state.json.bak") { it.write(state) }
        entry("config.json") { it.write(JSONObject().put("limit", settings.limit).toString().toByteArray()) }
        zip.setLevel(0)
        fun copy(file: File) {
            entry(file.relativeTo(root).invariantSeparatorsPath) { out -> file.inputStream().use { it.copyTo(out) } }
        }
        for (card in snapshot.cards.values) {
            copy(image(card.key))
            if (thumb(card.key).isFile) copy(thumb(card.key))
            if (card.ink != null) copy(process(card))
        }
    }
}

private fun ZipFile.copyEntry(name: String, target: File, maxBytes: Long) {
    val entry = getEntry(name) ?: error("备份中缺少 $name。")
    require(entry.size in 1..maxBytes) { "备份文件大小异常。" }
    getInputStream(entry).use { input ->
        target.replaceWith { out ->
            var total = 0L
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n == -1) break
                total += n
                require(total <= entry.size) { "备份文件大小异常。" }
                out.write(buffer, 0, n)
            }
            require(total == entry.size) { "备份不完整。" }
        }
    }
}

/** Select entries from the validated manifest. Never expand arbitrary paths or replace local cards. */
internal fun Library.restoreBackup(input: InputStream, today: LocalDate = LocalDate.now()): Batch {
    val archive = File.createTempFile("backup-", ".zip", root)
    val manifest = File.createTempFile("manifest-", ".json", root)
    val created = mutableListOf<File>()
    try {
        archive.outputStream().use { input.copyTo(it) }
        return ZipFile(archive).use { zip ->
            zip.copyEntry("state.json", manifest, 64L * 1024 * 1024)
            val incoming = Snapshot.parse(manifest.readText())
            val added = linkedMapOf<String, StudyCard>()
            val known = snapshot.cards.values.mapTo(hashSetOf()) { Triple(it.hash, it.width, it.height) }
            var duplicates = 0
            for (card in incoming.cards.values) {
                require(card.key.endsWith(".png") || card.key.endsWith(".jpg")) { "备份中的题图格式无效。" }
                val stem = card.key.substringBeforeLast('.')
                val ext = card.key.substringAfterLast('.')
                var key = card.key
                var suffix = 1
                while (key in snapshot.cards || key in added || image(key).exists() || thumb(key).exists() ||
                    File(root, "过程图/$key.png").exists()) key = "$stem-"+(++suffix)+".$ext"
                val original = image(key)
                created.add(original)
                zip.copyEntry("图库/"+card.key, original, 64L * 1024 * 1024)
                val picture = decodePicture(original)
                try {
                    require(picture.bitmap.width == card.width && picture.bitmap.height == card.height &&
                        picture.extension == ext) { "备份中的题图信息不匹配。" }
                    // Recompute the pixel hash locally. JPEG decoders may round colors differently.
                    if (!known.add(Triple(picture.hash, card.width, card.height))) {
                        duplicates++
                        check(original.delete())
                        created.removeAt(created.lastIndex)
                        continue
                    }
                    created.add(thumb(key))
                    picture.saveThumbnail(thumb(key))
                    val restored = card.copy(key = key, hash = picture.hash, ink = card.ink?.let { "$key.png" })
                    if (card.ink != null) {
                        val ink = process(restored)
                        created.add(ink)
                        zip.copyEntry("过程图/"+card.ink, ink, 160L * 1024 * 1024)
                        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(ink.path, info)
                        require(info.outMimeType == "image/png" && info.outWidth == card.width && info.outHeight == card.height) {
                            "备份中的过程图信息不匹配。"
                        }
                    }
                    added[key] = restored
                } finally { picture.bitmap.recycle() }
            }
            if (added.isNotEmpty()) merge(added, incoming.round?.takeIf { added.keys == incoming.cards.keys }, today)
            created.clear()
            Batch(added.size, duplicates)
        }
    } catch (e: java.util.zip.ZipException) {
        error("无法读取备份，请选择完整的 Celinium ZIP 文件。")
    } finally {
        created.forEach { it.delete() }
        manifest.delete()
        archive.delete()
    }
}
