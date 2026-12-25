package app.strata.tools

import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import app.strata.vfs.FileSystemException
import app.strata.vfs.PdfCheck
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import java.io.IOException

/**
 * The one way Strata opens a PDF with Android's own reader.
 *
 * On Android 8 a PDF that reader can't open spoils it: every later one is refused too, and the app stops a while after.
 * So there a file is looked over first, and one that would fail is never handed to it.
 */
object Pdfs {
    private val fragile = Build.VERSION.SDK_INT < Build.VERSION_CODES.P
    @Volatile private var spoilt = false

    /** Throws [SecurityException] for one locked with a password, and [FileSystemException] with plain words for any other trouble. */
    fun open(file: File, fd: ParcelFileDescriptor, password: String? = null): PdfRenderer {
        if (fragile) {
            if (spoilt) throw FileSystemException("Android's PDF reader has stopped. Close Strata and open it again, or open the file in another app")
            val look = PdfCheck.of(file)
            if (!look.complete) throw damaged(null)
            // pdfbox mends what can be mended and says so when a file can't be read at all, without spoiling anything.
            if ((look.encrypted || !look.whole) && asksForPassword(file)) throw SecurityException("password")
        }
        try {
            return if (password != null && Build.VERSION.SDK_INT >= 35) PdfRenderer(fd, LoadParams.Builder().setPassword(password).build()) else PdfRenderer(fd)
        } catch (e: IOException) {
            spoilt = fragile
            throw damaged(e)
        } catch (e: SecurityException) {
            spoilt = fragile
            throw e
        }
    }

    private fun damaged(cause: Throwable?) = FileSystemException("The file is damaged or incomplete", cause)

    /** An encrypted PDF often opens without a password and only forbids printing or copying. */
    private fun asksForPassword(file: File): Boolean = try {
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).close()
        false
    } catch (_: InvalidPasswordException) {
        true
    } catch (e: IOException) {
        throw damaged(e)
    }
}
