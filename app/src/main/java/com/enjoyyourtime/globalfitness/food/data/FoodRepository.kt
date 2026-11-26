package com.enjoyyourtime.globalfitness.food.data

import com.enjoyyourtime.globalfitness.food.barcode.BarcodeReader
import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import com.enjoyyourtime.globalfitness.training.data.ChangeOrigin
import com.enjoyyourtime.globalfitness.training.model.Tombstone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Single source of truth of the food log, like the training repository: loaded into memory at start,
 * writes go to the [FoodStore] on [io] (serialized by a mutex) and then update the StateFlows. Every
 * write bumps `updatedAt` past the version it replaced (deletions too), so the cloud backup can
 * decide by last writer wins.
 */
class FoodRepository(
    private val store: FoodStore,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val mutex = Mutex()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val _entries = MutableStateFlow<List<FoodEntry>>(emptyList())

    /** Every entry, oldest first (by the time it was eaten). */
    val entries: StateFlow<List<FoodEntry>> = _entries.asStateFlow()

    private val _customFoods = MutableStateFlow<List<CustomFood>>(emptyList())

    /** The user's own foods and the products found by barcode. */
    val customFoods: StateFlow<List<CustomFood>> = _customFoods.asStateFlow()

    private val _water = MutableStateFlow<List<WaterEntry>>(emptyList())

    /** Every drink of water, oldest first. */
    val water: StateFlow<List<WaterEntry>> = _water.asStateFlow()

    private val _savedMeals = MutableStateFlow<List<SavedMeal>>(emptyList())

    /** The meals the user saved to add them again in one tap, oldest first. */
    val savedMeals: StateFlow<List<SavedMeal>> = _savedMeals.asStateFlow()

    private val _remoteVersions = MutableStateFlow(FoodVersions())

    /**
     * Entries and drinks as they last arrived from the cloud backup in this process (id → updatedAt,
     * in [FoodVersions.entries] and [FoodVersions.water]): the achievements file what they reach
     * without a celebration (the phone that logged them had it). A local edit gives the item another
     * version, which is this phone's again. Updated before [entries] and [water]: read after them, it
     * always covers the lists just read.
     */
    val remoteVersions: StateFlow<FoodVersions> = _remoteVersions.asStateFlow()

    /** Saved meals food.db holds that this version cannot read: never shown, uploaded nor replaced. */
    @Volatile
    private var unreadableMeals: Set<String> = emptySet()

    private val _changes = MutableSharedFlow<ChangeOrigin>(extraBufferCapacity = 16)

    /** Emitted after every successful write. */
    val changes: SharedFlow<ChangeOrigin> = _changes.asSharedFlow()

    init {
        scope.launch {
            mutex.withLock {
                try {
                    val (entries, foods, water) = withContext(io) { Triple(store.loadEntries(), store.loadCustomFoods(), store.loadWater()) }
                    val saved = withContext(io) { store.loadSavedMeals() }
                    _entries.value = sorted(entries)
                    _customFoods.value = foods
                    _water.value = sortedWater(water)
                    _savedMeals.value = sortedMeals(saved.meals)
                    unreadableMeals = saved.unreadable
                    _loaded.value = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _loadError.value = e.message.orEmpty()
                }
            }
        }
    }

    /** Waits for food.db; throws at once (and for every write) when it could not be opened. */
    suspend fun awaitLoaded() {
        combine(loaded, loadError) { done, error -> done || error != null }.first { it }
        loadError.value?.let { throw IllegalStateException("Could not open the food database" + it.takeIf(String::isNotBlank)?.let { d -> ": $d" }.orEmpty()) }
    }

    private val photoUsers = CopyOnWriteArrayList<(String) -> Boolean>()

    /**
     * Registers what else still needs meal photos no entry uses (the screens: an "Undo" offered, the
     * photo being logged, a save in flight). Close the result to unregister. [inUse] is called from
     * any thread.
     */
    fun registerPhotoUser(inUse: (String) -> Boolean): AutoCloseable {
        photoUsers += inUse
        return AutoCloseable { photoUsers -= inUse }
    }

    /** An entry uses the photo file [name], or a registered user still needs it: it must not be deleted. */
    fun photoInUse(name: String): Boolean = _entries.value.any { it.photo == name } || photoUsers.any { it(name) }

    /**
     * Runs a write: the database, the StateFlows and the change event happen together or not at all.
     * The wait for the write lock stays cancellable (a caller with a time limit is never stuck behind a
     * long cloud apply, and writes nothing); what runs under the lock is not (a screen closed mid-write
     * would otherwise leave food.db changed while memory, the cloud backup and Health Connect never hear of it).
     */
    private suspend fun <T> write(origin: ChangeOrigin = ChangeOrigin.LOCAL, block: suspend () -> T): T {
        awaitLoaded()
        return mutex.withLock {
            withContext(NonCancellable) {
                val result = block()
                _changes.tryEmit(origin)
                result
            }
        }
    }

    fun entry(id: String): FoodEntry? = _entries.value.firstOrNull { it.id == id }

    fun customFood(id: String): CustomFood? = _customFoods.value.firstOrNull { it.id == id }

    /** The cached product of [barcode] (the most recently updated one if there are several), whatever its GTIN form. */
    fun customFoodByBarcode(barcode: String): CustomFood? {
        val code = BarcodeReader.canonical(barcode)
        return _customFoods.value.filter { it.barcode != null && BarcodeReader.canonical(it.barcode) == code }.maxByOrNull { it.updatedAt }
    }

    // ---- entries ----------------------------------------------------------------------------

    /** Stores a new entry ([draft]'s id, createdAt and updatedAt are assigned here). */
    suspend fun addEntry(draft: FoodEntry): FoodEntry = write {
        val now = clock()
        val entry = draft.copy(id = newId(), createdAt = now, updatedAt = now, name = draft.name.trim())
        withContext(io) { store.upsertEntry(entry) }
        _entries.value = sorted(_entries.value + entry)
        entry
    }

    /** Applies [transform] and stores the result with a new updatedAt; null when the entry no longer exists. */
    suspend fun updateEntry(id: String, transform: (FoodEntry) -> FoodEntry): FoodEntry? = write {
        val current = _entries.value.firstOrNull { it.id == id } ?: return@write null
        val changed = transform(current)
        if (changed == current) return@write current
        val stored = changed.copy(id = id, name = changed.name.trim(), createdAt = current.createdAt, updatedAt = maxOf(clock(), current.updatedAt + 1))
        withContext(io) { store.upsertEntry(stored) }
        _entries.value = sorted(_entries.value.map { if (it.id == id) stored else it })
        stored
    }

    /** Deletes the entry; returns it (for "Undo") or null when it was already gone. */
    suspend fun deleteEntry(id: String): FoodEntry? = write {
        val current = _entries.value.firstOrNull { it.id == id } ?: return@write null
        withContext(io) { store.deleteEntry(id, deletedAt(current.updatedAt)) }
        _entries.value = _entries.value.filterNot { it.id == id }
        current
    }

    /** "Undo" of [deleteEntry]: the same entry comes back, newer than its tombstone. */
    suspend fun restoreEntry(entry: FoodEntry): FoodEntry = write {
        val stored = entry.copy(updatedAt = maxOf(clock(), entry.updatedAt + 2))
        withContext(io) { store.upsertEntry(stored) }
        _entries.value = sorted(_entries.value.filterNot { it.id == entry.id } + stored)
        stored
    }

    /**
     * Stores new entries together (one transaction: a meal or a day copied, a saved meal added); ids,
     * createdAt and updatedAt are assigned here, in the order given.
     */
    suspend fun addEntries(drafts: List<FoodEntry>): List<FoodEntry> = write {
        if (drafts.isEmpty()) return@write emptyList()
        val now = clock()
        val added = drafts.map { it.copy(id = newId(), createdAt = now, updatedAt = now, name = it.name.trim()) }
        withContext(io) { store.applyBatch(FoodBatch(upsertEntries = added)) }
        _entries.value = sorted(_entries.value + added)
        added
    }

    /** Deletes the entries together (one transaction: the "Undo" of [addEntries]); returns those that were still there. */
    suspend fun deleteEntries(ids: Collection<String>): List<FoodEntry> = write {
        val wanted = ids.toHashSet()
        val gone = _entries.value.filter { it.id in wanted }
        if (gone.isEmpty()) return@write emptyList()
        withContext(io) { store.deleteEntries(gone.map { it.id }, deletedAt(gone.maxOf { it.updatedAt })) }
        val removed = gone.mapTo(HashSet()) { it.id }
        _entries.value = _entries.value.filterNot { it.id in removed }
        gone
    }

    // ---- saved meals ------------------------------------------------------------------------

    fun savedMeal(id: String): SavedMeal? = _savedMeals.value.firstOrNull { it.id == id }

    /** Stores a new saved meal (id and times assigned here); see [SavedMeal]'s limits. */
    suspend fun addSavedMeal(name: String, items: List<SavedMealItem>): SavedMeal = write {
        val now = clock()
        val meal = checked(SavedMeal(newId(), name, items, createdAt = now, updatedAt = now))
        require(meal.id !in unreadableMeals) { "That id belongs to a saved meal this version cannot read" }
        require(_savedMeals.value.size < SavedMeal.MAX_MEALS) { "Too many saved meals" }
        withContext(io) { store.upsertSavedMeal(meal) }
        _savedMeals.value = sortedMeals(_savedMeals.value + meal)
        meal
    }

    /** Applies [transform] (a new name, items removed or changed) and stores it with a new updatedAt; null when it no longer exists. */
    suspend fun updateSavedMeal(id: String, transform: (SavedMeal) -> SavedMeal): SavedMeal? = write {
        val current = _savedMeals.value.firstOrNull { it.id == id } ?: return@write null
        val changed = transform(current).let { it.copy(name = it.name.trim()) }
        if (changed == current) return@write current
        val stored = checked(changed.copy(id = id, createdAt = current.createdAt, updatedAt = maxOf(clock(), current.updatedAt + 1)))
        withContext(io) { store.upsertSavedMeal(stored) }
        _savedMeals.value = sortedMeals(_savedMeals.value.map { if (it.id == id) stored else it })
        stored
    }

    /** Deletes the saved meal; returns it, or null when it was already gone. */
    suspend fun deleteSavedMeal(id: String): SavedMeal? = write {
        val current = _savedMeals.value.firstOrNull { it.id == id } ?: return@write null
        withContext(io) { store.deleteSavedMeal(id, deletedAt(current.updatedAt)) }
        _savedMeals.value = _savedMeals.value.filterNot { it.id == id }
        current
    }

    /** A saved meal within its limits: a name (trimmed), one to [SavedMeal.MAX_ITEMS] foods with a positive amount. */
    private fun checked(m: SavedMeal): SavedMeal {
        val name = m.name.trim()
        require(name.isNotEmpty() && SavedMeal.nameLength(name) <= SavedMeal.MAX_NAME) { "A saved meal needs a name of at most ${SavedMeal.MAX_NAME} characters" }
        require(m.items.size in 1..SavedMeal.MAX_ITEMS) { "A saved meal holds 1 to ${SavedMeal.MAX_ITEMS} foods" }
        require(m.items.all { it.amount > 0 && it.amount.isFinite() && it.name.isNotBlank() }) { "Every food of a saved meal has a name and a positive amount" }
        return m.copy(name = name)
    }

    // ---- custom foods -----------------------------------------------------------------------

    /** Stores a new custom food (or cached product); id and times assigned here. */
    suspend fun addCustomFood(draft: CustomFood): CustomFood = write {
        val now = clock()
        val food = draft.copy(id = newId(), name = draft.name.trim(), createdAt = now, updatedAt = now)
        withContext(io) { store.upsertCustomFood(food) }
        _customFoods.value = _customFoods.value + food
        food
    }

    /**
     * Applies [transform] and stores the result with a new updatedAt, unless only what this phone keeps
     * for itself changed (a product asked again that is still the same, its photo: no new version,
     * nothing to back up).
     */
    suspend fun updateCustomFood(id: String, transform: (CustomFood) -> CustomFood): CustomFood? = write {
        val current = _customFoods.value.firstOrNull { it.id == id } ?: return@write null
        val changed = transform(current).let { it.copy(name = it.name.trim()) }
        if (changed == current) return@write current
        val newVersion = changed.withLocalOf(current) != current
        val updatedAt = if (newVersion) maxOf(clock(), current.updatedAt + 1) else current.updatedAt
        val stored = changed.copy(id = id, createdAt = current.createdAt, updatedAt = updatedAt)
        withContext(io) { store.upsertCustomFood(stored) }
        _customFoods.value = _customFoods.value.map { if (it.id == id) stored else it }
        stored
    }

    suspend fun deleteCustomFood(id: String) = write {
        val current = _customFoods.value.firstOrNull { it.id == id } ?: return@write
        withContext(io) { store.deleteCustomFood(id, deletedAt(current.updatedAt)) }
        _customFoods.value = _customFoods.value.filterNot { it.id == id }
    }

    // ---- water -------------------------------------------------------------------------------

    fun waterEntry(id: String): WaterEntry? = _water.value.firstOrNull { it.id == id }

    /** Stores a drink of [ml] millilitres drunk at [at] in the zone of [zoneOffsetSeconds] (id and times assigned here). */
    suspend fun addWater(ml: Int, at: Long, zoneOffsetSeconds: Int): WaterEntry = write {
        require(ml > 0) { "A drink has a positive volume" }
        val now = clock()
        val entry = WaterEntry(newId(), at, zoneOffsetSeconds, ml, createdAt = now, updatedAt = now)
        withContext(io) { store.upsertWater(entry) }
        _water.value = sortedWater(_water.value + entry)
        entry
    }

    /** Deletes the drink; returns it (for "Undo") or null when it was already gone. */
    suspend fun deleteWater(id: String): WaterEntry? = write {
        val current = _water.value.firstOrNull { it.id == id } ?: return@write null
        withContext(io) { store.deleteWater(id, deletedAt(current.updatedAt)) }
        _water.value = _water.value.filterNot { it.id == id }
        current
    }

    /**
     * "Undo" of [deleteWater]: the same drink comes back, strictly newer than its tombstone (made at or
     * before now: a tie would let an uploaded tombstone win the merge).
     */
    suspend fun restoreWater(entry: WaterEntry): WaterEntry = write {
        val stored = entry.copy(updatedAt = maxOf(clock() + 1, entry.updatedAt + 2))
        withContext(io) { store.upsertWater(stored) }
        _water.value = sortedWater(_water.value.filterNot { it.id == entry.id } + stored)
        stored
    }

    suspend fun waterLedger(): Map<String, ExportLedgerEntry> = withContext(io) { store.loadWaterLedger() }

    suspend fun putWaterLedger(entries: Collection<ExportLedgerEntry>) = withContext(io) { store.putWaterLedger(entries) }

    suspend fun removeWaterLedger(ids: Collection<String>) = withContext(io) { store.removeWaterLedger(ids) }

    /** Never older than the deleted version (see the training repository): the backup never brings it back. */
    private fun deletedAt(updatedAt: Long): Long = maxOf(clock(), updatedAt + 1)

    // ---- Health Connect ledger --------------------------------------------------------------

    suspend fun exportLedger(): Map<String, ExportLedgerEntry> = withContext(io) { store.loadExportLedger() }

    suspend fun putExportLedger(entries: Collection<ExportLedgerEntry>) = withContext(io) { store.putExportLedger(entries) }

    suspend fun removeExportLedger(ids: Collection<String>) = withContext(io) { store.removeExportLedger(ids) }

    // ---- cloud backup -----------------------------------------------------------------------

    suspend fun tombstones(): List<Tombstone> {
        awaitLoaded()
        return mutex.withLock { withContext(io) { store.loadTombstones() } }
    }

    /**
     * Entries, foods and tombstones read together under the write lock: an item deleted between
     * separate reads would be neither in the list nor among the tombstones, and the cloud would bring it back.
     */
    suspend fun snapshot(): FoodSnapshot {
        awaitLoaded()
        return mutex.withLock {
            val tombstones = withContext(io) { store.loadTombstones() }
            FoodSnapshot(_entries.value, _customFoods.value, tombstones, _water.value, _savedMeals.value, unreadableMeals)
        }
    }

    suspend fun dropTombstones(tombstones: Collection<Tombstone>) {
        if (tombstones.isEmpty()) return
        awaitLoaded()
        mutex.withLock { withContext(io) { store.dropTombstones(tombstones) } }
    }

    /**
     * Applies cloud changes read a while ago: items whose local copy changed since [seen] are left out
     * (checked under the write lock, so an edit made during the sync is never overwritten). An entry
     * from the cloud keeps this phone's photo (photos are never uploaded). Returns what was applied
     * and the photo files of the removed entries that no remaining entry uses.
     */
    suspend fun applyRemoteIfUnchanged(batch: FoodBatch, seen: FoodVersions): Pair<FoodBatch, List<String>> {
        if (batch.isEmpty) return batch to emptyList()
        return write(ChangeOrigin.CLOUD) {
            val entries = _entries.value.associateBy { it.id }
            val foods = _customFoods.value.associateBy { it.id }
            val water = _water.value.associateBy { it.id }
            val saved = _savedMeals.value.associateBy { it.id }
            val safe = FoodBatch(
                upsertEntries = batch.upsertEntries.filter { entries[it.id]?.updatedAt == seen.entries[it.id] }
                    .map { e -> e.copy(photo = entries[e.id]?.photo) },
                removeEntries = batch.removeEntries.filter { entries[it]?.updatedAt == seen.entries[it] },
                // A product from the cloud keeps when this phone last asked Open Food Facts about it, and its photo.
                upsertCustomFoods = batch.upsertCustomFoods.filter { foods[it.id]?.updatedAt == seen.customFoods[it.id] }
                    .map { f -> f.withLocalOf(foods[f.id]) },
                removeCustomFoods = batch.removeCustomFoods.filter { foods[it]?.updatedAt == seen.customFoods[it] },
                upsertWater = batch.upsertWater.filter { water[it.id]?.updatedAt == seen.water[it.id] },
                removeWater = batch.removeWater.filter { water[it]?.updatedAt == seen.water[it] },
                // A row this version cannot read stays as it is (the version that wrote it reads it); a meal without foods is never stored.
                upsertSavedMeals = batch.upsertSavedMeals.filter { saved[it.id]?.updatedAt == seen.savedMeals[it.id] && it.id !in unreadableMeals && it.items.isNotEmpty() },
                removeSavedMeals = batch.removeSavedMeals.filter { saved[it]?.updatedAt == seen.savedMeals[it] && it !in unreadableMeals },
            )
            if (safe.isEmpty) return@write safe to emptyList()
            withContext(io) { store.applyBatch(safe) }
            val removed = safe.removeEntries.toSet()
            val upserted = safe.upsertEntries.associateBy { it.id }
            val removedWater = safe.removeWater.toSet()
            val upsertedWater = safe.upsertWater.associateBy { it.id }
            _remoteVersions.value.let { r ->
                _remoteVersions.value = r.copy(
                    entries = r.entries - removed + upserted.mapValues { it.value.updatedAt },
                    water = r.water - removedWater + upsertedWater.mapValues { it.value.updatedAt },
                )
            }
            _entries.value = sorted(_entries.value.filterNot { it.id in removed || it.id in upserted } + upserted.values.filterNot { it.id in removed })
            // The foods of one plate share its photo: only a photo nothing else needs goes.
            val photos = safe.removeEntries.mapNotNull { entries[it]?.photo }.distinct().filterNot(::photoInUse)
            val removedFoods = safe.removeCustomFoods.toSet()
            val upsertedFoods = safe.upsertCustomFoods.associateBy { it.id }
            _customFoods.value = _customFoods.value.filterNot { it.id in removedFoods || it.id in upsertedFoods } +
                upsertedFoods.values.filterNot { it.id in removedFoods }
            _water.value = sortedWater(_water.value.filterNot { it.id in removedWater || it.id in upsertedWater } + upsertedWater.values.filterNot { it.id in removedWater })
            val removedMeals = safe.removeSavedMeals.toSet()
            val upsertedMeals = safe.upsertSavedMeals.associateBy { it.id }
            _savedMeals.value = sortedMeals(_savedMeals.value.filterNot { it.id in removedMeals || it.id in upsertedMeals } + upsertedMeals.values.filterNot { it.id in removedMeals })
            safe to photos
        }
    }

    private fun sorted(list: List<FoodEntry>) = list.sortedWith(compareBy({ it.eatenAt }, { it.id }))

    private fun sortedMeals(list: List<SavedMeal>) = list.sortedWith(compareBy({ it.createdAt }, { it.id }))

    private fun sortedWater(list: List<WaterEntry>) = list.sortedWith(compareBy({ it.drunkAt }, { it.id }))
}
