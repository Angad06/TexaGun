package dev.lelonio.square.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.random.Random

/** A player whose shuffled queue can be saved and put back as it was, not drawn again. */
interface KeepsShuffle {
    /** The queue's own order as indices into the shuffled one, or null when not shuffled. */
    val unshuffledOrder: List<Int>?

    /** Shuffle on, for a queue just loaded already in its shuffled order; [order] is each item's place unshuffled. */
    fun restoreShuffle(order: List<Int>)
}

/**
 * Physical-timeline shuffle controller for ExoPlayer-backed players.
 *
 * Media3's [androidx.media3.session.MediaSessionLegacyStub] translates the
 * player's raw timeline indices directly into Android Auto's queue without
 * walking `ShuffleOrder`, so virtual shuffle orders leave Android Auto and
 * Bluetooth AVRCP showing the original unshuffled playlist. Reordering the
 * timeline itself around the active track (matching [PlayQueue]) keeps one
 * canonical queue across the phone UI, Android Auto, AVRCP, and Automix.
 */
@OptIn(UnstableApi::class)
internal class ExoShuffleController {

    private var nextId = 1L
    private val entries = mutableListOf<Long>()
    private var unshuffledOrder: List<Long>? = null

    var enabled: Boolean = false
        private set

    fun onSingleItemSet() {
        val id = nextId++
        entries.clear()
        entries.add(id)
        unshuffledOrder = if (enabled) listOf(id) else null
    }

    fun planSetMediaItems(
        count: Int,
        startIndex: Int,
        random: Random = Random,
    ): Pair<List<Int>, Int> {
        val ids = List(count) { nextId++ }
        if (!enabled || count < 2) {
            entries.clear()
            entries.addAll(ids)
            unshuffledOrder = if (enabled) ids else null
            val safeStart = if (count == 0) 0 else startIndex.coerceIn(0, count - 1)
            return (0 until count).toList() to safeStart
        }

        val cur = startIndex.coerceIn(0, count - 1)
        unshuffledOrder = ids
        val perm = ShuffleOrders.startingAt(cur, count, random)
        entries.clear()
        perm.forEach { entries.add(ids[it]) }
        return perm to 0
    }

    fun prepareSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        random: Random = Random,
    ): Pair<List<MediaItem>, Int> {
        val (perm, newStart) = planSetMediaItems(mediaItems.size, startIndex, random)
        return perm.map { mediaItems[it] } to newStart
    }

    /**
     * Whether [items] is the shuffled queue already loaded: a session resuming hands the player back
     * its own queue, which is not a new one to shuffle.
     */
    fun holds(player: Player, items: List<MediaItem>): Boolean =
        enabled && entries.size == items.size && player.mediaItemCount == items.size &&
            items.indices.all { player.getMediaItemAt(it).mediaId == items[it].mediaId }

    /** See [KeepsShuffle.restoreShuffle]. */
    fun restore(order: List<Int>) {
        if (enabled || order.size != entries.size) return
        enabled = true
        unshuffledOrder = order.indices.sortedBy { order[it] }.map { entries[it] }
    }

    /** See [KeepsShuffle.unshuffledOrder]. */
    fun unshuffled(): List<Int>? {
        val saved = unshuffledOrder ?: return null
        val indexById = HashMap<Long, Int>(entries.size)
        entries.forEachIndexed { idx, id -> indexById[id] = idx }
        val known = saved.toHashSet()
        val result = ArrayList<Int>(entries.size)
        saved.forEach { id -> indexById[id]?.let(result::add) }
        entries.forEachIndexed { idx, id ->
            if (id in known) return@forEachIndexed
            val beforeIdx = idx - 1
            val insertAt = if (beforeIdx < 0) 0 else (result.indexOf(beforeIdx) + 1).coerceIn(0, result.size)
            result.add(insertAt, idx)
        }
        return result
    }

    fun planToggle(
        newEnabled: Boolean,
        currentIndex: Int,
        count: Int,
        isQueuedAt: (Int) -> Boolean,
        random: Random = Random,
    ): Pair<List<Int>, Int>? {
        if (newEnabled == enabled) return null
        enabled = newEnabled

        if (entries.size != count) {
            entries.clear()
            repeat(count) { entries.add(nextId++) }
            if (!newEnabled) unshuffledOrder = null
        }

        if (count < 2) {
            unshuffledOrder = if (enabled) entries.toList() else null
            val safeCur = if (count == 0) 0 else currentIndex.coerceIn(0, count - 1)
            return (0 until count).toList() to safeCur
        }

        val cur = currentIndex.coerceIn(0, count - 1)
        val perm: List<Int>
        val newCur: Int

        if (enabled) {
            unshuffledOrder = entries.toList()
            val queued = mutableListOf<Int>()
            var at = cur + 1
            while (at < count && isQueuedAt(at)) {
                queued += at++
            }
            val pinned = HashSet<Int>(queued.size + 1).apply {
                add(cur)
                addAll(queued)
            }
            val rest = (0 until count).filter { it !in pinned }.shuffled(random)
            perm = ArrayList<Int>(count).apply {
                add(cur)
                addAll(queued)
                addAll(rest)
            }
            newCur = 0
        } else {
            perm = unshuffled() ?: (0 until count).toList()
            unshuffledOrder = null
            newCur = perm.indexOf(cur).coerceAtLeast(0)
        }

        val oldEntries = entries.toList()
        entries.clear()
        perm.forEach { entries.add(oldEntries[it]) }
        return perm to newCur
    }

    fun planAddAfter(
        at: Int,
        addedCount: Int,
        currentIndex: Int,
        totalAfterAdd: Int,
        allQueued: Boolean,
        isQueuedAt: (Int) -> Boolean,
        random: Random = Random,
    ): Pair<List<Int>, Int>? {
        if (addedCount <= 0) return null
        val totalBefore = totalAfterAdd - addedCount
        if (entries.size != totalBefore) {
            entries.clear()
            repeat(totalBefore) { entries.add(nextId++) }
        }
        val insertAt = at.coerceIn(0, entries.size)
        val newIds = List(addedCount) { nextId++ }
        entries.addAll(insertAt, newIds)

        if (!enabled || allQueued || totalAfterAdd <= addedCount) {
            return null
        }

        val cur = currentIndex.coerceIn(0, totalAfterAdd - 1)
        val addedRange = insertAt until (insertAt + addedCount)
        val existing = (0 until totalAfterAdd).filter { it !in addedRange }
        val curPosInExisting = existing.indexOf(cur).coerceAtLeast(0)
        var insertFloor = curPosInExisting + 1
        while (insertFloor < existing.size && isQueuedAt(existing[insertFloor])) {
            insertFloor++
        }

        val perm = existing.toMutableList()
        for (addedIdx in addedRange) {
            val target = random.nextInt(insertFloor, perm.size + 1)
            perm.add(target, addedIdx)
        }

        val oldEntries = entries.toList()
        entries.clear()
        perm.forEach { entries.add(oldEntries[it]) }
        val newCur = perm.indexOf(cur).coerceAtLeast(0)
        return perm to newCur
    }

    fun onItemsRemoved(fromIndex: Int, toIndex: Int) {
        val from = fromIndex.coerceIn(0, entries.size)
        val to = toIndex.coerceIn(from, entries.size)
        if (from < to) entries.subList(from, to).clear()
    }

    fun onItemsMoved(fromIndex: Int, toIndex: Int, newIndex: Int) {
        val from = fromIndex.coerceIn(0, entries.size)
        val to = toIndex.coerceIn(from, entries.size)
        if (from == to) return
        val moved = ArrayList(entries.subList(from, to))
        entries.subList(from, to).clear()
        entries.addAll(newIndex.coerceIn(0, entries.size), moved)
    }

    fun onItemsReplaced(fromIndex: Int, toIndex: Int, newCount: Int) {
        val from = fromIndex.coerceIn(0, entries.size)
        val to = toIndex.coerceIn(from, entries.size)
        entries.subList(from, to).clear()
        entries.addAll(from, List(newCount) { nextId++ })
    }

    fun onCleared() {
        entries.clear()
        unshuffledOrder = null
    }

    fun setEnabled(
        exo: ExoPlayer,
        newEnabled: Boolean,
        random: Random = Random,
    ): Boolean {
        if (exo.shuffleModeEnabled) exo.shuffleModeEnabled = false
        val count = exo.mediaItemCount
        val cur = if (count == 0) 0 else exo.currentMediaItemIndex.coerceIn(0, count - 1)
        val plan = planToggle(
            newEnabled = newEnabled,
            currentIndex = cur,
            count = count,
            isQueuedAt = { ShuffleOrders.isQueued(exo.getMediaItemAt(it)) },
            random = random,
        ) ?: return false

        applyReorder(exo, plan.first, cur, plan.second)
        return true
    }

    fun onItemsAdded(
        exo: ExoPlayer,
        at: Int,
        items: List<MediaItem>,
        random: Random = Random,
    ) {
        if (items.isEmpty()) return
        val total = exo.mediaItemCount
        val cur = if (total == 0) 0 else exo.currentMediaItemIndex.coerceIn(0, total - 1)
        val plan = planAddAfter(
            at = at,
            addedCount = items.size,
            currentIndex = cur,
            totalAfterAdd = total,
            allQueued = items.all(ShuffleOrders::isQueued),
            isQueuedAt = { ShuffleOrders.isQueued(exo.getMediaItemAt(it)) },
            random = random,
        )
        if (plan != null) {
            applyReorder(exo, plan.first, cur, plan.second)
        }
    }

    fun applyReorder(
        exo: ExoPlayer,
        perm: List<Int>,
        cur: Int,
        newCur: Int,
    ) {
        if (exo.shuffleModeEnabled) exo.shuffleModeEnabled = false
        val count = exo.mediaItemCount
        if (count < 2 || perm.size != count || cur !in 0 until count || newCur !in 0 until count) return
        val identity = (0 until count).toList()
        if (perm == identity) return

        val currentItems = (0 until count).map(exo::getMediaItemAt)
        val reordered = perm.map { currentItems[it] }

        // Keep the active track untouched so playback never glitches or restarts.
        if (cur + 1 < count) exo.removeMediaItems(cur + 1, count)
        if (cur > 0) exo.removeMediaItems(0, cur)
        if (newCur > 0) exo.addMediaItems(0, reordered.subList(0, newCur))
        if (newCur + 1 < reordered.size) {
            exo.addMediaItems(newCur + 1, reordered.subList(newCur + 1, reordered.size))
        }
    }
}
