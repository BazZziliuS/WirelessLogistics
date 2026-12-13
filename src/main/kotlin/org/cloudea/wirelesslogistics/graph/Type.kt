package org.cloudea.wirelesslogistics.graph

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction

enum class Type(val typeName: String, val typeClass: Class<*>) {
    BOOLEAN("Boolean", Boolean::class.javaObjectType),
    INT("Int", Int::class.javaObjectType),
    FLOAT("Float", Float::class.javaObjectType),
    STRING("String", String::class.java),
    NULL("Null", Unit::class.java),
    BLOCK_POS("BlockPos", BlockPos::class.java),
    BLOCK_FACE("BlockFace", Direction::class.java);

    /** Int and Float pins link to each other, the value is converted **/
    val isNumber: Boolean get() = this == INT || this == FLOAT
}
