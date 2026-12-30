package com.dot.gallery.cloud.tele2drive

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.Locale

@Serializable
data class Tele2DriveChatRef(
    val type: String = "channel", // "channel" | "chat" | "user" | "self"
    val id: String = "",
    val hash: String? = null
)

@Serializable
data class Tele2DrivePart(
    val msgId: Long,
    val size: Long,
    val chat: Tele2DriveChatRef? = null,
    val cx: String? = null,       // AES-256-CTR IV (Base64) when encrypted
    val thumb: String? = null,
    val dono: Boolean? = null
)

@Serializable
data class Tele2DriveNode(
    val path: String,
    val type: String, // "dir" | "file"
    val size: Long = 0L,
    val parts: List<Tele2DrivePart> = emptyList(),
    val mtime: Long = System.currentTimeMillis(),
    val ctime: Long = System.currentTimeMillis()
)

@Serializable
data class Tele2DriveFolderChannelEntry(
    val path: String,
    val title: String,
    val ref: Tele2DriveChatRef,
    val lastId: Long = 0L,
    val at: Long = System.currentTimeMillis(),
    val off: Boolean = false
)

@Serializable
data class Tele2DriveSyncChatEntry(
    val key: String = "",
    val title: String = "",
    val ref: Tele2DriveChatRef? = null,
    val on: Boolean = false,
    val lastId: Long = 0L,
    val at: Long = 0L,
    val sinc: Long = 0L
)

@Serializable
data class Tele2DriveSyncMeta(
    val chats: Map<String, Tele2DriveSyncChatEntry> = emptyMap()
)

@Serializable
data class Tele2DriveMeta(
    val tombstones: Map<String, Long> = emptyMap(),
    val pastas: Map<String, Tele2DriveFolderChannelEntry> = emptyMap(),
    val cifra: Tele2DriveVault? = null,
    val sync: Tele2DriveSyncMeta = Tele2DriveSyncMeta(),
    val unknownExtras: Map<String, JsonObject>? = null
)

@Serializable
data class Tele2DriveIndexDocument(
    val app: String = "xerife-teledisco",
    val version: Int = 1,
    val rev: Int = 0,
    val savedAt: Long = System.currentTimeMillis(),
    val nodes: List<Tele2DriveNode> = emptyList(),
    val meta: Tele2DriveMeta = Tele2DriveMeta()
)

/**
 * Local & remote `teledisco-indice.json` manager preserving 100% compatibility with Windows/Linux/macOS
 * `Tele2Drive-main` (paths, folder channels `meta.pastas`, tombstones, AES-256-CTR vault `meta.cifra`,
 * and three-way index merge with stale rollback protection).
 *
 * Non-media files in `indice.json` are preserved intact across saves so desktop files are never lost,
 * while Galaxy's UI layer filters strictly to media files + folders.
 */
class Tele2DriveIndexStore(private val localDir: File) {

    private val indexFile = File(localDir, "indice.json")
    private val baseFile = File(localDir, "indice.base.json")
    private val stateFile = File(localDir, "indice.state.txt")

    private val nodes = LinkedHashMap<String, Tele2DriveNode>()
    private val children = LinkedHashMap<String, LinkedHashSet<String>>()

    @Volatile
    var rev: Int = 0
        private set

    @Volatile
    var meta: Tele2DriveMeta = Tele2DriveMeta()
        private set

    @Volatile
    var lastRemoteMsgId: Long = 0L

    @Volatile
    var dirty: Boolean = false
        private set

    init {
        localDir.mkdirs()
        reset()
        loadLocal()
    }

    @Synchronized
    fun reset() {
        nodes.clear()
        children.clear()
        meta = Tele2DriveMeta()
        rev = 0
        val now = System.currentTimeMillis()
        nodes["/"] = Tele2DriveNode(path = "/", type = "dir", mtime = now, ctime = now)
        children["/"] = LinkedHashSet()
    }

    @Synchronized
    fun loadLocal(): Boolean {
        return try {
            if (!indexFile.isFile) return false
            val doc = json.decodeFromString<Tele2DriveIndexDocument>(indexFile.readText())
            fromDocument(doc)
            if (stateFile.isFile) {
                lastRemoteMsgId = stateFile.readText().trim().toLongOrNull() ?: 0L
            }
            dirty = false
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun loadBaseDocument(): Tele2DriveIndexDocument? {
        return try {
            if (!baseFile.isFile) null
            else json.decodeFromString<Tele2DriveIndexDocument>(baseFile.readText())
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun fromDocument(doc: Tele2DriveIndexDocument) {
        reset()
        rev = doc.rev
        meta = doc.meta
        doc.nodes.sortedBy { it.path.length }.forEach { node ->
            if (node.path != "/") insertUnlocked(node)
        }
    }

    @Synchronized
    fun toDocument(): Tele2DriveIndexDocument = Tele2DriveIndexDocument(
        app = "xerife-teledisco",
        version = 1,
        rev = rev,
        savedAt = System.currentTimeMillis(),
        nodes = nodes.values.toList(),
        meta = meta
    )

    @Synchronized
    fun saveLocalNow(saveAsBaseToo: Boolean = false) {
        localDir.mkdirs()
        val serialized = json.encodeToString(toDocument())
        val tmp = File(localDir, "indice.json.tmp")
        tmp.writeText(serialized)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(serialized)
            tmp.delete()
        }
        if (saveAsBaseToo) {
            val baseTmp = File(localDir, "indice.base.json.tmp")
            baseTmp.writeText(serialized)
            if (!baseTmp.renameTo(baseFile)) {
                baseFile.writeText(serialized)
                baseTmp.delete()
            }
            stateFile.writeText(lastRemoteMsgId.toString())
            dirty = false
        }
    }

    @Synchronized
    fun get(path: String): Tele2DriveNode? = nodes[keyOf(path)]

    @Synchronized
    fun list(folderPath: String): List<Tele2DriveNode> {
        val keys = children[keyOf(folderPath)] ?: return emptyList()
        return keys.mapNotNull { nodes[it] }
    }

    @Synchronized
    fun allNodes(): List<Tele2DriveNode> = nodes.values.toList()

    @Synchronized
    fun mkdirp(path: String, silent: Boolean = false): Tele2DriveNode {
        val n = norm(path)
        if (n == "/") return nodes["/"]!!
        val existing = get(n)
        if (existing != null) {
            if (existing.type != "dir") throw IllegalStateException("A file with name $n already exists")
            return existing
        }
        mkdirp(parentOf(n), silent = true)
        val now = System.currentTimeMillis()
        val node = Tele2DriveNode(path = n, type = "dir", mtime = now, ctime = now)
        insertUnlocked(node)
        clearTombstoneUnlocked(keyOf(n))
        if (!silent) markChangedUnlocked() else rev++
        return node
    }

    @Synchronized
    fun putFile(path: String, size: Long, parts: List<Tele2DrivePart>, mtime: Long = System.currentTimeMillis()): List<Tele2DrivePart> {
        val n = norm(path)
        val parent = parentOf(n)
        if (get(parent)?.type != "dir") mkdirp(parent, silent = true)
        val existing = get(n)
        if (existing != null && existing.type == "dir") {
            throw IllegalStateException("$n is a folder")
        }
        val oldParts = existing?.parts.orEmpty()
        val node = Tele2DriveNode(
            path = existing?.path ?: n,
            type = "file",
            size = size,
            parts = parts,
            mtime = mtime,
            ctime = existing?.ctime ?: mtime
        )
        if (existing != null) {
            nodes[keyOf(n)] = node
        } else {
            insertUnlocked(node)
        }
        clearTombstoneUnlocked(keyOf(n))
        markChangedUnlocked()
        return oldParts
    }

    @Synchronized
    fun remove(path: String): List<Tele2DrivePart> {
        val k = keyOf(path)
        if (k == "/") throw IllegalArgumentException("Cannot delete root")
        val node = nodes[k] ?: return emptyList()
        val removed = mutableListOf<Tele2DrivePart>()
        val now = System.currentTimeMillis()
        fun walk(key: String) {
            val nd = nodes[key] ?: return
            if (nd.type == "dir") {
                children[key].orEmpty().toList().forEach { walk(it) }
            } else {
                removed.addAll(nd.parts)
            }
            nodes.remove(key)
            children.remove(key)
            addTombstoneUnlocked(key, now)
        }
        walk(k)
        children[keyOf(parentOf(node.path))]?.remove(k)
        markChangedUnlocked()
        return removed
    }

    @Synchronized
    fun move(from: String, to: String, overwrite: Boolean = false): List<Tele2DrivePart> {
        val src = get(from) ?: throw IllegalStateException("Source does not exist: $from")
        val dst = norm(to)
        if (keyOf(dst) == keyOf(from) && src.path == dst) return emptyList()
        val parentPath = parentOf(dst)
        if (get(parentPath)?.type != "dir") mkdirp(parentPath, silent = true)

        var removed = emptyList<Tele2DrivePart>()
        val existing = get(dst)
        if (existing != null && keyOf(dst) != keyOf(from)) {
            if (!overwrite) throw IllegalStateException("Destination already exists: $dst")
            removed = remove(dst)
        }

        val subtree = mutableListOf<Tele2DriveNode>()
        fun walk(key: String) {
            val nd = nodes[key] ?: return
            subtree.add(nd)
            if (nd.type == "dir") children[key].orEmpty().forEach { walk(it) }
        }
        val srcKey = keyOf(from)
        walk(srcKey)
        val now = System.currentTimeMillis()
        subtree.forEach { nd ->
            val k = keyOf(nd.path)
            nodes.remove(k)
            children.remove(k)
            addTombstoneUnlocked(k, now)
        }
        children[keyOf(parentOf(src.path))]?.remove(srcKey)

        subtree.forEach { nd ->
            val updatedPath = dst + nd.path.removePrefix(src.path)
            val movedNode = nd.copy(path = updatedPath, mtime = now)
            insertUnlocked(movedNode)
            clearTombstoneUnlocked(keyOf(updatedPath))
        }
        markChangedUnlocked()
        return removed
    }

    @Synchronized
    fun registerFolderChannel(entry: Tele2DriveFolderChannelEntry) {
        val updated = meta.pastas.toMutableMap()
        updated[keyOf(entry.path)] = entry
        meta = meta.copy(pastas = updated)
        markChangedUnlocked()
    }

    @Synchronized
    fun folderChannelFor(path: String): Tele2DriveFolderChannelEntry? {
        val top = topFolder(path) ?: return null
        return meta.pastas[keyOf(top)]?.takeIf { !it.off }
    }

    @Synchronized
    fun updateVault(vault: Tele2DriveVault?) {
        meta = meta.copy(cifra = vault)
        markChangedUnlocked()
    }

    @Synchronized
    fun updateParts(path: String, updatedParts: List<Tele2DrivePart>) {
        val existing = get(path) ?: return
        nodes[keyOf(path)] = existing.copy(parts = updatedParts)
        markChangedUnlocked()
    }

    @Synchronized
    fun usedPartTags(): Set<String> {
        val out = HashSet<String>()
        nodes.values.forEach { node ->
            if (node.type == "file") {
                node.parts.forEach { out.add(partTag(it)) }
            }
        }
        return out
    }

    @Synchronized
    fun mergeWithRemote(remote: Tele2DriveIndexDocument, remoteMsgId: Long): Boolean {
        val base = loadBaseDocument()
        val local = toDocument()
        val merged = threeWayMerge(base, local, remote)
        fromDocument(merged.document)
        lastRemoteMsgId = maxOf(lastRemoteMsgId, remoteMsgId)
        saveLocalNow(saveAsBaseToo = merged.equalToRemote)
        dirty = !merged.equalToRemote
        return !merged.equalToRemote
    }

    private fun insertUnlocked(node: Tele2DriveNode) {
        val k = keyOf(node.path)
        val pk = keyOf(parentOf(node.path))
        if (!nodes.containsKey(pk)) mkdirp(parentOf(node.path), silent = true)
        nodes[k] = node
        children.getOrPut(pk) { LinkedHashSet() }.add(k)
        if (node.type == "dir") {
            children.getOrPut(k) { LinkedHashSet() }
        }
    }

    private fun markChangedUnlocked() {
        rev++
        dirty = true
        saveLocalNow(saveAsBaseToo = false)
    }

    private fun addTombstoneUnlocked(key: String, at: Long) {
        meta = meta.copy(tombstones = meta.tombstones + (key to at))
    }

    private fun clearTombstoneUnlocked(key: String) {
        if (key in meta.tombstones) {
            meta = meta.copy(tombstones = meta.tombstones - key)
        }
    }

    data class MergeResult(
        val document: Tele2DriveIndexDocument,
        val equalToRemote: Boolean
    )

    companion object {
        const val TOMBSTONE_TTL_MS = 30L * 24L * 3600L * 1000L
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun norm(path: String?): String {
            val raw = (path ?: "/").replace('\\', '/')
            val segs = mutableListOf<String>()
            for (seg in raw.split('/')) {
                when {
                    seg.isEmpty() || seg == "." -> continue
                    seg == ".." -> if (segs.isNotEmpty()) segs.removeAt(segs.lastIndex)
                    else -> segs.add(seg)
                }
            }
            return "/" + segs.joinToString("/")
        }

        fun keyOf(path: String?): String = norm(path).lowercase(Locale.ROOT)

        fun parentOf(path: String?): String {
            val n = norm(path)
            val idx = n.lastIndexOf('/')
            return if (idx <= 0) "/" else n.substring(0, idx)
        }

        fun baseOf(path: String?): String {
            val n = norm(path)
            return n.substring(n.lastIndexOf('/') + 1)
        }

        fun topFolder(path: String?): String? {
            val n = norm(path)
            val seg = n.removePrefix("/").substringBefore('/')
            if (seg.isEmpty() || seg.equals("Telegram", ignoreCase = true)) return null
            return "/$seg"
        }

        fun partTag(pt: Tele2DrivePart): String {
            val chat = pt.chat ?: return "tdc:${pt.msgId}"
            val prefix = when (chat.type) {
                "self" -> "self"
                "channel" -> "c${chat.id}"
                "chat" -> "g${chat.id}"
                else -> "u${chat.id}"
            }
            return "$prefix:${pt.msgId}"
        }

        private fun signature(node: Tele2DriveNode?): String? {
            if (node == null) return null
            if (node.type == "dir") return "d"
            return "${node.size}|${node.mtime}|${node.parts.joinToString(",") { partTag(it) + ":" + (it.cx ?: "") }}"
        }

        fun threeWayMerge(
            base: Tele2DriveIndexDocument?,
            local: Tele2DriveIndexDocument,
            remote: Tele2DriveIndexDocument
        ): MergeResult {
            fun toMap(doc: Tele2DriveIndexDocument?) =
                doc?.nodes.orEmpty().filter { it.path != "/" }.associateBy { keyOf(it.path) }

            val mapB = toMap(base)
            val mapL = toMap(local)
            val mapR = toMap(remote)
            val now = System.currentTimeMillis()

            val tombstones = LinkedHashMap<String, Long>()
            for (k in (local.meta.tombstones.keys + remote.meta.tombstones.keys)) {
                val at = maxOf(local.meta.tombstones[k] ?: 0L, remote.meta.tombstones[k] ?: 0L)
                if (at > 0L && !(at > 1_000_000_000_000L && now - at > TOMBSTONE_TTL_MS)) {
                    tombstones[k] = at
                }
            }

            val mergedNodes = LinkedHashMap<String, Tele2DriveNode>()
            for (k in (mapL.keys + mapR.keys)) {
                val b = mapB[k]
                val l = mapL[k]
                val r = mapR[k]
                val sb = signature(b)
                val sl = signature(l)
                val sr = signature(r)
                var chosen: Tele2DriveNode? = when {
                    l != null && r != null -> when {
                        sl == sr -> l
                        sl == sb -> r
                        sr == sb -> l
                        r.mtime > l.mtime -> r
                        else -> l
                    }
                    l != null -> if (b != null && sl == sb) null else l
                    else -> if (b != null && sr == sb) null else r
                }
                val tombAt = tombstones[k] ?: 0L
                if (chosen != null && tombAt > 0L) {
                    val nodeTime = maxOf(chosen.mtime, chosen.ctime)
                    if (tombAt >= nodeTime) chosen = null else tombstones.remove(k)
                }
                if (chosen != null) mergedNodes[k] = chosen
            }

            val mergedChats = LinkedHashMap<String, Tele2DriveSyncChatEntry>()
            val baseChats = base?.meta?.sync?.chats.orEmpty()
            val localChats = local.meta.sync.chats
            val remoteChats = remote.meta.sync.chats
            for (k in (localChats.keys + remoteChats.keys)) {
                val l = localChats[k]
                val r = remoteChats[k]
                val pick = when {
                    l == null -> r!!
                    r == null -> l
                    l.at >= r.at -> l
                    else -> r
                }
                mergedChats[k] = pick.copy(
                    lastId = maxOf(l?.lastId ?: 0L, r?.lastId ?: 0L, baseChats[k]?.lastId ?: 0L)
                )
            }

            val mergedVault = when {
                local.meta.cifra == null -> remote.meta.cifra
                remote.meta.cifra == null -> local.meta.cifra
                local.meta.cifra.at >= remote.meta.cifra.at -> local.meta.cifra
                else -> remote.meta.cifra
            }

            val mergedPastas = LinkedHashMap<String, Tele2DriveFolderChannelEntry>()
            val byChannelId = LinkedHashMap<String, Tele2DriveFolderChannelEntry>()
            listOf(base?.meta?.pastas, remote.meta.pastas, local.meta.pastas).forEach { side ->
                side?.values?.forEach { entry ->
                    val cid = entry.ref.id
                    val cur = byChannelId[cid]
                    val maxLast = maxOf(cur?.lastId ?: 0L, entry.lastId)
                    val chosenEntry = if (cur == null || entry.at >= cur.at) entry else cur
                    byChannelId[cid] = chosenEntry.copy(lastId = maxLast)
                }
            }
            val activeIds = (local.meta.pastas.values + remote.meta.pastas.values).mapTo(HashSet()) { it.ref.id }
            activeIds.forEach { cid ->
                byChannelId[cid]?.let { mergedPastas[keyOf(it.path)] = it }
            }

            val mergedMeta = Tele2DriveMeta(
                tombstones = tombstones,
                pastas = mergedPastas,
                cifra = mergedVault,
                sync = Tele2DriveSyncMeta(chats = mergedChats)
            )

            val list = mergedNodes.values.toList()
            val nodesEqual = list.size == mapR.size && list.all { signature(mapR[keyOf(it.path)]) == signature(it) }
            val metaEqual = mergedMeta.pastas == remote.meta.pastas &&
                mergedMeta.cifra == remote.meta.cifra &&
                mergedMeta.tombstones == remote.meta.tombstones &&
                mergedMeta.sync == remote.meta.sync
            val equalToRemote = nodesEqual && metaEqual
            val nextRev = maxOf(local.rev, remote.rev) + if (equalToRemote) 0 else 1

            return MergeResult(
                document = Tele2DriveIndexDocument(
                    app = "xerife-teledisco",
                    version = 1,
                    rev = nextRev,
                    savedAt = now,
                    nodes = list,
                    meta = mergedMeta
                ),
                equalToRemote = equalToRemote
            )
        }
    }
}
