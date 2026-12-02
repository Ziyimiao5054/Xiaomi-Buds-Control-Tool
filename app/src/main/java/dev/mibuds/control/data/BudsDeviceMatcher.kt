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
     * `REDMI Buds 8 Pro`, `Redmi Buds 4 Pro`, `Xiaomi Buds 4`, `Mi True Wireless Earphones 2` …
     * Case-insensitive; requires a buds/earbuds product word next to the vendor word.
     */
    val TARGET_NAME_PATTERN = Regex(
        pattern = """(?i)\b(redmi|xiaomi)\b.*\b(buds|earbuds)\b|\bmi\s+(true\s+wireless|air\s*\d)""",
    )

    fun isTargetName(name: String?): Boolean {
        val candidate = name?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        return TARGET_NAME_PATTERN.containsMatchIn(candidate)
    }

    /** Keeps only the matching devices, preserving the caller's order. */
    fun <T> filterTargets(devices: List<T>, nameOf: (T) -> String?): List<T> =
        devices.filter { isTargetName(nameOf(it)) }
}
