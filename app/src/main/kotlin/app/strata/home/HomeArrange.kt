package app.strata.home

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size

/** One thing on Home that can be moved or hidden: a section, a category or a shortcut. */
class HomePart(val id: String, val label: String)

/** An order for some parts and which of them are hidden. Parts it has never seen go at the end, shown. */
data class PartOrder(val order: List<String> = emptyList(), val hidden: Set<String> = emptySet()) {
    /** [all] in this order, without the hidden ones. */
    fun <T> arrange(all: List<T>, id: (T) -> String): List<T> = sorted(all, id).filter { id(it) !in hidden }

    /**
     * [all] in this order, hidden ones included. A part this order has never seen (one added in a newer
     * version) goes right after the part it follows by default, rather than to the very end.
     */
    fun <T> sorted(all: List<T>, id: (T) -> String): List<T> {
        val place = order.withIndex().associate { it.value to it.index }
        val out = all.filter { id(it) in place }.sortedBy { place.getValue(id(it)) }.toMutableList()
        all.forEachIndexed { i, item ->
            if (id(item) !in place) {
                val before = all.getOrNull(i - 1)?.let(id)
                out.add(if (before == null) 0 else out.indexOfFirst { id(it) == before } + 1, item)
            }
        }
        return out
    }

    fun moved(all: List<String>, id: String, by: Int): PartOrder {
        val now = sorted(all) { it }.toMutableList()
        val from = now.indexOf(id)
        val to = from + by
        if (from < 0 || to !in now.indices) return this
        now.add(to, now.removeAt(from))
        return copy(order = now)
    }

    fun shown(id: String, show: Boolean): PartOrder = copy(hidden = if (show) hidden - id else hidden + id)
}

/** Home's views, from the most on a screen to the least. A pinch goes through them in this order. */
enum class HomeView { LINES, TILES, CARDS, LARGE }

/** How big one card on Home is: half the width, the full width, or the full width with more inside. */
enum class CardSize { S, M, L }

/**
 * The steps a pinch on Home goes through, smallest first: Lines, Tiles, the Cards view at each of its
 * [cardSteps] sizes, then Large.
 */
object HomeSteps {
    fun last(cardSteps: Int): Int = cardSteps + 2
    fun view(step: Int, cardSteps: Int): HomeView = when {
        step <= 0 -> HomeView.LINES
        step == 1 -> HomeView.TILES
        step >= last(cardSteps) -> HomeView.LARGE
        else -> HomeView.CARDS
    }
    /** The size (badges to a row and zoom) a step shows: Lines and Tiles the usual one, Large the second biggest. */
    fun size(step: Int, cardSteps: Int, usual: Int): Int = when (view(step, cardSteps)) {
        HomeView.CARDS -> step - 2
        HomeView.LARGE -> cardSteps - 2
        else -> usual
    }
    /**
     * The sizes to keep for the Cards view when Home leaves [view] for it: what each card of [ids] showed there.
     * Lines has no cards, so the sizes chosen before stay.
     */
    fun keptSizes(view: HomeView, ids: List<String>, chosen: Map<String, CardSize>): Map<String, CardSize> =
        if (view == HomeView.TILES || view == HomeView.LARGE) chosen + ids.associateWith { card(view, it, chosen[it]) } else chosen

    /** The size a card has in a view: Tiles are all small but the categories, Large all big, Cards as chosen. */
    fun card(view: HomeView, id: String, chosen: CardSize?): CardSize = when (view) {
        HomeView.TILES -> if (id == "categories") CardSize.M else CardSize.S
        HomeView.LARGE -> CardSize.L
        else -> chosen ?: CardSize.M
    }
}

/** A card on Home while it is being arranged, for working out where a drag would put it. */
class HomeSlot(val id: String, val height: Int, /** Across both lanes. */ val full: Boolean)

/** Where a dragged card would land. Home is two lanes: a full card takes both, a half one the shorter of the two. */
object HomePlaces {
    /** The top left corner of each of [slots] laid out in this order, as Home's grid does it. */
    fun lay(slots: List<HomeSlot>, lane: Int, gapX: Int, gapY: Int): Map<String, Pair<Int, Int>> {
        val ends = intArrayOf(0, 0)
        return slots.associate { slot ->
            if (slot.full) {
                val y = maxOf(ends[0], ends[1])
                ends.fill(y + slot.height + gapY)
                slot.id to (0 to y)
            } else {
                val at = if (ends[1] < ends[0]) 1 else 0
                val y = ends[at]
                ends[at] = y + slot.height + gapY
                slot.id to (at * (lane + gapX) to y)
            }
        }
    }

    /**
     * The place in the order for [dragged] that brings its corner nearest to ([x], [y]). Every place is tried, so the
     * answer depends only on where the card is held, not on how it got there. The place it has now wins unless another
     * is nearer by more than [slack], so a finger resting between two places doesn't make them flicker.
     */
    fun best(slots: List<HomeSlot>, dragged: String, x: Float, y: Float, lane: Int, gapX: Int, gapY: Int, slack: Float): Int {
        val now = slots.indexOfFirst { it.id == dragged }
        if (now < 0) return now
        val rest = slots.filter { it.id != dragged }
        fun away(place: Int): Float {
            val (px, py) = lay(rest.toMutableList().apply { add(place, slots[now]) }, lane, gapX, gapY).getValue(dragged)
            return kotlin.math.hypot(px - x, py - y)
        }
        val nearest = slots.indices.minBy(::away)
        return if (away(nearest) + slack < away(now)) nearest else now
    }
}

/** How Home is arranged: its sections, the categories and the shortcuts. Kept between launches. */
object HomeArrange {
    val SECTIONS = listOf(
        HomePart("storage", "Storage"),
        HomePart("recent", "Recent files"),
        HomePart("categories", "Categories"),
        HomePart("sources", "From apps"),
        HomePart(CLOUD, "Cloud and network"),
        HomePart("bookmarks", "Bookmarks"),
    )

    const val CLOUD = "cloud"

    /** The part for one saved cloud or server: each is a card of its own, with its own place and size. */
    fun cloudId(connection: String) = "$CLOUD:$connection"

    /** Every part of Home, with a card for each of [clouds] (id to name) before the one that adds more. */
    fun parts(clouds: List<Pair<String, String>>): List<HomePart> =
        SECTIONS.flatMap { part ->
            if (part.id != CLOUD || clouds.isEmpty()) listOf(part)
            else clouds.map { (id, name) -> HomePart(cloudId(id), name) } + HomePart(CLOUD, "Add more")
        }

    /**
     * [order] with a place for clouds it has never seen: right before the card that adds more. They used to be inside
     * that card, so they stay where the person had put it.
     */
    fun withClouds(order: List<String>, clouds: List<String>): List<String> {
        val fresh = clouds.map(::cloudId).filter { it !in order }
        val at = order.indexOf(CLOUD)
        return if (at < 0 || fresh.isEmpty()) order else order.take(at) + fresh + order.drop(at)
    }

    /** Gives clouds seen for the first time their place. The first time ever, they stay hidden if their old block was. */
    fun noticeClouds(context: Context, clouds: List<String>) {
        val p = prefs(context)
        val seen = p.getStringSet("clouds.seen", null)
        val fresh = clouds.filter { seen == null || it !in seen }
        if (seen != null && fresh.isEmpty()) return
        val hide = if (seen == null && CLOUD in sections.hidden) fresh.map(::cloudId).toSet() else emptySet()
        val next = PartOrder(withClouds(sections.order, clouds), sections.hidden + hide)
        if (next != sections) setSections(context, next)
        p.edit().putStringSet("clouds.seen", seen.orEmpty() + clouds).apply()
    }

    var sections by mutableStateOf(PartOrder())
        private set
    var categories by mutableStateOf(PartOrder())
        private set
    var shortcuts by mutableStateOf(PartOrder())
        private set
    private var loaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("home", Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        fun read(key: String) = PartOrder(
            p.getString("$key.order", "").orEmpty().split('|').filter { it.isNotEmpty() },
            p.getString("$key.hidden", "").orEmpty().split('|').filter { it.isNotEmpty() }.toSet(),
        )
        sections = read("sections")
        categories = read("categories")
        shortcuts = read("shortcuts")
        // The older setting kept only badges to a row (3, 4 or 5); it becomes the nearest size step.
        val old = when (p.getInt("columns", 4)) { 3 -> 4; 5 -> 1; else -> DEFAULT_SIZE }
        val oldSize = p.getInt("size", old).coerceIn(0, SIZES.lastIndex)
        step = p.getInt("step", oldSize + 2).coerceIn(0, HomeSteps.last(SIZES.size))
        cardSizes = p.getString("card.sizes", "").orEmpty().split('|').mapNotNull { one ->
            val (id, size) = one.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            CardSize.entries.firstOrNull { it.name == size }?.let { id to it }
        }.toMap()
    }

    /** Home's size steps, smallest first: badges to a row, and how much every card's contents are zoomed. */
    private val SIZES = listOf(5 to 0.9f, 5 to 1f, 4 to 1f, 4 to 1.1f, 3 to 1.1f, 3 to 1.22f)
    private const val DEFAULT_SIZE = 2

    /** Which step of [HomeSteps] Home is at; pinching apart goes up a step, together down one. */
    var step by androidx.compose.runtime.mutableIntStateOf(DEFAULT_SIZE + 2)
        private set

    val view: HomeView get() = HomeSteps.view(step, SIZES.size)

    private val size: Int get() = HomeSteps.size(step, SIZES.size, DEFAULT_SIZE)

    /** The size chosen for each card in the Cards view, by section id. Cards not in it are M. */
    var cardSizes by mutableStateOf(emptyMap<String, CardSize>())
        private set

    /** How big the card of section [id] is drawn in the view Home shows. */
    fun cardSize(id: String): CardSize = HomeSteps.card(view, id, chosenSize(id))

    /** A cloud without a size of its own has the one its section was given while the clouds were still one block. */
    private fun chosenSize(id: String): CardSize? = cardSizes[id] ?: if (id.startsWith("$CLOUD:")) cardSizes[CLOUD] else null

    fun setCardSize(context: Context, id: String, size: CardSize, ids: List<String>) {
        // Only the Cards view draws each card at its own size: Tiles and Large give every card theirs, and Lines has
        // no cards. A size picked for one card used to change nothing there. Now Home goes to Cards, every other
        // card keeping the size it had on screen, at the same zoom.
        val was = view
        if (was != HomeView.CARDS) {
            cardSizes = HomeSteps.keptSizes(was, ids, cardSizes)
            setStep(context, this.size + 2)
        }
        cardSizes = cardSizes + (id to size)
        prefs(context).edit().putString("card.sizes", cardSizes.entries.joinToString("|") { "${it.key}=${it.value.name}" }).apply()
    }

    /** Badges to a row on Home's cards: larger steps have fewer, larger ones. */
    val columns: Int get() = SIZES[size].first

    /** How much the cards' text, badges and tiles are enlarged or reduced at this step. */
    val zoom: Float get() = SIZES[size].second

    fun setStep(context: Context, value: Int) {
        val n = value.coerceIn(0, HomeSteps.last(SIZES.size))
        if (n == step) return
        step = n
        prefs(context).edit().putInt("step", n).apply()
    }

    /** How big a badge is at the current number to a row. */
    val badge: androidx.compose.ui.unit.Dp
        get() = when (columns) {
            3 -> androidx.compose.ui.unit.Dp(66f)
            5 -> androidx.compose.ui.unit.Dp(46f)
            else -> androidx.compose.ui.unit.Dp(54f)
        }

    private fun save(context: Context, key: String, value: PartOrder) {
        prefs(context).edit()
            .putString("$key.order", value.order.joinToString("|"))
            .putString("$key.hidden", value.hidden.joinToString("|"))
            .apply()
    }

    fun setSections(context: Context, value: PartOrder) { sections = value; save(context, "sections", value) }
    fun setCategories(context: Context, value: PartOrder) { categories = value; save(context, "categories", value) }
    fun setShortcuts(context: Context, value: PartOrder) { shortcuts = value; save(context, "shortcuts", value) }

    fun reset(context: Context) {
        setSections(context, PartOrder())
        setCategories(context, PartOrder())
        setShortcuts(context, PartOrder())
    }
}

/**
 * Arrange Home in a sheet: drag a row by its handle (or hold the row) to move it, tap the eye to show or hide
 * it. Hidden rows stay in the list, dimmed, so they can be brought back. Changes show on Home at once.
 * TalkBack offers "Move up" and "Move down" on each row instead of dragging.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ArrangeHomeDialog(categories: List<HomePart>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = app.strata.skin.LocalSkin.current.colors
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Arrange the categories", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { HomeArrange.setCategories(context, PartOrder()) }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Done") }
            }
            app.strata.ui.ArrangeHint(showHide = true, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
            PartList("Categories", categories, HomeArrange.categories) { HomeArrange.setCategories(context, it) }
            androidx.compose.foundation.layout.Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun PartList(title: String, parts: List<HomePart>, order: PartOrder, onChange: (PartOrder) -> Unit) {
    val colors = app.strata.skin.LocalSkin.current.colors
    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.accent, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
    val ids = parts.map { it.id }
    val sorted = order.sorted(parts) { it.id }
    app.strata.ui.ArrangeList(
        items = sorted,
        idOf = { it.id },
        label = { it.label },
        onMove = { from, to -> onChange(order.moved(ids, sorted[from].id, to - from)) },
        shown = { it.id !in order.hidden },
        onShow = { part, show -> onChange(order.shown(part.id, show)) },
        note = { if (it.id in order.hidden) "Hidden from Home" else null },
    )
}
