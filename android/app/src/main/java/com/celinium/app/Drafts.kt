package com.celinium.app

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import org.json.JSONArray

internal data class Draft(val key: String, val hash: String, val revealed: Boolean,
                          val strokes: List<Stroke> = emptyList(), val masks: List<Mask>? = null)

/** Drafts survive activity recreation and process death without overwriting a saved process image. */
internal class Drafts(root: File) {
    private val file = File(root, "editing.bin")
    private val magic = 0x43454c31
    fun write(draft: Draft?) {
        if (draft == null) { file.delete(); return }
        file.replaceWith { stream ->
            val out = DataOutputStream(stream.buffered())
            out.writeInt(magic); out.writeUTF(draft.key); out.writeUTF(draft.hash)
            out.writeBoolean(draft.revealed); out.writeBoolean(draft.masks != null)
            if (draft.masks != null) out.writeUTF(draft.masks.toArray().toString())
            else {
                out.writeInt(draft.strokes.size)
                for (stroke in draft.strokes) {
                    out.writeInt(stroke.tool.ordinal); out.writeFloat(stroke.width); out.writeInt(stroke.points.size)
                    for (point in stroke.points) {
                        out.writeFloat(point.x); out.writeFloat(point.y); out.writeFloat(point.pressure)
                    }
                }
            }
            out.flush()
        }
    }
    fun load(): Draft? {
        if (!file.isFile) return null
        return DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readInt() == magic)
            val key = input.readUTF(); val hash = input.readUTF(); val revealed = input.readBoolean()
            if (input.readBoolean()) Draft(key,hash,revealed,masks = JSONArray(input.readUTF()).readMasks())
            else {
                val count = input.readInt().also { require(it in 0..200000) }
                var total = 0L
                val strokes = List(count) {
                    val tool = Tool.entries[input.readInt()]
                    val width = input.readFloat().also { require(it.isFinite() && it >= 0) }
                    val size = input.readInt()
                    total += size; require(size >= 0 && total <= 3_000_000)
                    Stroke(tool, width, List(size) {
                        val x = input.readFloat(); val y = input.readFloat(); val p = input.readFloat()
                        require(x in 0f..1f && y in 0f..1f && p in 0f..1f)
                        Dot(x,y,p)
                    })
                }
                Draft(key,hash,revealed,strokes)
            }
        }
    }
    fun clearFor(key: String) {
        if (runCatching { load()?.key }.getOrNull() == key) file.delete()
    }
}
