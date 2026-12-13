package org.cloudea.wirelesslogistics.graph.node.world

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin

/**
 * Reads the time and weather of the controller's dimension on every event: the time of day in ticks (0 is sunrise,
 * 6000 noon, 12000 sunset, 18000 midnight), whether it is day, the day number, rain, thunder and the moon phase.
 * Link the values to Compare to do something only at night, while it rains, or once a day.
 */
class TimeWeatherNode : Node("Time & Weather") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Time by output(VarPin("time out", Type.INT, 0))
    val Day by output(VarPin("day out", Type.BOOLEAN, true))
    val DayNumber by output(VarPin("day number out", Type.INT, 0))
    val Rain by output(VarPin("rain out", Type.BOOLEAN, false))
    val Thunder by output(VarPin("thunder out", Type.BOOLEAN, false))
    val Moon by output(VarPin("moon phase out", Type.INT, 0))

    private fun onEvent(event: TickEvent) {
        val level = graph.tile.level
        if (level != null) {
            val dayTime = level.dayTime
            val time = Math.floorMod(dayTime, TICKS_PER_DAY).toInt()
            Time.value = time
            Day.value = isDay(time)
            DayNumber.value = Math.floorDiv(dayTime, TICKS_PER_DAY).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
            Rain.value = level.isRaining
            Thunder.value = level.isThundering
            Moon.value = level.moonPhase
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("time", Time.serializeNBT(registries))
        put("day", Day.serializeNBT(registries))
        put("dayNumber", DayNumber.serializeNBT(registries))
        put("rain", Rain.serializeNBT(registries))
        put("thunder", Thunder.serializeNBT(registries))
        put("moon", Moon.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        Time.deserializeNBT(registries, getCompound("time"))
        Day.deserializeNBT(registries, getCompound("day"))
        DayNumber.deserializeNBT(registries, getCompound("dayNumber"))
        Rain.deserializeNBT(registries, getCompound("rain"))
        Thunder.deserializeNBT(registries, getCompound("thunder"))
        Moon.deserializeNBT(registries, getCompound("moon"))
    }

    companion object {
        const val TICKS_PER_DAY = 24_000L

        /** Day from sunrise to sunset, the way beds see it: monsters spawn and you may sleep after 12542 **/
        fun isDay(time: Int): Boolean = time < 12_542 || time >= 23_460
    }
}
