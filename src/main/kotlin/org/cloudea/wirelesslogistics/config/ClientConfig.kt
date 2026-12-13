package org.cloudea.wirelesslogistics.config

import net.neoforged.neoforge.common.ModConfigSpec

/**
 * Settings of the editor and the renderer on this computer (`config/wirelesslogistics-client.toml`).
 * The editor also stores its layout here (panels, widths, zoom), so it opens the way it was left.
 */
object ClientConfig {
    private val builder = ModConfigSpec.Builder()

    private val uiScaleValue: ModConfigSpec.DoubleValue
    private val compactWidthValue: ModConfigSpec.IntValue
    private val renderSignalValue: ModConfigSpec.BooleanValue
    private val signalDistanceValue: ModConfigSpec.IntValue

    private val showPaletteValue: ModConfigSpec.BooleanValue
    private val showPropertiesValue: ModConfigSpec.BooleanValue
    private val showMiniMapValue: ModConfigSpec.BooleanValue
    private val paletteWidthValue: ModConfigSpec.IntValue
    private val propertiesWidthValue: ModConfigSpec.IntValue
    private val zoomValue: ModConfigSpec.DoubleValue

    val SPEC: ModConfigSpec

    init {
        builder.push("editor")
        uiScaleValue = builder.comment("Size of the editor UI, 0 picks it from the screen (DPI and resolution)")
            .defineInRange("uiScale", 0.0, 0.0, 4.0)
        compactWidthValue = builder.comment(
            "Below this window width (in UI pixels) the side panels float over the canvas instead of taking room, 0 to never do that"
        ).defineInRange("compactWidth", 1000, 0, 8000)
        builder.pop()

        builder.push("layout")
        showPaletteValue = builder.comment("Node palette shown").define("showPalette", true)
        showPropertiesValue = builder.comment("Properties panel shown").define("showProperties", true)
        showMiniMapValue = builder.comment("Mini map shown").define("showMiniMap", true)
        paletteWidthValue = builder.comment("Width of the node palette in UI pixels").defineInRange("paletteWidth", 230, 160, 600)
        propertiesWidthValue = builder.comment("Width of the properties panel in UI pixels").defineInRange("propertiesWidth", 320, 160, 700)
        zoomValue = builder.comment("Zoom of the node canvas").defineInRange("zoom", 1.0, MIN_ZOOM.toDouble(), MAX_ZOOM.toDouble())
        builder.pop()

        builder.push("rendering")
        renderSignalValue = builder.comment("Draw the wireless signal waves above controllers").define("renderSignal", true)
        signalDistanceValue = builder.comment("Distance in blocks up to which the signal waves are drawn")
            .defineInRange("signalRenderDistance", 32, 4, 256)
        builder.pop()

        SPEC = builder.build()
    }

    const val MIN_ZOOM = 0.4f
    const val MAX_ZOOM = 2f

    private fun <T : Any> ModConfigSpec.ConfigValue<T>.value(): T = if (SPEC.isLoaded) get() else default

    val uiScale: Float get() = uiScaleValue.value().toFloat()
    val compactWidth: Int get() = compactWidthValue.value()
    val renderSignal: Boolean get() = renderSignalValue.value()
    val signalRenderDistance: Int get() = signalDistanceValue.value()

    var showPalette: Boolean
        get() = showPaletteValue.value()
        set(value) = showPaletteValue.update(value)
    var showProperties: Boolean
        get() = showPropertiesValue.value()
        set(value) = showPropertiesValue.update(value)
    var showMiniMap: Boolean
        get() = showMiniMapValue.value()
        set(value) = showMiniMapValue.update(value)
    var paletteWidth: Float
        get() = paletteWidthValue.value().toFloat()
        set(value) = paletteWidthValue.update(value.toInt())
    var propertiesWidth: Float
        get() = propertiesWidthValue.value().toFloat()
        set(value) = propertiesWidthValue.update(value.toInt())
    var zoom: Float
        get() = zoomValue.value().toFloat()
        set(value) = zoomValue.update(value.toDouble())

    private var dirty = false

    private fun <T : Any> ModConfigSpec.ConfigValue<T>.update(value: T) {
        if (!SPEC.isLoaded || get() == value) return
        set(value)
        dirty = true
    }

    /** Writes the layout to disk, once when the editor closes instead of on every change **/
    fun save() {
        if (!dirty || !SPEC.isLoaded) return
        dirty = false
        SPEC.save()
    }
}
