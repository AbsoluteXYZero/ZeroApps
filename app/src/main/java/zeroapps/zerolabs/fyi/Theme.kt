package zeroapps.zerolabs.fyi

/**
 * The themes, in the order of the Theme window. [SYSTEM] is dark or light, as set in Android.
 * [STANDARD] is dark. It keeps its old name in the settings, so that a saved choice stays valid.
 */
enum class Theme(val title: Int) {
    SYSTEM(R.string.th_system),
    LIGHT(R.string.th_light),
    STANDARD(R.string.th_standard),
    GRAPHITE(R.string.th_graphite),
    AMOLED(R.string.th_amoled);

    companion object {
        /** The default theme. */
        val DEFAULT: Theme get() = SYSTEM   // dark or light, as set in Android
    }
}
