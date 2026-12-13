package org.cloudea.wirelesslogistics.util

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.common.util.INBTSerializable
import net.neoforged.neoforge.items.IItemHandler
import org.cloudea.wirelesslogistics.graph.Type
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * Kotlin friendly wrapper around [INBTSerializable]. Since 1.20.5 item stacks (and therefore
 * anything holding them) need registry access to be (de)serialized, so it is passed along.
 */
interface Serial : INBTSerializable<CompoundTag> {
    fun CompoundTag.serialize(registries: HolderLookup.Provider)
    fun CompoundTag.deserialize(registries: HolderLookup.Provider)

    override fun serializeNBT(registries: HolderLookup.Provider): CompoundTag {
        val tag = CompoundTag()
        tag.serialize(registries)
        return tag
    }

    override fun deserializeNBT(registries: HolderLookup.Provider, nbt: CompoundTag) = nbt.deserialize(registries)
}

fun IItemHandler.serialize(registries: HolderLookup.Provider): CompoundTag {
    val nbtTagList = ListTag()
    for (i in 0 until slots) {
        val stack = getStackInSlot(i)
        if (!stack.isEmpty) {
            val itemTag = CompoundTag()
            itemTag.putInt("Slot", i)
            nbtTagList.add(stack.save(registries, itemTag))
        }
    }
    val nbt = CompoundTag()
    nbt.put("Items", nbtTagList)
    nbt.putInt("Size", slots)
    return nbt
}

fun IItemHandler.deserialize(registries: HolderLookup.Provider, tag: CompoundTag) {
    val tagList: ListTag = tag.getList("Items", Tag.TAG_COMPOUND.toInt())
    for (i in 0 until tagList.size) {
        val itemTags = tagList.getCompound(i)
        val slot = itemTags.getInt("Slot")
        if (slot in 0 until slots) {
            //Remove the item from the slot
            extractItem(slot, 64, false)
            insertItem(slot, ItemStack.parseOptional(registries, itemTags), false)
        }
    }
}

fun CompoundTag.putPrimitive(name: String, value: Any?) = when (value) {
    is Boolean -> {
        putEnum("${name}_type", Type.BOOLEAN)
        putBoolean("${name}_value", value)
    }
    is Int -> {
        putEnum("${name}_type", Type.INT)
        putInt("${name}_value", value)
    }
    is Float -> {
        putEnum("${name}_type", Type.FLOAT)
        putFloat("${name}_value", value)
    }
    is String -> {
        putEnum("${name}_type", Type.STRING)
        putString("${name}_value", value)
    }
    is BlockPos -> {
        putEnum("${name}_type", Type.BLOCK_POS)
        putBlockPos("${name}_value", value)
    }
    is Direction -> {
        putEnum("${name}_type", Type.BLOCK_FACE)
        putEnum("${name}_value", value)
    }
    else -> putEnum("${name}_type", Type.NULL)//Unsupported
}

fun CompoundTag.getPrimitive(name: String): Any? {
    return when (getEnum<Type>("${name}_type")) {
        Type.BOOLEAN -> getBoolean("${name}_value")
        Type.INT -> getInt("${name}_value")
        Type.FLOAT -> getFloat("${name}_value")
        Type.STRING -> getString("${name}_value")
        Type.BLOCK_POS -> getBlockPos("${name}_value")
        Type.BLOCK_FACE -> getEnum<Direction>("${name}_value")
        else -> null //Null
    }
}

/**This will write the given list into the compound. **/
fun <T : INBTSerializable<CompoundTag>> CompoundTag.putList(
    name: String,
    list: List<T>,
    registries: HolderLookup.Provider
): CompoundTag {
    val tag = CompoundTag()
    this.putInt("${name}_list_size", list.size)
    list.forEachIndexed { i, value ->
        tag.put("v_$i", value.serializeNBT(registries))
    }
    this.put("${name}_list", tag)
    return this
}

/**This will read a list of the given type, creating every element with [factory]**/
fun <T : INBTSerializable<CompoundTag>> CompoundTag.getList(
    name: String,
    registries: HolderLookup.Provider,
    factory: () -> T
): List<T> {
    val tag = this.getCompound("${name}_list")
    val size = this.getInt("${name}_list_size")
    val list = ArrayList<T>()
    for (i in 0 until size) {
        list.add(factory().apply { deserializeNBT(registries, tag.getCompound("v_$i")) })
    }
    return list
}

/**This will write the given list into the compound, together with the class of every element. **/
fun <T : INBTSerializable<CompoundTag>> CompoundTag.putDeepList(
    name: String,
    list: List<T>,
    registries: HolderLookup.Provider
): CompoundTag {
    val tag = CompoundTag()
    this.putInt("${name}_list_size", list.size)
    list.forEachIndexed { i, value ->
        tag.putClass("c_$i", value::class.java)
        tag.put("v_$i", value.serializeNBT(registries))
    }
    this.put("${name}_list", tag)
    return this
}

/**This will read a list of the given type**/
inline fun <reified T : INBTSerializable<CompoundTag>> CompoundTag.getDeepList(
    name: String,
    registries: HolderLookup.Provider
): List<T> {
    val list = ArrayList<T>()
    getDeepList(name, registries, T::class.java, list)
    return list
}

/**This will read a list of the given type**/
fun <T : INBTSerializable<CompoundTag>> CompoundTag.getDeepList(
    name: String,
    registries: HolderLookup.Provider,
    base: Class<T>,
    list: MutableList<T>
) {
    val tag = this.getCompound("${name}_list")
    val size = this.getInt("${name}_list_size")
    for (i in 0 until size) {
        val clazz = tag.getClass("c_$i", base) ?: continue
        val instance = try {
            clazz.getDeclaredConstructor().newInstance()
        } catch (e: ReflectiveOperationException) {
            warn { "Failed to create an instance of ${clazz.name}: $e" }
            continue
        } catch (e: LinkageError) {
            // a node of an optional integration (e.g. Mekanism) whose mod is not installed
            warn { "Skipping ${clazz.name}, it needs a mod that is not installed: $e" }
            continue
        }
        list.add(instance.apply { deserializeNBT(registries, tag.getCompound("v_$i")) })
    }
}

/**
 * This will write a class name
 */
fun CompoundTag.putClass(name: String, clazz: Class<*>) {
    this.putString(name, clazz.name)
}

/**
 * This will read a class that is a subtype of [base]. The class is only resolved, never initialized,
 * before the type check, so data coming from the network can't make us run arbitrary static initializers.
 */
fun <T> CompoundTag.getClass(name: String, base: Class<T>): Class<out T>? {
    val clsName = migrateClassName(this.getString(name))
    val clazz = try {
        Class.forName(clsName, false, base.classLoader)
    } catch (e: ClassNotFoundException) {
        warn { "Failed to find class by name $clsName" }
        return null
    }
    if (!base.isAssignableFrom(clazz)) {
        warn { "Class $clsName is not a ${base.simpleName}, ignoring it" }
        return null
    }
    return clazz.asSubclass(base)
}

/**
 * Graphs store the class names of their nodes and pins. These are the packages they lived in before,
 * so graphs saved by older versions still load.
 */
private val LEGACY_PACKAGES = listOf(
    "org.cloudea.wirelesslogistics.api.graph.connector." to "org.cloudea.wirelesslogistics.graph.pin.",
    "org.cloudea.wirelesslogistics.api.graph.node." to "org.cloudea.wirelesslogistics.graph.node.",
)

internal fun migrateClassName(name: String): String {
    for ((old, new) in LEGACY_PACKAGES) if (name.startsWith(old)) return new + name.removePrefix(old)
    return name
}

/**
 * This will write a block pos
 */
fun CompoundTag.putBlockPos(name: String, pos: BlockPos): CompoundTag {
    this.putIntArray(name, intArrayOf(pos.x, pos.y, pos.z))
    return this
}

/**
 * This will read a block pos
 */
fun CompoundTag.getBlockPos(name: String): BlockPos {
    val array = this.getIntArray(name)
    if (array.size != 3) return BlockPos.ZERO
    return BlockPos(array[0], array[1], array[2])
}

/**
 * This will put a float array iin the compound tag
 */
fun CompoundTag.putFloatArray(name: String, floatArray: FloatArray) {
    val tag = CompoundTag()
    tag.putInt("size", floatArray.size)
    for (i in floatArray.indices)
        tag.putFloat("f_$i", floatArray[i])
    this.put(name, tag)
}

/**
 * This will read the float array
 */
fun CompoundTag.getFloatArray(name: String): FloatArray {
    val tag = this.getCompound(name)
    val size = tag.getInt("size")
    val array = FloatArray(size)
    for (i in array.indices)
        array[i] = tag.getFloat("f_$i")
    return array
}

/**
 * This will write an enum
 */
inline fun <reified T : Enum<*>> CompoundTag.putEnum(name: String, enum: T): CompoundTag {
    this.putInt(name, enum.ordinal)
    return this
}

/**
 * This will read an enum
 */
inline fun <reified T : Enum<*>> CompoundTag.getEnum(name: String): T {
    val constants = T::class.java.enumConstants
    return constants[this.getInt(name).coerceIn(0, constants.size - 1)]
}

/**Puts a vector3 value**/
fun CompoundTag.putVec3(name: String, vec: Vector3f): CompoundTag {
    this.putFloatArray("${name}_vec3", floatArrayOf(vec.x(), vec.y(), vec.z()))
    return this
}

/**Puts a vector4 value**/
fun CompoundTag.putVec4(name: String, vec: Vector4f): CompoundTag {
    this.putFloatArray("${name}_vec4", floatArrayOf(vec.x(), vec.y(), vec.z(), vec.w()))
    return this
}

/**Gets a vector3f with the given name**/
fun CompoundTag.getVec3(name: String): Vector3f {
    val array = this.getFloatArray("${name}_vec3")
    assert(array.size == 3) { "Attempted to read vec3 from float array, but found invalid size of ${array.size}" }
    return Vector3f(array[0], array[1], array[2])
}

/**Gets a vector4f with the given name**/
fun CompoundTag.getVec4(name: String): Vector4f {
    val array = this.getFloatArray("${name}_vec4")
    assert(array.size == 4) { "Attempted to read vec4 from float array, but found invalid size of ${array.size}" }
    return Vector4f(array[0], array[1], array[2], array[3])
}
