package com.celinium.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Page(val title: String, val icon: String) {
    HOME("首页","home"), REVIEW("复习","book"), LIBRARY("题库","cards"), STATS("统计","stats"), SETTINGS("设置","settings")
}
internal enum class MediaView(val label: String, val icon: String) {
    QUESTION("题目","photo"), PROCESS("我的过程","pen"), COMPARE("并排对比","compare")
}
internal enum class Sheet { INBOX, FOLDER, LICENSE, SYNC }
internal data class Preview(val card: StudyCard, val process: Boolean = false)
internal class Question(val title: String, val body: String, val accept: String, val action: () -> Unit)
internal class Notice(val message: String, val undo: (() -> Unit)? = null)
internal data class SyncConflict(val messages: List<String>, val token: String, val connection: SyncConnection)
private data class Undo(val key: String, val progress: Progress, val round: Round)

internal class Editor(val card: StudyCard, val masking: Boolean, val revealed: Boolean, draft: Draft? = null) {
    var tool by mutableStateOf(Tool.PEN)
    var strokes by mutableStateOf(draft?.strokes.orEmpty())
    var maskHistory by mutableStateOf(listOfNotNull(draft?.masks))
    var pointerDown by mutableStateOf(false)
    val masks get() = maskHistory.lastOrNull() ?: card.masks
    val dirty get() = strokes.isNotEmpty() || maskHistory.isNotEmpty()
    fun draft() = if (!dirty) null else Draft(card.key,card.hash,revealed,strokes,if (masking) masks else null)
}

/** Writes take turns on IO. UI changes are published only after the corresponding write succeeds. */
internal class StudyModel @JvmOverloads constructor(
    application: Application,
    val store: Library = Library(application),
    syncNamespace: String = "celinium.sync"
) : AndroidViewModel(application) {
    private val mutex = Mutex()
    private val syncCredentials = SyncCredentials(application,"$syncNamespace.auth")
    private val syncPreferences = application.getSharedPreferences("$syncNamespace.prefs",0)
    private var syncNextAt = 0L
    private var syncFailures = 0
    private var draftJob: Job? = null
    private var pending = emptyList<Uri>()
    private var pendingArchive: Pair<Uri, Boolean>? = null
    private var importCount = 0
    private var scanning = false
    var artwork by mutableStateOf<Artwork?>(null); private set
    var data by mutableStateOf(Snapshot()); private set
    var prefs by mutableStateOf(Preferences()); private set
    var today by mutableStateOf(LocalDate.now()); private set
    var ready by mutableStateOf(false); private set
    var failure by mutableStateOf<String?>(null); private set
    var page by mutableStateOf(Page.HOME); private set
    var revealed by mutableStateOf(false); private set
    var view by mutableStateOf(MediaView.QUESTION)
    var query by mutableStateOf("")
    var focusSearch by mutableStateOf(false)
    var searchFocused by mutableStateOf(false)
    var importing by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var editor by mutableStateOf<Editor?>(null); private set
    var preview by mutableStateOf<Preview?>(null)
    var zoom by mutableStateOf<Preview?>(null)
    var confirm by mutableStateOf<Question?>(null)
    var sheet by mutableStateOf<Sheet?>(null)
    var folder by mutableStateOf<String?>(null)
    var notice by mutableStateOf<Notice?>(null)
    var draftToRestore by mutableStateOf<Draft?>(null); private set
    var syncConnection by mutableStateOf<SyncConnection?>(null); private set
    var syncAuto by mutableStateOf(syncPreferences.getBoolean("auto",false)); private set
    var syncing by mutableStateOf(false); private set
    var syncError by mutableStateOf<String?>(null); private set
    var syncLastAt by mutableStateOf(syncPreferences.getLong("lastAt",0L)); private set
    var syncConflict by mutableStateOf<SyncConflict?>(null); private set
    val round get() = data.round
    val current get() = data.cards[round?.current]
    val stats by derivedStateOf { Statistics(data.cards,today) }
    val writing get() = editor?.masking == false
    val studying get() = page == Page.REVIEW && current != null && !writing
    val overlay get() = preview != null || zoom != null || confirm != null || sheet != null || editor?.masking == true || draftToRestore != null
    val canBack get() = overlay || editor != null || page != Page.HOME

    init { open() }
    fun notify(text: String, undo: (() -> Unit)? = null) { notice = Notice(text, undo) }
    private fun publish() {
        if (syncAuto && syncConnection != null && !syncing && syncConflict == null && syncFailures == 0 &&
            data.cards != store.snapshot.cards) {
            syncNextAt = minOf(syncNextAt, System.currentTimeMillis() + 3500)
        }
        data = store.snapshot
        prefs = store.settings
    }
    private fun task(lockUi: Boolean = true, block: suspend () -> Unit) {
        if (lockUi && busy) return
        if (lockUi) busy = true
        viewModelScope.launch {
            try {
                mutex.withLock {
                    try {
                        block()
                        val alert = store.alerts()
                        if (alert.isNotEmpty()) notify(alert)
                    } finally { if (ready) publish() }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) {
                if (!ready) failure = e.description() else notify(e.description())
            } finally { if (lockUi) busy = false }
        }
    }
    fun open() {
        failure = null
        task {
            val (art,draft) = withContext(Dispatchers.IO) {
                val illustrations = Artwork(getApplication())
                store.open()
                illustrations to runCatching { store.drafts.load() }.getOrNull()
            }
            val saved = withContext(Dispatchers.IO) { runCatching { syncCredentials.load() } }
            artwork = art
            publish(); ready = true
            syncConnection = saved.getOrNull()
            if (saved.isFailure) syncError = "无法读取保存的凭据，请重新连接。"
            if (syncConnection == null) syncAuto = false
            syncNextAt = if (syncConnection != null && syncAuto) System.currentTimeMillis()+4000 else Long.MAX_VALUE
            page = if (data.cards.isEmpty()) Page.HOME else Page.REVIEW
            if (draft != null && data.cards[draft.key]?.hash == draft.hash) draftToRestore = draft
            if (pending.isNotEmpty()) { val incoming = pending; pending = emptyList(); importUris(incoming) }
            pendingArchive?.let { (uri, restore) ->
                pendingArchive = null
                viewModelScope.launch { kotlinx.coroutines.yield(); archive(uri, restore) }
            }
        }
    }
    private fun resetView() { revealed = false; view = MediaView.QUESTION }
    fun go(target: Page, search: Boolean = false) {
        if (!ready || busy) return
        val move = {
            if (editor != null) discardEditor()
            page = target
            focusSearch = search
            if (notice?.undo == null) notice = null
        }
        if (editor != null) requestCloseEditor(move) else move()
    }
    fun start() {
        if (busy || editor != null) return
        task {
            val day = LocalDate.now()
            withContext(Dispatchers.IO) { store.changeRound(Round.start(store.snapshot.cards,store.settings.limit,day)) }
            today = day; page = Page.REVIEW; resetView(); notice = null
        }
    }
    fun resumeRound() { if (current != null) go(Page.REVIEW) else start() }
    fun reveal() {
        if (!studying || busy || overlay || revealed) return
        if (notice?.undo == null) notice = null
        revealed = true; view = MediaView.QUESTION
    }
    fun navigate(by: Int) {
        val r = round ?: return
        if (!studying || busy || overlay || r.queue.size < 2) return
        task { withContext(Dispatchers.IO) { store.changeRound(r.navigate(by)) }; resetView() }
    }
    fun grade(grade: Grade) {
        val card = current ?: return
        val before = round ?: return
        if (!studying || !revealed || busy || overlay) return
        val undo = Undo(card.key,card.progress,before)
        task {
            val day = LocalDate.now()
            val next = before.next(grade).copy(day = day)
            val updated = card.copy(progress = card.progress.rate(grade,day))
            withContext(Dispatchers.IO) { store.update(updated,next) }
            today = day; resetView()
            val text = when (grade) {
                Grade.AGAIN -> if (card.key in next.queue) "忘了，已放回队尾" else "已记下，下轮再练"
                Grade.GOOD -> "还行，已安排下次复习"
                Grade.EASY -> "熟了，已安排下次复习"
            }
            notify(text) { undo(undo) }
        }
    }
    private fun undo(before: Undo) {
        if (busy || editor != null) return
        val card = data.cards[before.key] ?: return
        task {
            withContext(Dispatchers.IO) { store.update(card.copy(progress = before.progress),before.round) }
            page = Page.REVIEW; revealed = true; view = MediaView.QUESTION
            notify("已撤销评分，回到这道题。")
        }
    }
    fun remove(card: StudyCard) {
        confirm = Question("删除「${card.label}」？","这张题图、缩略图、复习进度和保存的手写过程都会一起删除，之后无法恢复。","删除题图") {
            task {
                withContext(Dispatchers.IO) { store.remove(card,LocalDate.now()) }
                resetView(); preview = null; notify("已删除「${card.label}」。")
            }
        }
    }
    private suspend fun finishImport(result: Batch, inbox: Boolean) {
        if (result.empty) return
        if (result.added > 0 && store.snapshot.round == null) {
            val day = LocalDate.now()
            withContext(Dispatchers.IO) { store.changeRound(Round.start(store.snapshot.cards,store.settings.limit,day)) }
        }
        if (page == Page.HOME && data.cards.isEmpty() && result.added > 0) page = Page.REVIEW
        if (notice?.undo == null || result.errors.isNotEmpty()) notify((if (inbox) "收件箱 · " else "") + result.summary())
    }
    fun importUris(uris: List<Uri>, sample: Boolean = false, done: () -> Unit = {}) {
        if (!ready) { pending = pending + uris; done(); return }
        if (uris.isEmpty() && !sample) { done(); return }
        importCount++
        importing = true
        task(false) {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (sample) store.importUri(null) else uris.fold(Batch()) { batch, uri -> batch + store.importUri(uri) }
                }
                finishImport(result,false)
            } finally {
                importCount--
                importing = importCount > 0
                done()
            }
        }
    }
    fun tick(day: LocalDate = LocalDate.now()) {
        if (!ready) return
        autoSyncTick()
        if (busy || importing || scanning) return
        if (day != today) {
            task {
                if (current == null && editor == null) {
                    withContext(Dispatchers.IO) { store.changeRound(Round.start(store.snapshot.cards,store.settings.limit,day)) }
                    resetView()
                }
                today = day
            }
        } else if (prefs.inbox != null && !mutex.isLocked) {
            scanning = true
            task(false) {
                try { finishImport(withContext(Dispatchers.IO) { store.inbox.scan(day) },true) }
                finally { scanning = false }
            }
        }
    }
    fun configure(change: (Preferences) -> Preferences) {
        task(false) { withContext(Dispatchers.IO) { store.configure(change(store.settings)) } }
    }

    private fun syncSummary(report: JSONObject): String {
        val up=report.optInt("uploaded"); val down=report.optInt("downloaded"); val removed=report.optInt("removed")
        val parts=mutableListOf<String>()
        if(up>0) parts.add("上传 "+up+" 项"); if(down>0) parts.add("接收 "+down+" 项"); if(removed>0) parts.add("移除 "+removed+" 项")
        if(parts.isEmpty()) return if(report.optBoolean("created")) "已创建同步题库，双端一致。" else "已是最新，没有需要传输的修改。"
        return "同步完成：" + parts.joinToString("，") + "。"
    }
    private val syncWouldInterrupt get() = busy || importing || editor != null || draftToRestore != null ||
        preview != null || zoom != null || confirm != null

    private fun autoSyncTick() {
        val conn = syncConnection ?: return
        if (!syncAuto || syncing || syncWouldInterrupt || scanning || mutex.isLocked || syncConflict != null) return
        if (System.currentTimeMillis() >= syncNextAt) launchSync(conn, automatic = true)
    }
    fun connectSync(connection: SyncConnection) {
        if (syncing || syncWouldInterrupt) { notify("请先完成当前操作，再连接同步。") ; return }
        val saved = syncConnection
        val pinned = saved?.takeIf { it.address == connection.address }?.library.orEmpty()
        launchSync(connection.copy(library = pinned))
    }
    fun runSync() {
        val conn = syncConnection ?: return
        if (syncWouldInterrupt) { notify("请先完成当前操作，再同步。") ; return }
        launchSync(conn)
    }
    fun resolveSync(keepLocal: Boolean) {
        val pending = syncConflict ?: return
        if (syncing || syncWouldInterrupt) return
        launchSync(pending.connection, if (keepLocal) "local" else "remote", pending.token)
    }
    fun dismissSyncConflict() {
        syncConflict = null
        syncError = null
        setAutoSync(false)
        notify("已暂缓处理，自动同步已关闭。可稍后手动同步。")
    }
    fun setAutoSync(enabled: Boolean) {
        if (enabled && syncConnection == null) { notify("请先连接同步服务器。") ; return }
        syncAuto = enabled
        syncPreferences.edit().putBoolean("auto",enabled).apply()
        syncFailures = 0
        syncNextAt = if (enabled) System.currentTimeMillis() + 2500 else Long.MAX_VALUE
    }
    fun disconnectSync() {
        if (syncing) { notify("正在同步，请稍等。") ; return }
        setAutoSync(false)
        task {
            withContext(Dispatchers.IO) { syncCredentials.clear() }
            syncConflict = null
            syncError = null
            syncLastAt = 0L
            syncPreferences.edit().remove("lastAt").apply()
            syncConnection = null
            notify("已断开同步，本机题库仍然保留。")
        }
    }
    private fun launchSync(conn: SyncConnection, resolution: String = "", token: String = "", automatic: Boolean = false) {
        if (!ready || syncing) return
        syncing = true
        syncError = null
        viewModelScope.launch {
            val temp = File(getApplication<Application>().cacheDir,"sync-" + UUID.randomUUID())
            try {
                val options = JSONObject().put("resolution",resolution).put("token",token).put("library",conn.library)
                val plan = withContext(Dispatchers.IO) {
                    check(temp.mkdirs()) { "无法准备同步临时目录，请检查剩余空间。" }
                    val raw = SyncNative.nativePrepare(store.root.absolutePath,temp.absolutePath,conn.coreJson().toString(),options.toString())
                    val envelope = JSONObject(raw)
                    check(envelope.optBoolean("ok")) { envelope.optString("error","同步没有完成。") }
                    envelope.getJSONObject("data")
                }
                val report = plan.getJSONObject("report")
                val conflicts = report.getJSONArray("conflicts")
                val updated = conn.copy(library = report.getString("library"))
                if (conflicts.length() > 0) {
                    val messages = List(conflicts.length()) { conflicts.getString(it) }
                    syncConflict = SyncConflict(messages,report.getString("token"),updated)
                    syncNextAt = Long.MAX_VALUE
                    notify("同步发现 " + messages.size + " 个冲突，请在同步设置中选择保留哪份。")
                    return@launch
                }
                val changed = report.optInt("downloaded") > 0 || report.optInt("removed") > 0
                mutex.withLock {
                    if (syncWouldInterrupt) {
                        syncNextAt = System.currentTimeMillis()+2500
                        if (!automatic) notify("当前操作结束后，请再同步一次。")
                        return@launch
                    }
                    // Lock only the local commit, never an entire network transaction.
                    val saveConnection = updated != syncConnection
                    busy = changed
                    try {
                        val alert = withContext(Dispatchers.IO) {
                            store.applySync(plan,temp)
                            if (saveConnection) syncCredentials.save(updated)
                            store.alerts()
                        }
                        syncConnection = updated
                        syncConflict = null
                        if (changed) {
                            resetView()
                            if (page == Page.HOME && data.cards.isEmpty() && store.snapshot.cards.isNotEmpty()) page = Page.REVIEW
                        }
                        syncLastAt = System.currentTimeMillis()
                        syncFailures = 0
                        syncNextAt = syncLastAt + 30000
                        syncPreferences.edit().putLong("lastAt",syncLastAt).apply()
                        if (!automatic || changed || alert.isNotEmpty()) {
                            notify(syncSummary(report) + if (alert.isNotEmpty()) " $alert" else "")
                        }
                    } finally {
                        publish()
                        if (changed) busy = false
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) {
                val reason = e.message?.take(220) ?: e.description()
                syncError = reason
                syncFailures++
                val wait = if (reason.contains("同步期间题库有变化")) 2500L else minOf(300_000L,5000L shl minOf(syncFailures-1,6))
                syncNextAt = System.currentTimeMillis()+wait
                if (!automatic || syncFailures == 1) notify((if (automatic) "自动同步暂时失败。" else "同步没有完成。") + reason)
            } finally {
                syncing = false
                withContext(NonCancellable + Dispatchers.IO) { runCatching { temp.deleteRecursively() } }
            }
        }
    }
    /** Serialize local file transfers with edits, inbox polling and grading. */
    fun transfer(operation: (Library) -> String) {
        if (!ready || busy || editor != null) return
        task { notify(withContext(Dispatchers.IO) { operation(store) }) }
    }
    fun archive(uri: Uri, restore: Boolean) {
        if (uri.scheme != "content") return
        if (!ready) { pendingArchive = uri to restore; return }
        if (editor != null) return
        task {
            val resolver = getApplication<Application>().contentResolver
            val message = withContext(Dispatchers.IO) {
                if (restore) {
                    val result = resolver.openInputStream(uri)?.use { store.restoreBackup(it) }
                        ?: error("无法读取所选备份。")
                    result.summary()
                } else {
                    val out = resolver.openOutputStream(uri, "wt") ?: error("无法写入所选文件。")
                    out.use { store.writeBackup(it) }
                    "已导出 "+store.snapshot.cards.size+" 张题图和复习记录。"
                }
            }
            sheet = null
            notify(message)
        }
    }
    fun setInbox(uri: Uri?, move: Boolean = false) {
        val resolver = getApplication<Application>().contentResolver
        val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        task {
            val old = prefs.inbox
            withContext(Dispatchers.IO) {
                if (uri != null) {
                    try { resolver.takePersistableUriPermission(uri,access) }
                    catch (e: SecurityException) { resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                store.configure(store.settings.copy(inbox = uri?.toString(),moveAfterImport = move))
                if (old != uri?.toString()) {
                    store.inbox.disconnect()
                    if (old != null) runCatching { resolver.releasePersistableUriPermission(Uri.parse(old),access) }
                }
            }
            sheet = null; notify(if (uri == null) "已停止收件箱自动导入。" else "收件箱已连接，应用打开时自动收录。")
        }
    }
    fun edit(masking: Boolean) {
        val card = current ?: return
        if (busy || editor != null) return
        editor = Editor(card,masking,revealed); notice = null
    }
    fun recover(restore: Boolean) {
        val draft = draftToRestore ?: return
        val card = data.cards[draft.key] ?: return
        if (!restore) { draftToRestore = null; persist(null,true); return }
        task {
            val r = round
            val index = r?.queue?.indexOf(card.key) ?: -1
            val target = if (r != null && index >= 0) r.copy(index=index) else Round(listOf(card.key), today)
            withContext(Dispatchers.IO) { store.changeRound(target) }
            page = Page.REVIEW; revealed = draft.revealed
            editor = Editor(card,draft.masks != null,revealed,draft); draftToRestore = null
        }
    }
    private fun persist(draft: Draft?, immediate: Boolean = false) {
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            if (!immediate) delay(160)
            try { mutex.withLock { withContext(Dispatchers.IO) { store.drafts.write(draft) } } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notify("草稿暂时无法保存，请先保存本次编辑。") }
        }
    }
    fun checkpoint() { editor?.let { if (!busy) persist(it.draft(),true) } }
    fun stroke(value: Stroke) {
        val edit = editor ?: return
        if (busy || edit.masking) return
        edit.strokes = edit.strokes + value; persist(edit.draft())
    }
    fun changeMasks(list: List<Mask>) {
        val edit = editor ?: return
        if (busy || !edit.masking) return
        if (list.size > 64) { notify("最多遮挡 64 个区域"); return }
        if (list == edit.masks) return
        edit.maskHistory = edit.maskHistory + listOf(list); persist(edit.draft())
    }
    fun undoEdit() {
        val edit = editor ?: return
        if (busy || edit.pointerDown) return
        if (edit.masking) edit.maskHistory = edit.maskHistory.dropLast(1) else edit.strokes = edit.strokes.dropLast(1)
        persist(edit.draft())
    }
    fun clearEdit() {
        val edit = editor ?: return
        if (busy || edit.pointerDown) return
        if (edit.masking) changeMasks(emptyList()) else stroke(Stroke(Tool.CLEAR,0f,emptyList()))
    }
    fun saveEdit() {
        val edit = editor ?: return
        if (busy || edit.pointerDown) return
        if (!edit.masking && !edit.dirty) { notify("先在题图上写下过程，再保存。"); return }
        draftJob?.cancel()
        task {
            val masks = edit.masks
            withContext(Dispatchers.IO) {
                if (edit.masking) store.update(edit.card.copy(masks=masks)) else store.saveProcess(edit.card,edit.strokes)
                store.drafts.write(null)
            }
            editor = null; page = Page.REVIEW; revealed = !edit.masking
            view = if (edit.masking) MediaView.QUESTION else MediaView.PROCESS
            notify(when {
                !edit.masking -> "过程已保存，正在查看「我的过程」。"
                masks.isEmpty() -> "已恢复整张模糊。"
                else -> "已保存 ${masks.size} 块局部遮挡，下次出题会遮在这里。"
            })
        }
    }
    private fun discardEditor() { editor = null; persist(null,true) }
    fun requestCloseEditor(leave: () -> Unit = { discardEditor() }) {
        val edit = editor ?: return
        if (busy) return
        if (!edit.dirty && !edit.pointerDown) { leave(); return }
        confirm = if (edit.masking) Question("放弃遮挡修改？","刚才调整的遮挡还没有保存。","放弃修改",leave)
            else Question("放弃这次书写？","这次的笔迹还没有保存，离开后会丢失。","放弃书写",leave)
    }
    fun back() {
        when {
            confirm != null -> confirm = null
            zoom != null -> zoom = null
            preview != null -> preview = null
            folder != null -> folder = null
            sheet != null -> if (!busy) sheet = null
            draftToRestore != null -> recover(true)
            editor != null -> requestCloseEditor()
            page != Page.HOME -> go(Page.HOME)
        }
    }
    override fun onCleared() {
        store.close()
        super.onCleared()
    }
}
