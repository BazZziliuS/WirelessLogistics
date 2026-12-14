package org.cloudea.wirelesslogistics.client.editor

import imgui.extension.imnodes.flag.ImNodesPinShape
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.StatefulPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.ModNodes
import org.cloudea.wirelesslogistics.registry.NodeType

/** How nodes and pins look: icons, colors and pin shapes **/
internal object NodeStyle {
    fun category(node: Node): String? = ModNodes.typeOf(node)?.category

    fun icon(node: Node): String = icon(ModNodes.typeOf(node)?.key)

    fun icon(type: NodeType<*>): String = icon(type.key)

    /** Icon of a node type by its key, see [NodeType.key] **/
    fun icon(key: String?): String = when (key) {
        "block_link" -> Icons.MAP_MARKER
        "redstone" -> Icons.TOGGLE_ON
        "extract", "extract_power", "extract_fluid", "extract_chemical", "me_extract", "rs_extract" -> Icons.SIGN_OUT
        "insert", "insert_power", "insert_fluid", "insert_chemical", "me_insert", "rs_insert" -> Icons.SIGN_IN
        "me_count", "rs_count" -> Icons.CALCULATOR
        "math" -> Icons.CALCULATOR
        "energy_core" -> Icons.BATTERY
        "move_op" -> Icons.EXCHANGE
        "reactor" -> Icons.SUN
        "reactor_control", "fission_control" -> Icons.POWER_OFF
        "fission_reactor" -> Icons.FIRE
        "me_craft", "rs_craft" -> Icons.INDUSTRY
        "computer_event" -> Icons.PAPER_PLANE
        "filter" -> Icons.FILTER
        "variable" -> Icons.TAG
        "tick" -> Icons.CLOCK
        "buffer" -> Icons.ARCHIVE
        "function" -> Icons.CODE
        "call" -> Icons.PLAY
        "sensor", "kinetics" -> Icons.TACHOMETER
        "set_speed" -> Icons.SLIDERS
        "time_weather" -> Icons.CLOUD
        "compare" -> Icons.BALANCE
        "redstone_output" -> Icons.LIGHTBULB
        "notify" -> Icons.BELL
        else -> Icons.SITEMAP
    }

    /** Colors of the value types, borrowed from IDEA's syntax highlighting **/
    fun typeColor(type: Type): Int = when (type) {
        Type.INT -> 0x6897BB
        Type.FLOAT -> 0x2AACB8
        Type.BOOLEAN -> 0xCF8E6D
        Type.STRING -> 0x6AAB73
        Type.BLOCK_POS -> 0xC77DBB
        Type.BLOCK_FACE -> 0xB3AE60
        Type.NULL -> 0x868A91
    }

    fun pinColor(pin: Pin): Int = when (pin) {
        is EventPin<*> -> 0xDFE1E5
        is LinkedPin -> 0x5FB865
        is StorePin -> 0x548AF7
        // Mekanism's chemical pins, matched without loading their class
        is StatefulPin -> 0x7CC47A
        is VarPin -> typeColor(pin.type)
        else -> 0x868A91
    }

    /** Events are triangles, blocks and inventories squares, values circles. Hollow until connected. **/
    fun pinShape(pin: Pin): Int {
        val linked = pin.isLinked()
        return when (pin) {
            is EventPin<*> -> if (linked) ImNodesPinShape.TriangleFilled else ImNodesPinShape.Triangle
            is LinkedPin, is StatefulPin -> if (linked) ImNodesPinShape.QuadFilled else ImNodesPinShape.Quad
            else -> if (linked) ImNodesPinShape.CircleFilled else ImNodesPinShape.Circle
        }
    }

    /** What kind of value travels through a pin, for tooltips **/
    fun pinKind(pin: Pin): String = when (pin) {
        is EventPin<*> -> EditorLang.text("kind.event")
        is LinkedPin -> EditorLang.text("kind.block")
        is StorePin -> EditorLang.text("kind.storage")
        is StatefulPin -> EditorLang.text("kind.chemical")
        is VarPin -> EditorLang.type(pin.type)
        else -> pin::class.simpleName ?: "?"
    }
}
