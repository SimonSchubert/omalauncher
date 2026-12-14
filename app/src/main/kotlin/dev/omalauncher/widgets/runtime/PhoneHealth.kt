package dev.omalauncher.widgets.runtime

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Today's totals from Health Connect for widgets: `source h = android.health`, `health("request")` and
 * `health("open")`. Read only, and nothing is asked for until a widget's tap asks, or read until it's granted. Health
 * Connect sends no change notices to a reader, so it's read again every minute while a widget showing it is on screen,
 * and as soon as a grant changes.
 */
class PhoneHealth(
    private val context: Context,
) {
    /** Asks the activity in front for [PERMISSIONS], then hands over what's granted; set as it resumes, like PhoneCalendar's. */
    var ask: ((Set<String>, (Set<String>) -> Unit) -> Unit)? = null

    /** What Health Connect lets the launcher read: state, so the source reads more the moment more is granted. */
    var granted by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Whether every metric is allowed, for settings' row and the source's `granted`. */
    val allGranted get() = granted.containsAll(PERMISSIONS)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The last value of each metric, kept when a read fails for a moment (Health Connect busy, the launcher behind another app). */
    private val last = HashMap<String, Value>()

    /** Built in on Android 14 and later; an app from Play before, which may be missing or need an update. */
    fun status(): Int = runCatching { HealthConnectClient.getSdkStatus(context) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)

    private fun client(): HealthConnectClient? =
        if (status() == HealthConnectClient.SDK_AVAILABLE) runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() else null

    /** Granted or taken back in Health Connect while away: each activity that shows widgets checks as it resumes. */
    fun recheck() {
        val client = client() ?: run {
            granted = emptySet()
            return
        }
        scope.launch {
            granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        }
    }

    /**
     * health("request") from a tap: Health Connect's own permission screen. Already allowed, nothing. Without Health
     * Connect, its page in Play, where it can be installed or updated. Once it stops showing its screen (it answers at
     * once after two refusals), its settings, where the switches are.
     */
    fun request() {
        when (status()) {
            HealthConnectClient.SDK_AVAILABLE -> Unit
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> return store()
            else -> return
        }
        if (allGranted) return
        val asked = System.currentTimeMillis()
        // A preview or a widget behind another app has no activity to ask from.
        ask?.invoke(PERMISSIONS) { now ->
            granted = now
            if (!now.containsAll(PERMISSIONS) && System.currentTimeMillis() - asked < 600) open()
        }
    }

    /** health("open"): Health Connect's own screen, where its data and each app's access are. */
    fun open() {
        runCatching { context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { store() }
    }

    private fun store() {
        val uri = Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** android.health: {available, granted, sleep, steps, calories, protein, water, burned, active}. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun updates(): Flow<Value> =
        snapshotFlow { granted }
            .onStart { recheck() }
            .flatMapLatest { allowed ->
                flow {
                    while (true) {
                        emit(read(allowed))
                        delay(EVERY_MS)
                    }
                }
            }.distinctUntilChanged()

    private suspend fun read(allowed: Set<String>): Value {
        val client = client()
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val today = TimeRangeFilter.between(midnight, now)
        // Last night's sleep: sessions since 6 pm yesterday, so it's there all day.
        val night = TimeRangeFilter.between(midnight.minus(Duration.ofHours(6)), now)

        /** One metric today, null while it isn't allowed, 0 when it's allowed and nothing was recorded. */
        suspend fun <T : Any> metric(
            key: String,
            permission: String,
            metric: AggregateMetric<T>,
            range: TimeRangeFilter,
            number: (T) -> Double,
        ): Value {
            if (client == null || permission !in allowed) return Null.also { last.remove(key) }
            return try {
                val v = client.aggregate(AggregateRequest(setOf(metric), range))[metric]
                Num(Math.round((v?.let(number) ?: 0.0) * 10) / 10.0).also { last[key] = it }
            } catch (_: SecurityException) {
                Null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                last[key] ?: Null
            }
        }
        return Obj(
            mapOf(
                "available" to bool(client != null),
                "granted" to bool(client != null && allowed.containsAll(PERMISSIONS)),
                "sleep" to metric("sleep", SLEEP, SleepSessionRecord.SLEEP_DURATION_TOTAL, night) { it.toMinutes().toDouble() },
                "steps" to metric("steps", STEPS, StepsRecord.COUNT_TOTAL, today) { it.toDouble() },
                "calories" to metric("calories", NUTRITION, NutritionRecord.ENERGY_TOTAL, today) { it.inKilocalories },
                "protein" to metric("protein", NUTRITION, NutritionRecord.PROTEIN_TOTAL, today) { it.inGrams },
                "water" to metric("water", HYDRATION, HydrationRecord.VOLUME_TOTAL, today) { it.inLiters },
                "burned" to metric("burned", BURNED, TotalCaloriesBurnedRecord.ENERGY_TOTAL, today) { it.inKilocalories },
                "active" to metric("active", ACTIVE, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, today) { it.inKilocalories },
            ),
        )
    }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"
        private const val EVERY_MS = 60_000L

        private val SLEEP = HealthPermission.getReadPermission(SleepSessionRecord::class)
        private val STEPS = HealthPermission.getReadPermission(StepsRecord::class)
        private val NUTRITION = HealthPermission.getReadPermission(NutritionRecord::class)
        private val HYDRATION = HealthPermission.getReadPermission(HydrationRecord::class)
        private val BURNED = HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
        private val ACTIVE = HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)

        /** What health("request") asks for: each a read permission in the manifest. */
        val PERMISSIONS = setOf(SLEEP, STEPS, NUTRITION, HYDRATION, BURNED, ACTIVE)
    }
}
