package com.enjoyyourtime.globalfitness.health

import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.HydrationRecord
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.UiText
import com.enjoyyourtime.globalfitness.food.data.ExportLedgerEntry
import com.enjoyyourtime.globalfitness.food.data.FoodRepository
import com.enjoyyourtime.globalfitness.food.data.FoodSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Saves the drinks of water to Health Connect, one `HydrationRecord` per drink ([WaterExportPlanner]),
 * and deletes a drink's record when the drink is deleted (here or on another phone). Works like
 * [FoodExporter] (debounced runs, the same back-off, its own switch and ledger); needs only the
 * hydration write permission and never reads hydration. Without Health Connect or the permission it
 * does nothing: the water log keeps working on the phone.
 */
class WaterExporter(
    private val gateway: HealthConnectGateway,
    private val repository: FoodRepository,
    private val settings: FoodSettings,
    private val scope: CoroutineScope,
    /** This install's id (see [ExportLedgerEntry.device]). */
    private val installId: () -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(FoodExportState())

    /** Drinks of this app in Health Connect after the last run, and the last error. */
    val state: StateFlow<FoodExportState> = _state.asStateFlow()

    /** null until the switch is touched, which means on once the permission is granted. */
    val choice: StateFlow<Boolean?> get() = settings.waterHealthExportChoice

    @Volatile
    private var failures = 0

    @Volatile
    private var retryAt = 0L

    fun start() {
        scope.launch {
            combine(repository.loaded, repository.water, settings.waterHealthExportChoice, gateway.granted) { loaded, _, _, granted ->
                loaded && HealthPermissions.canExportWater(granted)
            }.collectLatest { ready ->
                if (!ready) return@collectLatest
                delay(DEBOUNCE_MS)
                run()
            }
        }
    }

    fun onForeground() {
        scope.launch { run() }
    }

    fun setEnabled(enabled: Boolean) = settings.setWaterHealthExport(enabled)

    private suspend fun run() {
        if (clock() < retryAt) return
        try {
            reconcile()
            failures = 0
            retryAt = 0L
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Health Connect water export failed", e)
            failures++
            retryAt = clock() + WorkoutExporter.backoffMs(failures, WorkoutExporter.isRateLimit(e))
            _state.update { it.copy(error = UiText.res(R.string.hc_export_failed, HealthSync.describe(e))) }
        }
    }

    private suspend fun reconcile() = withContext(io) {
        mutex.withLock {
            if (!repository.loaded.value) return@withLock
            if (!HealthPermissions.canExportWater(gateway.granted.value)) {
                _state.update { it.copy(error = null) }
                return@withLock
            }
            val client = gateway.client() ?: return@withLock
            val device = installId()
            val ledger = repository.waterLedger().filterValues { it.device == device }
            val enabled = HealthSettings.exportEnabled(settings.waterHealthExportChoice.value, canExport = true)
            val plan = WaterExportPlanner.plan(repository.water.value, ledger, enabled)
            if (!plan.isEmpty) execute(client, plan, device)
            _state.value = FoodExportState(savedCount = plan.savedCount)
        }
    }

    private suspend fun execute(client: HealthConnectClient, plan: WaterExportPlan, device: String) {
        for (chunk in plan.deletes.chunked(DELETE_CHUNK)) {
            // Deleting a client id Health Connect does not have is a no-op.
            client.deleteRecords(HydrationRecord::class, emptyList(), chunk.map(WaterExportPlanner::clientRecordId))
            repository.removeWaterLedger(chunk)
        }
        val now = clock()
        for (chunk in plan.writes.chunked(WRITE_CHUNK)) {
            val written = try {
                val ids = client.insertRecords(chunk.map(WaterExportPlanner::buildRecord)).recordIdsList
                chunk.mapIndexed { i, p -> ExportLedgerEntry(p.entryId, p.version, ids.getOrNull(i), now, device) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (WorkoutExporter.isTransient(e)) throw e
                // One record Health Connect refuses must not hold back the others (as for the meals).
                Log.w(TAG, "Health Connect rejected ${chunk.size} drinks at once, writing them one by one", e)
                chunk.map { p ->
                    val id = try {
                        client.insertRecords(listOf(WaterExportPlanner.buildRecord(p))).recordIdsList.firstOrNull()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (WorkoutExporter.isTransient(e)) throw e
                        Log.w(TAG, "Health Connect rejected drink ${p.entryId}; skipped until it changes", e)
                        null
                    }
                    ExportLedgerEntry(p.entryId, p.version, id, now, device)
                }
            }
            repository.putWaterLedger(written)
        }
    }

    private companion object {
        const val TAG = "WaterExporter"
        const val DEBOUNCE_MS = 2_000L
        const val WRITE_CHUNK = 50
        const val DELETE_CHUNK = 500
    }
}
