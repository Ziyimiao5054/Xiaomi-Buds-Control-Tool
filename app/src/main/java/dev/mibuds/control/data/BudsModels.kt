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

    /** 两只耳机都在盒里：此时耳机强制关闭降噪，界面应整体置灰。 */
    val bothInCase: Boolean get() = leftInCase && rightInCase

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

    /** Firmware version decoded from the configuration record, e.g. `1.2.3.7`. */
    val firmwareVersion: String? = null,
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

    /** 双设备连接开关；null 表示还没读到。 */
    val multipoint: Boolean? = null,

    /** 环境声模式是否已从耳机读到过真值；未读到时界面不应高亮任何档位。 */
    val ancStateKnown: Boolean = false,
    val transparencyLevel: TransparencyLevel? = null,
    val smartAnc: Boolean = false,
    val scene: Scene? = null,

    // Sound
    val adaptiveSound: Boolean = false,
    val soundMode: SoundMode? = null,
    val eqCurveHex: String? = null,
    val soundPreset: SoundPreset? = null,
    /** Ten gains in dB, ordered like [Eq.FREQUENCIES]; null until the curve has been read. */
    val eqGains: List<Int>? = null,

    // Spatial audio and head tracking (write 0x1D / read 0x1E, toggle 0x68)
    val audioMode: AudioMode? = null,
    val headTracking: Boolean? = null,
    val findingBuds: Boolean = false,

    // Touch — read back but not yet decoded (report §10)
    val gestureConfigHex: String? = null,
    val longGestureConfigHex: String? = null,
    /** Decoded gesture bindings, keyed by kind; null until the earbuds answered. */
    val gestures: Map<GestureType, GestureBinding>? = null,
    /** Long-press noise cycle per earbud: left to right. */
    val longPressMask: Pair<Int, Int>? = null,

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

    /** 两只耳机都在盒里。此时耳机强制关闭降噪，任何档位显示都会误导。 */
    val bothBudsInCase: Boolean
        get() = wear?.bothInCase == true

    /** 至少有一只戴在耳上；佩戴状态未知时按「可用」处理，等真实上报再收紧。 */
    val anyBudWorn: Boolean
        get() = wear?.let { it.leftWorn || it.rightWorn } ?: true

    /** 两只都摘下（且不在盒）：调整降噪没有意义。 */
    val bothBudsOffEar: Boolean
        get() = wear != null && !bothBudsInCase && !anyBudWorn

    /**
     * 环境声卡片是否可交互：通道就绪、模式已读到真值、耳机不在盒、且至少一只戴着。
     * 任一不满足时整块置灰，且不高亮任何档位。
     */
    val ambientControlsEnabled: Boolean
        get() = connection == ConnectionPhase.Ready &&
            ancStateKnown &&
            !bothBudsInCase &&
            !bothBudsOffEar

    /** Cycles 沉浸音关 → 杜比 → 小米空间音频 → 沉浸音关; unknown/absent starts at the first. */
    fun nextAudioMode(): AudioMode {
        val modes = AudioMode.entries
        val index = modes.indexOf(audioMode)
        return modes[(index + 1) % modes.size]
    }

    companion object {
        /** Configuration ids read right after the handshake (report §9). */
        val CONFIG_IDS = listOf(
            // 0x0B 必须在列：环境声模式与档位只有读它才拿得到，否则界面只能等耳机推送，
            // 不推送时永远显示默认的「关闭」。
            0x02, 0x04, 0x07, 0x0A, 0x0B, 0x0C, 0x1E, 0x24, 0x29, 0x36,
            0x37, 0x47, 0x5D, 0x66, 0x67, 0x68,
        )
    }
}

enum class ConnectionPhase { Idle, Handshaking, Ready, Failed }

/** Sound preset (`0x07`). Values come straight from the EQ capture; gaps are unused/unknown. */
enum class SoundPreset(val wire: Int, val label: String) {
    BALANCED(0x00, "均衡听感"),
    VOICE(0x01, "人声增强"),
    BASS(0x05, "低音增强"),
    TREBLE(0x06, "高音增强"),
    CUSTOM(0x0A, "自定义"),
    ;

    companion object {
        fun fromWire(value: Int): SoundPreset? = entries.firstOrNull { it.wire == value }
    }
}

/** Ten-band equaliser: fixed centre frequencies, integer dB with sign-magnitude encoding. */
object Eq {
    val FREQUENCIES = listOf(62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 12_000, 16_000)

    const val MIN_GAIN = -6
    const val MAX_GAIN = 6
    const val BANDS = 10

    fun flat(): List<Int> = List(BANDS) { 0 }

    fun coerce(gain: Int): Int = gain.coerceIn(MIN_GAIN, MAX_GAIN)

    /** `0x80 | n` means −n dB; plain `n` means +n dB. */
    fun encodeGain(gain: Int): Int {
        val value = coerce(gain)
        return if (value < 0) 0x80 or (-value and 0x7F) else value and 0x7F
    }

    fun decodeGain(raw: Int): Int =
        if (raw and 0x80 != 0) -(raw and 0x7F) else raw and 0x7F
}

/** Light / dark appearance, or follow the system setting. */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    DARK("深色"),
    LIGHT("浅色"),
}

/** Which earbud a setting applies to. */
enum class Ear(val label: String) { LEFT("左耳"), RIGHT("右耳") }

/** Touch gesture kinds, in the order the firmware stores them. */
enum class GestureType(val wire: Int, val label: String) {
    SINGLE(0x04, "单击"),
    DOUBLE(0x01, "双击"),
    TRIPLE(0x02, "三击"),
    HOLD(0x03, "长按"),
    SLIDE(0x05, "滑动"),
    ;

    companion object {
        fun fromWire(value: Int): GestureType? = entries.firstOrNull { it.wire == value }

        /** Actions the firmware accepts for this gesture. */
        fun actionsFor(type: GestureType): List<GestureAction> = when (type) {
            SINGLE, DOUBLE, TRIPLE -> MEDIA_ACTIONS
            HOLD -> listOf(GestureAction.NOISE_CONTROL, GestureAction.VOICE_ASSISTANT, GestureAction.NONE)
            SLIDE -> listOf(GestureAction.VOLUME_ROCKER, GestureAction.NONE)
        }
    }
}

/** What a gesture does. Values are per-firmware and differ per gesture kind. */
enum class GestureAction(val wire: Int, val label: String) {
    PLAY_PAUSE(0x01, "播放/暂停"),
    PREVIOUS(0x02, "上一首"),
    NEXT(0x03, "下一首"),
    VOLUME_UP(0x04, "音量 +"),
    VOLUME_DOWN(0x05, "音量 −"),
    NONE(0x08, "无"),
    NOISE_CONTROL(0x06, "噪声控制"),
    VOICE_ASSISTANT(0x00, "语音助手"),
    VOLUME_ROCKER(0x0B, "音量加减"),
    ;

    companion object {
        fun fromWire(value: Int): GestureAction? = entries.firstOrNull { it.wire == value }
    }
}

private val MEDIA_ACTIONS = listOf(
    GestureAction.PLAY_PAUSE,
    GestureAction.PREVIOUS,
    GestureAction.NEXT,
    GestureAction.VOLUME_UP,
    GestureAction.VOLUME_DOWN,
    GestureAction.NONE,
)

/** One gesture as stored on the earbuds: raw action codes for the left and right earbud. */
data class GestureBinding(val type: GestureType, val left: Int, val right: Int) {
    val leftAction: GestureAction? get() = GestureAction.fromWire(left)
    val rightAction: GestureAction? get() = GestureAction.fromWire(right)
    val isSymmetric: Boolean get() = left == right
}

/** Long-press noise cycle mask: bit0 关闭, bit1 降噪, bit2 通透. */
object LongPressMask {
    const val OFF = 0x01
    const val ANC = 0x02
    const val TRANSPARENCY = 0x04
    const val ALL = OFF or ANC or TRANSPARENCY

    fun hasOff(mask: Int) = mask and OFF != 0
    fun hasAnc(mask: Int) = mask and ANC != 0
    fun hasTransparency(mask: Int) = mask and TRANSPARENCY != 0

    fun toggle(mask: Int, bit: Int): Int = mask xor bit
}

/** Audio (spatial) mode: `0x1D` writes it, `0x1E` reads the same state back. */enum class AudioMode(val wire: Int, val label: String) {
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
