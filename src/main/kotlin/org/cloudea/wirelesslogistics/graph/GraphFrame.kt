package org.cloudea.wirelesslogistics.graph

import net.minecraft.nbt.CompoundTag

/**
 * A comment frame of the editor: a coloured area with a title behind a group of nodes. Pure editor data, the
 * server only stores and syncs it. Position and size are in editor units, independent of UI scale and zoom.
 */
class GraphFrame(
    var id: Int,
    var x: Float,
    var y: Float,
    var width: Float,
    var height: Float,
    var title: String,
    var color: Int
) {
    fun save(): CompoundTag = CompoundTag().apply {
        putInt("id", this@GraphFrame.id)
        putFloat("x", x)
        putFloat("y", y)
        putFloat("w", width)
        putFloat("h", height)
        putString("title", title)
        putInt("color", color)
    }

    companion object {
        const val MAX_FRAMES = 64
        const val MAX_TITLE = 64
        const val MIN_SIZE = 60f
        // sizes in editor units, a frame can't be made huge to cover everything
        private const val MAX_SIZE = 20_000f
        private const val MAX_POS = 1_000_000f

        /** Colours a frame can have, the first is the default **/
        val COLORS = intArrayOf(0x5A7FBF, 0x5FB865, 0xE5A445, 0xDB5C5C, 0xA66BD6, 0x868A91)

        fun load(tag: CompoundTag) = GraphFrame(
            tag.getInt("id"),
            tag.getFloat("x").coerceIn(-MAX_POS, MAX_POS),
            tag.getFloat("y").coerceIn(-MAX_POS, MAX_POS),
            tag.getFloat("w").coerceIn(MIN_SIZE, MAX_SIZE),
            tag.getFloat("h").coerceIn(MIN_SIZE, MAX_SIZE),
            tag.getString("title").take(MAX_TITLE),
            tag.getInt("color").takeIf { it in COLORS } ?: COLORS[0]
        )
    }
}
