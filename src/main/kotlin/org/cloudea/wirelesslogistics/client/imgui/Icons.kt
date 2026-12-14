package org.cloudea.wirelesslogistics.client.imgui

/** Font Awesome 4.7 glyphs, merged into the UI font by [Gui] **/
object Icons {
    const val FIRST = 0xF000
    const val LAST = 0xF2E0

    const val PLUS = ""
    const val TRASH = ""
    const val CROSSHAIRS = ""
    const val HOME = ""
    const val MAP = ""
    const val SEARCH = ""
    const val USER = "\uF007"
    const val TIMES = "\uF00D"
    const val CIRCLE = "\uF111"
    const val CLONE = "\uF24D"
    const val HISTORY = "\uF1DA"
    const val INFO = ""
    const val COLUMNS = ""
    const val LINK = ""
    const val UNLINK = ""
    const val CUBE = ""
    const val CUBES = ""
    const val BOLT = ""
    const val GLOBE = ""
    const val WRENCH = ""
    const val CODE = ""
    const val SITEMAP = ""
    const val PAUSE = "\uF04C"
    const val OBJECT_GROUP = "\uF247"
    const val MAP_MARKER = ""
    const val TOGGLE_ON = ""
    const val SIGN_OUT = ""
    const val SIGN_IN = ""
    const val FILTER = ""
    const val CLOCK = ""
    const val TAG = ""
    const val ARCHIVE = ""
    const val PLAY = ""
    const val MOUSE = ""
    const val KEYBOARD = ""
    const val CHECK = ""
    const val CLOUD_UPLOAD = ""
    const val QUESTION = ""
    const val ANGLE_RIGHT = ""

    const val TINT = "\uF043"
    const val FLASK = "\uF0C3"
    const val MICROCHIP = "\uF2DB"
    const val TACHOMETER = "\uF0E4"
    const val BALANCE = "\uF24E"
    const val LIGHTBULB = "\uF0EB"
    const val ZOOM_IN = "\uF00E"
    const val ZOOM_OUT = "\uF010"
    const val WARNING = "\uF071"
    const val BOOK = "\uF02D"
    const val COG = "\uF013"
    const val SERVER = "\uF233"
    const val CLOUD = "\uF0C2"
    const val SLIDERS = "\uF1DE"
    const val DATABASE = "\uF1C0"
    const val CALCULATOR = "\uF1EC"
    const val INDUSTRY = "\uF275"
    const val DESKTOP = "\uF108"
    const val PAPER_PLANE = "\uF1D8"
    const val EYE = "\uF06E"
    const val UNDO = "\uF0E2"
    const val REDO = "\uF01E"
    const val COPY = "\uF0C5"
    const val PASTE = "\uF0EA"
    const val SAVE = "\uF0C7"
    const val DIAMOND = "\uF219"
    const val BATTERY = "\uF240"
    const val EXCHANGE = "\uF0EC"
    const val SUN = "\uF185"
    const val POWER_OFF = "\uF011"
    const val FOLDER_OPEN = "\uF07C"
    const val FIRE = "\uF06D"
    const val MAGIC = "\uF0D0"
    const val ARROW_RIGHT = "\uF061"
    const val ARROW_UP = "\uF062"
    const val ARROW_DOWN = "\uF063"
    const val BELL = "\uF0F3"
    const val STEP_FORWARD = "\uF051"
    const val BAN = "\uF05E"
    const val STICKY_NOTE = "\uF249"
    const val BOOKMARK = "\uF02E"
    const val BAR_CHART = "\uF080"
    const val ALIGN_LEFT = "\uF036"

    fun category(category: String): String = when (category) {
        "world" -> GLOBE
        "items" -> CUBES
        "fluids" -> TINT
        "mekanism" -> FLASK
        "logic" -> MICROCHIP
        "me" -> DATABASE
        "rs" -> SERVER
        "create" -> COG
        "draconic" -> DIAMOND
        "computers" -> DESKTOP
        "power" -> BOLT
        "utilities" -> WRENCH
        "functions" -> CODE
        else -> SITEMAP
    }
}
