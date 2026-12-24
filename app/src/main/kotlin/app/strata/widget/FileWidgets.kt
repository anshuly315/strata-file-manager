package app.strata.widget

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.Toast
import app.strata.StrataActivity
import app.strata.Prefs
import app.strata.R
import app.strata.browser.EXTRA_FILE
import app.strata.browser.EXTRA_FOLDER
import app.strata.browser.EXTRA_KEY
import app.strata.settings.Sizes
import app.strata.vfs.Category
import app.strata.vfs.FileTypes
import app.strata.vfs.NaturalOrder
import app.strata.vfs.Paths
import java.io.File
import java.util.UUID

/** What the widgets remember: the folder each folder widget shows, and a secret that marks their requests as their own. */
object WidgetData {
    private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    @Synchronized
    fun key(context: Context): String = prefs(context).getString("key", null) ?: UUID.randomUUID().toString().also { prefs(context).edit().putString("key", it).apply() }

    fun folder(context: Context, id: Int): String? = prefs(context).getString("folder.$id", null)
    fun setFolder(context: Context, id: Int, path: String?) = prefs(context).edit().apply { if (path == null) remove("folder.$id") else putString("folder.$id", path) }.apply()

    /** The newest files Home's own walk over the storage found. Android's list misses files it was never told about. */
    fun recent(context: Context): List<String> = prefs(context).getString("recent", null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
    fun keepRecent(context: Context, paths: List<String>) {
        val text = paths.filter { '\n' !in it }.joinToString("\n")
        if (text == prefs(context).getString("recent", null)) return
        prefs(context).edit().putString("recent", text).commit()
        ListWidget.refreshAll(context)
    }

    /** With App lock on, names of files don't belong on the home screen. */
    fun locked(context: Context): Boolean { app.strata.settings.AppLock.load(context); return app.strata.settings.AppLock.enabled }
}

private fun openApp(context: Context, code: Int, change: Intent.() -> Unit = {}): PendingIntent = PendingIntent.getActivity(
    context, code, Intent(context, StrataActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply(change),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** How full the phone, and a card if there is one, are. */
class StorageWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val cards = context.getExternalFilesDirs(null).drop(1).filterNotNull().map { it.absolutePath.substringBefore("/Android/") }
        val places = listOf("Internal storage" to Environment.getExternalStorageDirectory().absolutePath) + cards.take(1).map { "Card" to it }
        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_storage)
            val rows = listOf(listOf(R.id.storage_1, R.id.storage_name_1, R.id.storage_free_1, R.id.storage_bar_1), listOf(R.id.storage_2, R.id.storage_name_2, R.id.storage_free_2, R.id.storage_bar_2))
            rows.forEachIndexed { i, (row, name, free, bar) ->
                val stat = places.getOrNull(i)?.let { runCatching { StatFs(it.second) }.getOrNull() }
                views.setViewVisibility(row, if (stat == null) View.GONE else View.VISIBLE)
                if (stat != null && stat.totalBytes > 0) {
                    views.setTextViewText(name, places[i].first)
                    views.setTextViewText(free, "${Sizes.short(context, stat.availableBytes)} free of ${Sizes.short(context, stat.totalBytes)}")
                    views.setProgressBar(bar, 1000, ((stat.totalBytes - stat.availableBytes) * 1000 / stat.totalBytes).toInt(), false)
                }
            }
            views.setOnClickPendingIntent(R.id.widget_root, openApp(context, 100))
            runCatching { manager.updateAppWidget(id, views) }
        }
    }
}

/** The part shared by the widgets that show a list of files or folders. */
abstract class ListWidget(private val kind: String) : AppWidgetProvider() {
    protected abstract fun title(context: Context, id: Int): String
    protected abstract val empty: String

    /** The folder a tap on the title opens, or null for just the app. */
    protected open fun titleFolder(context: Context, id: Int): String? = null

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
            if (id != 0) onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(id))
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_list)
            views.setTextViewText(R.id.widget_title, title(context, id))
            views.setTextViewText(R.id.widget_empty, if (WidgetData.locked(context)) "App lock is on, so files aren't shown here." else empty)
            // The address makes every widget's list its own; Android compares nothing else.
            val source = Intent(context, WidgetListService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("kind", kind).apply { data = Uri.parse("strata-widget://$kind/$id") }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_items, source)
            views.setEmptyView(R.id.widget_items, R.id.widget_empty)
            val folder = titleFolder(context, id)
            views.setOnClickPendingIntent(R.id.widget_title, openApp(context, 1000 + id) { folder?.let { putExtra(EXTRA_FOLDER, it) } })
            val refresh = Intent(context, javaClass).setAction(ACTION_REFRESH).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            views.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(context, id, refresh, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            // Each row fills in what it opens, so this one has to stay open to that; it can only ever start Strata.
            val open = Intent(context, StrataActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            views.setPendingIntentTemplate(R.id.widget_items, PendingIntent.getActivity(context, 5000 + id, open, flags))
            runCatching { manager.updateAppWidget(id, views) }
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(id, R.id.widget_items)
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) { for (id in ids) WidgetData.setFolder(context, id, null) }

    companion object {
        private const val ACTION_REFRESH = "app.strata.widget.REFRESH"

        /** Brings every list widget up to date, after files or bookmarks changed in Strata. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            for (type in listOf(RecentWidget::class.java, BookmarksWidget::class.java, FolderWidget::class.java)) runCatching {
                val ids = manager.getAppWidgetIds(ComponentName(context, type))
                if (ids.isNotEmpty()) context.sendBroadcast(Intent(context, type).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
            }
        }
    }
}

class RecentWidget : ListWidget("recent") {
    override fun title(context: Context, id: Int) = "Recent files"
    override val empty = "No recent files"
}

class BookmarksWidget : ListWidget("bookmarks") {
    override fun title(context: Context, id: Int) = "Bookmarks"
    override val empty = "Bookmark a folder in Strata and it shows here."
}

class FolderWidget : ListWidget("folder") {
    override fun title(context: Context, id: Int) = WidgetData.folder(context, id)?.let { if (it == Environment.getExternalStorageDirectory().absolutePath) "Internal storage" else Paths.name(it) } ?: "Folder"
    override val empty = "This folder is empty"
    override fun titleFolder(context: Context, id: Int) = WidgetData.folder(context, id)
}

/** Fills the lists. Android calls it away from the screen's thread. */
class WidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Rows(applicationContext, intent.getStringExtra("kind").orEmpty(), intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))

    private class Item(val path: String, val folder: Boolean, val detail: String)

    private class Rows(private val context: Context, private val kind: String, private val id: Int) : RemoteViewsFactory {
        private var items = emptyList<Item>()

        override fun onCreate() = Unit
        override fun onDestroy() = Unit
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = items.getOrNull(position)?.path.hashCode().toLong()
        override fun hasStableIds() = true
        override fun getCount() = items.size

        override fun onDataSetChanged() {
            items = if (WidgetData.locked(context)) emptyList() else runCatching {
                when (kind) {
                    "recent" -> recent()
                    "bookmarks" -> Prefs(context).bookmarks.map { Item(it, true, Paths.parent(it).orEmpty().replace(Environment.getExternalStorageDirectory().absolutePath, "Internal storage")) }
                    else -> inside(WidgetData.folder(context, id) ?: return@runCatching emptyList())
                }
            }.getOrDefault(emptyList())
        }

        private fun ago(time: Long) = DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        private fun about(size: Long, time: Long) = "${Sizes.short(context, size)}  ·  ${ago(time)}"

        /** From Android's own list of files, which costs next to nothing to ask. */
        @Suppress("DEPRECATION")
        private fun recent(): List<Item> {
            val columns = arrayOf(MediaStore.Files.FileColumns.DATA)
            val order = Bundle().apply {
                putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Files.FileColumns.DATE_MODIFIED))
                putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
                putInt(ContentResolver.QUERY_ARG_LIMIT, 200)
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.Files.FileColumns.SIZE} > 0")
            }
            val found = LinkedHashSet(WidgetData.recent(context))
            context.contentResolver.query(MediaStore.Files.getContentUri("external"), columns, order, null)?.use { c ->
                while (c.moveToNext()) c.getString(0)?.let { found += it }
            }
            // Hidden files, and folders that only pass for files, stay out. Asked afresh, so nothing deleted is shown.
            return found.asSequence().filter { "/." !in it && "/Android/" !in it }.map(::File).filter { it.isFile && it.length() > 0 }
                .map { Triple(it.path, it.length(), it.lastModified()) }.sortedByDescending { it.third }.take(MOST)
                .map { (path, size, time) -> Item(path, false, about(size, time)) }.toList()
        }

        private fun inside(folder: String): List<Item> = File(folder).listFiles().orEmpty().filter { !it.name.startsWith(".") }
            .sortedWith { a, b -> if (a.isDirectory != b.isDirectory) (if (a.isDirectory) -1 else 1) else NaturalOrder.compare(a.name.lowercase(), b.name.lowercase()) }
            .take(MOST).map { Item(it.path, it.isDirectory, if (it.isDirectory) ago(it.lastModified()).toString() else about(it.length(), it.lastModified())) }

        override fun getViewAt(position: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_item)
            val item = items.getOrNull(position) ?: return views
            views.setTextViewText(R.id.item_name, Paths.name(item.path).let { if (item.path == Environment.getExternalStorageDirectory().absolutePath) "Internal storage" else it.ifEmpty { "/" } })
            views.setTextViewText(R.id.item_detail, item.detail)
            views.setImageViewResource(
                R.id.item_icon,
                if (item.folder) R.drawable.ic_widget_folder else when (FileTypes.category(item.path.substringAfterLast('.', "").lowercase())) {
                    Category.IMAGES -> R.drawable.ic_widget_photo
                    Category.VIDEOS -> R.drawable.ic_widget_video
                    Category.AUDIO -> R.drawable.ic_widget_audio
                    else -> R.drawable.ic_widget_file
                },
            )
            val open = Intent()
            if (item.folder) open.putExtra(EXTRA_FOLDER, item.path) else open.putExtra(EXTRA_FILE, item.path).putExtra(EXTRA_KEY, WidgetData.key(context))
            views.setOnClickFillInIntent(R.id.item_root, open)
            return views
        }
    }

    private companion object { const val MOST = 40 }
}

/**
 * Shown by the home screen while a folder widget is being added: a small list of folders to walk through. Android's own
 * chooser refuses Downloads and the top of the storage, the very places people want here.
 */
class PickWidgetFolder : Activity() {
    private var id = 0
    private val top get() = Environment.getExternalStorageDirectory()
    private var dialog: android.app.AlertDialog? = null
    private var at: File? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        // Only for a widget that is really ours.
        val ours = id != 0 && AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className == FolderWidget::class.java.name
        if (!ours) { finish(); return }
        if (WidgetData.locked(this)) {
            Toast.makeText(this, "App lock is on, so files can't be shown on the home screen", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        show((state?.getString("at") ?: WidgetData.folder(this, id))?.let(::File)?.takeIf { it.isDirectory })
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("at", at?.path) }
    override fun onDestroy() { dialog?.dismiss(); super.onDestroy() }

    /** The storages when [folder] is null, else the folders inside it. */
    private fun show(folder: File?) {
        at = folder
        val roots = listOf(top) + getExternalFilesDirs(null).drop(1).filterNotNull().map { File(it.absolutePath.substringBefore("/Android/")) }
        val inside = if (folder == null) roots else folder.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name.lowercase() }
        fun label(f: File) = if (f.path == top.path) "Internal storage" else f.name
        val up = if (folder == null) emptyList() else listOf("\u2191  Up")
        val night = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val old = dialog
        dialog = android.app.AlertDialog.Builder(this, theme)
            .setTitle(folder?.let(::label) ?: "Which folder?")
            .setItems((up + inside.map(::label)).toTypedArray()) { _, i ->
                if (up.isNotEmpty() && i == 0) show(if (roots.any { it.path == folder?.path }) null else folder?.parentFile) else show(inside[i - up.size])
            }
            .apply { if (folder != null) setPositiveButton("Show this folder") { _, _ -> use(folder) } }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
        old?.dismiss()
    }

    private fun use(folder: File) {
        WidgetData.setFolder(this, id, folder.path)
        sendBroadcast(Intent(this, FolderWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id)))
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        finish()
    }
}
