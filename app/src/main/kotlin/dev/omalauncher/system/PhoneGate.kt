package dev.omalauncher.system

class PhoneGate(
    private val activities: StartedActivities,
    private val bubbleInUse: () -> Boolean,
) {
    fun open() = activities.any || bubbleInUse()
}
