package app.strata.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.webkit.WebView
import android.webkit.WebViewClient
import app.strata.browser.findActivity
import app.strata.vfs.FileEntry
import app.strata.vfs.TextFiles
import java.io.File
import java.io.FileOutputStream

/** Hands files to Android's own print screen, which finds the printers and can also save as PDF. */
object Printing {
    /** The longest text that is printed: past this it would be thousands of pages. */
    private const val MOST_TEXT = 8 shl 20

    /** The page being laid out for printing; it has to be kept until Android has read it. */
    private var page: WebView? = null

    fun canPrint(entry: FileEntry): Boolean = !entry.isDirectory &&
        (entry.extension == "pdf" || entry.extension in Tools.photoTypes || entry.extension in Tools.htmlTypes ||
            (entry.extension in TextFiles.editable && entry.size <= 2L shl 20))

    /** Prints [file], named [name]. Returns what went wrong, or null. Call on the main thread. */
    fun print(context: Context, file: File, name: String, photo: () -> Bitmap? = { null }): String? {
        val type = name.substringAfterLast('.', "").lowercase()
        return try {
            when {
                type == "pdf" -> start(context, name, PdfPages(file, name))
                type in Tools.photoTypes -> {
                    val picture = photo() ?: return "This picture can't be read"
                    start(context, name, PhotoPage(context.findActivity() ?: return "Printing needs Strata's screen", picture, name))
                }
                type in Tools.htmlTypes -> html(context, file.inputStream().use { it.readUpTo(MOST_TEXT) }.decodeToString(), name)
                else -> html(
                    context,
                    "<html><head><meta charset=utf-8></head><body><pre style=\"white-space:pre-wrap;word-wrap:break-word;font:10pt monospace\">" +
                        file.inputStream().use { it.readUpTo(MOST_TEXT) }.decodeToString().replace("&", "&amp;").replace("<", "&lt;") + "</pre></body></html>",
                    name,
                )
            }
            null
        } catch (e: Exception) {
            e.message ?: "This phone can't print"
        }
    }

    /** Prints a page that is already on screen. */
    fun page(context: Context, view: WebView, name: String) = start(context, name, view.createPrintDocumentAdapter(name))

    private fun start(context: Context, name: String, adapter: PrintDocumentAdapter) {
        val activity = context.findActivity() ?: throw IllegalStateException("Printing needs Strata's screen")
        val manager = activity.getSystemService(PrintManager::class.java) ?: throw IllegalStateException("This phone can't print")
        manager.print(name, adapter, PrintAttributes.Builder().build())
    }

    private fun html(context: Context, text: String, name: String) {
        val activity = context.findActivity() ?: throw IllegalStateException("Printing needs Strata's screen")
        val view = WebView(activity)
        // Only the words and layout: nothing in the file runs or reaches the internet.
        view.settings.javaScriptEnabled = false
        view.settings.blockNetworkLoads = true
        view.settings.allowFileAccess = false
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String?) {
                runCatching { page(activity, v, name) }
                page = null
            }
        }
        page = view
        view.loadDataWithBaseURL(null, text, "text/html", "utf-8", null)
    }

    private class PdfPages(private val file: File, private val name: String) : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
            if (cancel.isCanceled) return callback.onLayoutCancelled()
            callback.onLayoutFinished(
                PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build(),
                old != new,
            )
        }

        override fun onWrite(pages: Array<out PageRange>, to: ParcelFileDescriptor, cancel: CancellationSignal, callback: WriteResultCallback) {
            Thread {
                val problem = runCatching { file.inputStream().use { i -> FileOutputStream(to.fileDescriptor).use { i.copyTo(it) } } }.exceptionOrNull()
                if (problem == null) callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) else callback.onWriteFailed(problem.message)
            }.start()
        }
    }

    /** One picture, as large as fits on one page. */
    private class PhotoPage(private val context: Context, private val picture: Bitmap, private val name: String) : PrintDocumentAdapter() {
        private var paper: PrintAttributes = PrintAttributes.Builder().build()

        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
            if (cancel.isCanceled) return callback.onLayoutCancelled()
            paper = new
            callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO).setPageCount(1).build(), old != new)
        }

        override fun onWrite(pages: Array<out PageRange>, to: ParcelFileDescriptor, cancel: CancellationSignal, callback: WriteResultCallback) {
            val document = PrintedPdfDocument(context, paper)
            try {
                val page = document.startPage(1)
                val area = RectF(page.info.contentRect)
                // A wide picture on tall paper (or the other way round) is turned to use the page.
                val turn = (picture.width > picture.height) != (area.width() > area.height()) && picture.width != picture.height
                val w = if (turn) area.height() else area.width()
                val h = if (turn) area.width() else area.height()
                val scale = minOf(w / picture.width, h / picture.height)
                page.canvas.translate(area.centerX(), area.centerY())
                if (turn) page.canvas.rotate(90f)
                val halfW = picture.width * scale / 2
                val halfH = picture.height * scale / 2
                page.canvas.drawBitmap(picture, null, RectF(-halfW, -halfH, halfW, halfH), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                document.finishPage(page)
                FileOutputStream(to.fileDescriptor).use { document.writeTo(it) }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            } finally {
                document.close()
            }
        }
    }
}
