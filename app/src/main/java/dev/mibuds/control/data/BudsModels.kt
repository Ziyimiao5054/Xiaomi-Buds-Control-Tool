package dev.mibuds.control.data

/**
 * State and value models for **REDMI Buds 8 Pro**.
 *
 * Value ranges come from the on-device reverse-engineering session:
 * the frame / auth / TLV structure is identical to Redmi Buds 5 Pro, but every parameter
 * dictionary differs, so nothing here is copied from the 5 Pro enums.
 */

/** Ambient sound mode, `Opcode.ANC` payload `02 04 <m>`. */
enum class AncMode(val wire: Int, val label: String) {
    OFF(0, "关闭"),
    NOISE_CANCELLING(1, "降噪"),
    TRANSPARENCY(2, "通透"),
    ;

    companion object {
        fun fromWire(value: Int): AncMode? = entries.firstOrNull { it.wire == value }
    }
}

/** Transparency flavour, `04 00 0B 02 <v>`. */
enum class TransparencyLevel(val wire: Int, val label: String) {
    STANDARD(0, "标准"),
    VOICE(1, "人声增强"),
    AMBIENT(2, "环境增强"),
    ;

    companion object {
        fun fromWire(value: Int): TransparencyLevel? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * Commute scene, `03 00 67 <v>`.
 *
 * Turning a scene on makes the earbuds force ANC off; turning it off restores the previous
 * ambient mode. The app must follow the notifications instead of writing a mode itself.
 */
enum class Scene(val wire: Int, val label: String) {
    OFF(0, "关闭"),
    AIRPLANE(1, "飞机"),

    TRANSIT(2, "公交地铁"),
    ;

    companion object {
        /**
         * Wire value `03` was seen on hardware while scrolling the list, but the product only
         * exposes three scenes (off / airplane / transit), so it is deliberately not mapped.
         */
        fun fromWire(value: Int): Scene? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * ANC depth is a continuous 0..19 scale on the 8 Pro, not the 0..2 enum of the 5 Pro.
 * Writing 0..2 here would silently clamp the whole range, which is the known trap.
 */
object AncLevels {
    const val MIN = 0
    const val MAX = 19

    /** Slider ticks observed on hardware: light / balanced / deep. */
    const val LIGHT = 0
    const val BALANCED = 10
    const val DEEP = 19

    fun coerce(level: Int): Int = level.coerceIn(MIN, MAX)

    fun describe(level: Int): String = when {
        level <= 3 -> "轻度 $level"
        level >= 16 -> "深度 $level"
        else -> "均衡 $level"
    }
}

/** Two-byte sound mode record `04 00 36 <a> <b>`; `01 01` = 均衡听感. */
data class SoundMode(val first: Int, val second: Int) {
    val label: String
        get() = if (first == 0x01 && second == 0x01) "均衡听感" else "0x%02X 0x%02X".format(first, second)
}

/**
 * `0x0C` is a five-bit mask. Note bit0 is the **right** earbud and bit1 the left one —
 * the order is inverted relative to intuition (report §8.4).
 */
/**
 * Where one earbud currently is. "Off the ear but out of the case" is a real state, not a
 * missing sample: the mask has independent in-case and worn bits, so `!inCase && !worn` means the
 * bud was taken out and put down / held without wearing it.
 */
enum class EarPlacement(val label: String) {
    IN_CASE("在盒"),
    OFF_EAR("摘下"),
    WORN("佩戴"),
}

data class WearState(
    val rightInCase: Boolean = false,
    val leftInCase: Boolean = false,
    val rightWorn: Boolean = false,
    val leftWorn: Boolean = false,
    val lidClosed: Boolean = false,
) {
    private fun placement(inCase: Boolean, worn: Boolean): EarPlacement = when {
        inCase -> EarPlacement.IN_CASE
        worn -> EarPlacement.WORN
        else -> EarPlacement.OFF_EAR
    }

    val leftPlacement: EarPlacement get() = placement(leftInCase, leftWorn)

    val rightPlacement: EarPlacement get() = placement(rightInCase, rightWorn)

    /** Left first, then right — the mask numbers the ears right-first, the label does not. */
    val summary: String
        get() = buildList {
            add("左" + leftPlacement.label)
            add("右" + rightPlacement.label)
            if (lidClosed) add("盒盖关闭")
        }.joinToString(" · ")

    companion object {
        fun fromMask(mask: Int): WearState = WearState(
            rightInCase = mask and 0x01 != 0,
            leftInCase = mask and 0x02 != 0,
            rightWorn = mask and 0x04 != 0,
            leftWorn = mask and 0x08 != 0,
            lidClosed = mask and 0x10 != 0,
        )
    }
}

data class BatterySlot(val label: String) {
    companion object {
        val CASE = BatterySlot("充电仓")
        val LEFT = BatterySlot("左耳")
        val RIGHT = BatterySlot("右耳")
        val ALL = listOf(LEFT, RIGHT, CASE)
    }
}

/** Bit7 = charging, bit6..0 = percentage, 0xFF = unknown. */
data class BatteryStatus(val level: Int, val charging: Boolean)

/** One `[len][cat][body]` record kept verbatim so unknown categories are never lost. */
data class DeviceRecord(val cat: Int, val hex: String, val ascii: String? = null)

/** Everything the UI reads; produced by the session, never mutated by screens. */
data class BudsUiState(
    val connection: ConnectionPhase = ConnectionPhase.Idle,
    val deviceName: String? = null,
    val address: String? = null,

    // Device info (opcode 0x02)
    val productString: String? = null,
    val deviceRecords: List<DeviceRecord> = emptyList(),

    // Run info (opcode 0x09)
    val macLeft: String? = null,
    val macRight: String? = null,
    val runInfoRecords: List<DeviceRecord> = emptyList(),

    val batteries: Map<BatterySlot, BatteryStatus> = emptyMap(),
    val wear: WearState? = null,

    // Ambient sound
    val ancMode: AncMode = AncMode.OFF,
    val ancLevel: Int = AncLevels.BALANCED,
    val ancLevelKnown: Boolean = false,
    val transparencyLevel: TransparencyLevel? = null,
    val smartAnc: Boolean = false,
    val scene: Scene? = null,

    // Sound
    val adaptiveSound: Boolean = false,
    val soundMode: SoundMode? = null,
    val eqCurveHex: String? = null,

    // Spatial audio and head tracking (write 0x1D / read 0x1E, toggle 0x68)
    val audioMode: AudioMode? = null,
    val headTracking: Boolean? = null,
    val findingBuds: Boolean = false,

    // Touch — read back but not yet decoded (report §10)
    val gestureConfigHex: String? = null,
    val longGestureConfigHex: String? = null,

    /** Unknown configuration ids read on this firmware, id → hex. */
    val extraConfigs: Map<Int, String> = emptyMap(),

    val lastError: String? = null,
    val lastEvent: String? = null,
) {
    val caseBattery: BatteryStatus? get() = batteries[BatterySlot.CASE]
    val leftBattery: BatteryStatus? get() = batteries[BatterySlot.LEFT]
    val rightBattery: BatteryStatus? get() = batteries[BatterySlot.RIGHT]

    /** The level slider is only authoritative while ANC is actually active. */
    val ancLevelEditable: Boolean
        get() = connection == ConnectionPhase.Ready && ancMode == AncMode.NOISE_CANCELLING && !smartAnc

    /** Head tracking only does anything under Xiaomi spatial audio (observed on hardware). */
    val headTrackingAvailable: Boolean
        get() = audioMode == AudioMode.XIAOMI

    val ambientControlsLocked: Boolean
        get() = smartAnc || (scene != null && scene != Scene.OFF)

    /** Cycles 沉浸音关 → 杜比 → 小米空间音频 → 沉浸音关; unknown/absent starts at the first. */
    fun nextAudioMode(): AudioMode {
        val modes = AudioMode.entries
        val index = modes.indexOf(audioMode)
        return modes[(index + 1) % modes.size]
    }

    companion object {
        /** Configuration ids read right after the handshake (report §9). */
        val CONFIG_IDS = listOf(
            0x02, 0x0A, 0x0C, 0x1E, 0x24, 0x29, 0x36, 0x37,
            0x47, 0x5D, 0x66, 0x67, 0x68,
        )
    }
}

enum class ConnectionPhase { Idle, Handshaking, Ready, Failed }

/** Audio (spatial) mode: `0x1D` writes it, `0x1E` reads the same state back. */
enum class AudioMode(val wire: Int, val label: String) {
    /** Seen once in captures, but the companion app offers only the two modes below. */
    IMMERSIVE_OFF(0x02, "沉浸音关"),
    DOLBY(0x03, "杜比空间音频"),
    XIAOMI(0x0B, "小米空间音频"),
    ;

    companion object {
        /** What the product's own menu exposes. */
        val selectable: List<AudioMode> = listOf(DOLBY, XIAOMI)

        fun fromWire(value: Int): AudioMode? = entries.firstOrNull { it.wire == value }
    }
}
