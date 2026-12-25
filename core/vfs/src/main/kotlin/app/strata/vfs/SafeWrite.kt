package app.strata.vfs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/*
 * Writing a file so that what was there before is never lost: every copy, sync and save goes through [putFile].
 * Stop, a broken line or a refused rename leaves either the old file or the new one, whole and under its own name.
 */

/** A stream that changes nothing where it writes until it is closed, and that can be given up before that. */
interface Abandonable {
    /** Drops what was written and leaves nothing new behind. [OutputStream.close] does nothing afterwards. */
    fun abandon()
}

/** The ending of a file that a copy has not finished. */
const val PART_SUFFIX = ".strata-part"

/** The ending of a file that waits beside the one taking its place. */
const val OLD_SUFFIX = ".strata-old"

private const val LONGEST_NAME = 255

/** A hidden name made of [name] and [suffix], cut short where the two together would be longer than a name may be. */
private fun hiddenName(name: String, suffix: String): String {
    val whole = ".$name$suffix"
    if (whole.toByteArray().size <= LONGEST_NAME) return whole
    val rest = "~" + Integer.toHexString(name.hashCode()) + suffix
    var cut = name
    while (cut.isNotEmpty() && (cut.last().isHighSurrogate() || ".$cut$rest".toByteArray().size > LONGEST_NAME)) cut = cut.dropLast(1)
    return ".$cut$rest"
}

/** Where the file at [path] is written until it is whole: hidden, beside it. */
fun partPath(path: String): String = Paths.join(Paths.parent(path) ?: "/", hiddenName(Paths.name(path), PART_SUFFIX))

/**
 * Clears up after something that failed or was stopped. It runs even when the job itself has been cancelled, which is
 * exactly when it is needed: a plain delete in a stopped job is stopped as well. Its own failures are ignored.
 */
suspend fun tidy(block: suspend () -> Unit) {
    withContext(NonCancellable) { runCatching { block() } }
}

/** Gives the file at [path] a hidden name beside it and returns where it now is. Throws, with nothing changed, if it can't. */
private suspend fun FileSystem.setAside(path: String): String {
    val folder = Paths.parent(path) ?: "/"
    for (n in 1..9) {
        val name = hiddenName(Paths.name(path), if (n == 1) OLD_SUFFIX else "$OLD_SUFFIX-$n")
        if (stat(Paths.join(folder, name)) != null) continue
        return rename(path, name).path
    }
    throw FileSystemException("${Paths.name(path)} couldn't be replaced: too many old copies beside it")
}

/** Gives a file that was [setAside] its name back; when even that fails, says where it is. */
private suspend fun FileSystem.putBack(aside: String, path: String, cause: Exception) {
    try {
        rename(aside, Paths.name(path))
    } catch (_: Exception) {
        throw FileSystemException("${cause.message ?: "It could not be written"}. The old ${Paths.name(path)} is still there, under the hidden name ${Paths.name(aside)}", cause)
    }
}

/**
 * Lets the finished file [written] take the name [path] beside it, in place of the file that has it now, if any.
 * Can't be stopped half way. When it fails, the old file is where it was and [written] still exists.
 */
suspend fun FileSystem.takePlace(written: String, path: String) = takePlace(written, path, stat(path))

private suspend fun FileSystem.takePlace(written: String, path: String, there: FileEntry?) = withContext(NonCancellable) {
    if (there == null) {
        rename(written, Paths.name(path))
        return@withContext
    }
    if (there.isDirectory) throw FileSystemException("${Paths.name(path)} is a folder here")
    // In one step, where the place can.
    if (runCatching { moveFast(written, path) }.getOrDefault(false)) return@withContext
    val aside = setAside(path)
    try {
        rename(written, Paths.name(path))
    } catch (e: Exception) {
        putBack(aside, path, e)
        throw e
    }
    runCatching { delete(aside) }
}

/**
 * Writes the file at [path] through [write], which gets the stream and how many bytes are already there.
 * The file that was at [path] stays until the new one is whole, and is still there if anything fails or is stopped.
 *
 * With [resumeUpTo] above 0, the part an earlier try left is continued if it is no longer than that and the place can.
 * [keepPart] says whether what was written so far may wait, hidden, for a next try.
 */
suspend fun FileSystem.putFile(
    path: String,
    resumeUpTo: Long = 0,
    keepPart: (Exception) -> Boolean = { false },
    write: suspend (out: OutputStream, from: Long) -> Unit,
) {
    if (keepsOldUntilClosed(path)) {
        // The place itself keeps the old file until the new one is whole, and a stream that is given up leaves nothing.
        pour(openOutput(path), 0, write)
        return
    }
    val old = stat(path)
    if (old?.isDirectory == true) throw FileSystemException("${Paths.name(path)} is a folder here")

    if (keepsPartFiles(path)) {
        val part = partPath(path)
        var from = 0L
        var out: OutputStream? = null
        if (resumeUpTo > 0) {
            val begun = stat(part)
            if (begun != null && !begun.isDirectory && begun.size in 1..resumeUpTo) {
                out = openAppend(part)
                if (out != null) from = begun.size
            }
        }
        try {
            pour(out ?: openOutput(part), from, write)
            takePlace(part, path, old)
        } catch (e: Exception) {
            if (!keepPart(e)) tidy { delete(part) }
            throw e
        }
        return
    }

    // No hidden part here, so the old file is set aside until the new one is whole.
    val aside = if (old == null) null else withContext(NonCancellable) { runCatching { setAside(path) }.getOrNull() }
    try {
        pour(openOutput(path), 0, write)
    } catch (e: Exception) {
        withContext(NonCancellable) {
            // Half a file must not stay under the real name.
            runCatching { delete(path) }
            if (aside != null) putBack(aside, path, e)
        }
        if (old != null && aside == null && e !is kotlinx.coroutines.CancellationException) {
            throw FileSystemException("${e.message ?: "It could not be written"}. The old ${Paths.name(path)} was already being written over", e)
        }
        throw e
    }
    if (aside != null) tidy { delete(aside) }
}

private suspend fun pour(out: OutputStream, from: Long, write: suspend (OutputStream, Long) -> Unit) {
    try {
        write(KeptOpen(out), from)
    } catch (e: Throwable) {
        runCatching { if (out is Abandonable) out.abandon() else out.close() }
        throw e
    }
    out.close()
}

/**
 * What a writer gets. Zip and PDF writers close their stream as they give up, and closing tells a cloud drive that the
 * file is finished: half an archive would then count as whole. Only [pour] knows whether it is, so only it closes.
 */
private class KeptOpen(private val to: OutputStream) : OutputStream() {
    override fun write(b: Int) = to.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = to.write(b, off, len)
    override fun flush() = to.flush()
    override fun close() = to.flush()
}

/**
 * Writes [bytes] as the whole of the file at [path], so that a save that fails half way leaves the file as it was.
 */
suspend fun FileSystem.writeWhole(path: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
    // A link keeps pointing where it did only if it is written through.
    if (stat(path)?.isSymlink == true) openOutput(path).use { it.write(bytes) }
    else putFile(path) { out, _ -> out.write(bytes) }
}

/**
 * For files on the phone: gives [made] the name and place of [target] beside it. When it can't, [target] is as it was
 * and this throws; [made] is then left for the caller to clear up.
 */
fun putInPlace(made: File, target: File) {
    if (made.renameTo(target)) return
    // Some storage won't rename over a file that is there. One already set aside may be the only good copy of
    // something, so it is never written over.
    val asWas = "${target.name} couldn't be replaced, so it was left as it was"
    val aside = (1..9).map { File(target.parentFile, hiddenName(target.name, if (it == 1) OLD_SUFFIX else "$OLD_SUFFIX-$it")) }.firstOrNull { !it.exists() }
        ?: throw FileSystemException(asWas)
    if (!target.renameTo(aside)) throw FileSystemException(asWas)
    if (made.renameTo(target)) { aside.delete(); return }
    if (!aside.renameTo(target)) throw FileSystemException("${target.name} couldn't be replaced. It is still there, under the hidden name ${aside.name}")
    throw FileSystemException(asWas)
}

/** Files the system makes up as they are read: the size it gives for them means nothing. */
private val MADE_UP = Regex("^/(proc|sys|dev)/.*")

/**
 * Throws if only [arrived] bytes of [entry] came although it is longer. Some servers and cables end a file the same way
 * when it is finished and when the line breaks, and a move must never delete an original on the strength of half a copy.
 */
internal suspend fun FileSystem.checkWhole(path: String, size: Long, arrived: Long) {
    if (arrived >= size || MADE_UP.matches(path)) return
    // It may have been cut shorter since it was listed.
    val now = stat(path)?.size
    if (now != null && arrived >= now) return
    throw FileSystemException("${Paths.name(path)} broke off: only $arrived of ${now ?: size} bytes arrived")
}
