package dev.mibuds.control.data

/**
 * Target lock for the earbuds this app controls.
 *
 * The control channel and parameter table are built for the Redmi / Xiaomi earbud family, so the
 * app must not let the user point it at an arbitrary paired device: only names matching
 * [TARGET_NAME_PATTERN] are considered, everything else is ignored (Galaxy Buds, AirPods, …).
 * When exactly one match exists it is connected automatically; the user only chooses when the
 * phone has several matching earbuds.
 */
object BudsDeviceMatcher {

    /**
     * Matches a vendor word plus an earbud product word, in either language:
     *
     * - English: `REDMI Buds 8 Pro`, `Xiaomi Buds 4`, `Mi True Wireless Earphones 2`,
     *   `Redmi AirDots 3`
     * - Chinese: `小米真无线降噪耳机`, `红米蓝牙耳机`, `小米耳塞`
     *
     * Bare vendor names and unrelated products (`Mi Band 8`, `小米手环`, `Xiaomi Pad 6`) are
     * rejected, so the app never locks onto a watch, band or tablet.
     */
    private const val VENDOR = """(redmi|xiaomi|\bmi\b|小米|红米)"""

    private const val PRODUCT =
        """(buds|earbuds|e?arphones?|headphones?|airdots|air\s*\d|真无线|耳机|耳塞)"""

    val TARGET_NAME_PATTERN = Regex(pattern = "(?i)$VENDOR.*$PRODUCT")

    fun isTargetName(name: String?): Boolean {
        val candidate = name?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        return TARGET_NAME_PATTERN.containsMatchIn(candidate)
    }

    /** Keeps only the matching devices, preserving the caller's order. */
    fun <T> filterTargets(devices: List<T>, nameOf: (T) -> String?): List<T> =
        devices.filter { isTargetName(nameOf(it)) }
}
