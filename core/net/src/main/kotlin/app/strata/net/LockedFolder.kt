package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import app.strata.vfs.StorageSpace
import kotlinx.coroutines.runBlocking
import java.io.InputStream
import java.io.OutputStream

/** The kinds of encrypted folder Strata opens, each known by the [mark] file it keeps at its top. */
enum class LockedKind(val label: String, val mark: String, val canChange: Boolean) {
    CRYPTOMATOR("Cryptomator", "masterkey.cryptomator", true),
    GOCRYPTFS("gocryptfs", "gocryptfs.conf", true),
    /** Its own makers found it unsafe and gave it up, so nothing new is put into one: it is opened and copied out of. */
    ENCFS("EncFS", ".encfs6.xml", false);

    companion object {
        /** What kind of encrypted folder holds files named [names], or null for an ordinary one. */
        fun of(names: Collection<String>): LockedKind? = entries.firstOrNull { it.mark in names }
        fun labelled(label: String): LockedKind? = entries.firstOrNull { it.label == label }
    }
}

object LockedFolders {
    /** Makes the empty folder [folder] of [under] into a new Cryptomator vault. */
    fun create(under: FileSystem, folder: String, password: String) = CryptomatorFolder.create(under, folder, password)

    const val WRONG = "That password doesn't open this folder"

    /** [NetConfig.host] is the encrypted folder's path in [under], label its [LockedKind], password what unlocks it. */
    fun open(config: NetConfig, under: FileSystem): RemoteFileSystem = when (LockedKind.labelled(config.label)) {
        LockedKind.CRYPTOMATOR -> CryptomatorFolder(config, under)
        LockedKind.GOCRYPTFS -> GocryptFolder(config, under)
        LockedKind.ENCFS -> EncfsFolder(config, under)
        null -> throw FileSystemException("This kind of encrypted folder isn't known")
    }
}

/**
 * An encrypted folder seen unlocked. Names and contents are locked and unlocked on their way through; what lies in
 * [under] is only ever the locked form, so the folder may just as well be on a server or in a cloud drive.
 */
internal abstract class LockedFileSystem(config: NetConfig, protected val under: FileSystem) : RemoteFileSystem(config) {
    /** An unlocked folder: [real] is where its contents lie. */
    abstract class Dir(val real: String)

    /** One thing in an unlocked folder. [node] is what is moved or deleted for it, [content] where a file's bytes are. */
    class Item(val name: String, val isDir: Boolean, val node: String, val content: String, val stored: Long, val time: Long)

    protected val top: String = Paths.normalize(config.host)
    private val dirs = HashMap<String, Dir>()

    protected abstract fun openTop(): Dir
    protected abstract fun enter(parent: Dir, item: Item): Dir
    protected abstract fun items(dir: Dir): List<Item>
    protected open fun find(dir: Dir, name: String): Item? = items(dir).firstOrNull { it.name == name }
    /** How long a file is once unlocked, from its [stored] length. */
    protected abstract fun plainSize(stored: Long): Long
    protected abstract fun unlock(item: Item, source: InputStream, dir: Dir): InputStream

    // What a kind that can be changed adds.
    protected open fun lock(dir: Dir, name: String): OutputStream = no()
    protected open fun makeDir(dir: Dir, name: String): Unit = no()
    /** Gives [item] a new place or name; false when [under] can't without copying. */
    protected open fun relocate(from: Dir, item: Item, to: Dir, name: String): Boolean = no()
    protected open fun remove(dir: Dir, item: Item): Unit = no()
    private fun no(): Nothing = throw FileSystemException("${config.name} is an EncFS folder. That format is no longer safe, so Strata only opens it and copies out of it.")

    // [under] speaks in suspending calls; these run on the thread that is already doing the slow work.
    protected fun listReal(path: String): List<FileEntry> = runBlocking { under.list(path) }.map { it.copy(path = Paths.join(path, it.name)) }
    protected fun statReal(path: String): FileEntry? = runBlocking { under.stat(path) }?.copy(path = path)
    protected fun deleteReal(path: String) = runBlocking { under.delete(path) }
    protected fun moveReal(from: String, to: String): Boolean = when {
        from == to -> true
        Paths.parent(from) == Paths.parent(to) -> { runBlocking { under.rename(from, Paths.name(to)) }; true }
        else -> runBlocking { under.moveFast(from, to) }
    }
    protected fun makeReal(path: String) {
        if (statReal(path) == null) { Paths.parent(path)?.let(::makeReal); runBlocking { under.createDirectory(Paths.parent(path)!!, Paths.name(path)) } }
    }
    protected fun readReal(path: String, limit: Int = 1024 * 1024): ByteArray = under.openInput(path).use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n); if (out.size() > limit) throw Damaged("${Paths.name(path)} is too big to be right") }
        out.toByteArray()
    }
    protected fun writeReal(path: String, bytes: ByteArray) = under.openOutput(path).use { it.write(bytes) }

    protected fun forget() = synchronized(dirs) { dirs.clear() }

    private fun dir(path: String): Dir {
        val p = Paths.normalize(path)
        synchronized(dirs) { dirs[p] }?.let { return it }
        val opened = if (p == "/") openTop() else {
            val parent = dir(Paths.parent(p)!!)
            val item = find(parent, Paths.name(p))?.takeIf { it.isDir } ?: throw FileSystemException("${Paths.name(p)} is no longer there")
            enter(parent, item)
        }
        synchronized(dirs) { dirs[p] = opened }
        return opened
    }

    private fun item(path: String): Item? {
        val p = Paths.normalize(path)
        val parent = try { dir(Paths.parent(p) ?: return null) } catch (e: FileSystemException) { if (statReal(top) == null) throw e; if (e.message.orEmpty().endsWith("is no longer there")) return null else throw e }
        return find(parent, Paths.name(p))
    }

    private fun need(path: String) = item(path) ?: throw FileSystemException("${Paths.name(path)} is no longer there")
    private fun shown(parent: String, item: Item) =
        FileEntry(Paths.join(parent, item.name), item.name, item.isDir, if (item.isDir) 0 else plainSize(item.stored).coerceAtLeast(0), item.time, isHidden = item.name.startsWith("."))

    override suspend fun list(path: String): List<FileEntry> = io { val p = Paths.normalize(path); items(dir(p)).map { shown(p, it) } }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        if (p == "/") rootEntry() else item(p)?.let { shown(Paths.parent(p)!!, it) }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val at = dir(parent)
        if (find(at, name) != null) throw FileSystemException("There is already something named $name")
        makeDir(at, name)
        shown(Paths.normalize(parent), find(at, name) ?: throw FileSystemException("Couldn't make $name"))
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val at = dir(parent)
        if (find(at, name) != null) throw FileSystemException("There is already something named $name")
        lock(at, name).close()
        shown(Paths.normalize(parent), find(at, name) ?: throw FileSystemException("Couldn't make $name"))
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val parent = Paths.parent(Paths.normalize(path))!!
        val at = dir(parent)
        val old = need(path)
        if (old.name != newName) {
            if (find(at, newName) != null) throw FileSystemException("There is already something named $newName")
            if (!relocate(at, old, at, newName)) throw FileSystemException("Couldn't rename ${old.name}")
            forget()
        }
        shown(parent, find(at, newName) ?: throw FileSystemException("Couldn't rename ${old.name}"))
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        val to = Paths.normalize(targetPath)
        if (Paths.isInside(to, Paths.normalize(source))) return@io false
        checkName(Paths.name(to))
        val item = need(source)
        val target = dir(Paths.parent(to)!!)
        if (find(target, Paths.name(to)) != null) return@io false
        relocate(dir(Paths.parent(Paths.normalize(source))!!), item, target, Paths.name(to)).also { forget() }
    }

    override suspend fun delete(path: String) = io {
        val item = item(path) ?: return@io
        remove(dir(Paths.parent(Paths.normalize(path))!!), item)
        forget()
    }

    override fun openInput(path: String): InputStream = guarded {
        val item = need(path)
        if (item.isDir) throw FileSystemException("${item.name} is a folder")
        val parent = dir(Paths.parent(Paths.normalize(path))!!)
        val source = under.openInput(item.content)
        try { unlock(item, source, parent) } catch (e: Exception) { source.close(); throw e }
    }

    override fun openOutput(path: String): OutputStream = guarded {
        val p = Paths.normalize(path)
        checkName(Paths.name(p))
        lock(dir(Paths.parent(p)!!), Paths.name(p))
    }

    override fun keepsPartFiles(path: String): Boolean = under.keepsPartFiles(top)
    override fun keepsOldUntilClosed(path: String): Boolean = under.keepsOldUntilClosed(top)
    override suspend fun space(path: String): StorageSpace? = under.space(top)
    override suspend fun setLastModified(path: String, time: Long) = io { item(path)?.let { runBlocking { under.setLastModified(it.content, time) } } ?: Unit }
    override fun explain(e: Exception): String = e.message ?: "The encrypted folder couldn't be read"
    override fun close() = forget()
}
