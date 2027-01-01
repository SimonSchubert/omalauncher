package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.runtime.Services
import kotlinx.coroutines.flow.Flow

internal class SamplePhone(
    private val phone: Services,
    private val sample: Map<String, Value>,
) : Services by phone {
    override suspend fun android(name: String): Value = sample[name] ?: phone.android(name)

    override fun androidUpdates(name: String): Flow<Value>? = if (name in sample) null else phone.androidUpdates(name)
}
