package com.zenlauncher.zenmode

/** One line of the "What's new" overlay: a short name and what it means for the user. */
data class WhatsNewItem(
    val title: String,
    val detail: String,
    /** Draws the row's dot in the reward hue instead of brand green. One per release, at most. */
    val isReward: Boolean = false
)

/**
 * The release notes shown once, on Home, after an update. To ship new notes: rewrite [items],
 * set [TITLE_AFTER_WORDMARK] and [NOTES_VERSION_CODE] (the release's `versionCode`), and everyone below it sees them once.
 */
object WhatsNew {
    const val NOTES_VERSION_CODE = 18

    /** Follows the ZenMode OS wordmark in the title: "ZenMode OS meets Zeno". */
    const val TITLE_AFTER_WORDMARK = " meets Zeno"

    const val HEADLINE = "Your week, now on your home screen."

    val items = listOf(
        WhatsNewItem("Home-screen widgets", "Seven widgets for your score, week, screen time, Gold and Circle"),
        WhatsNewItem("Zeno, our mascot", "Reacts to your day on the widgets and in the island"),
        WhatsNewItem("Zen Island", "Optional live moments round your camera, off until you turn it on"),
        WhatsNewItem("Quiet sessions", "Start one from the Quiet widget and Reels and Shorts stay quiet"),
        WhatsNewItem("A deeper green", "Calmer inks and a darker, greener night mode across the app"),
        WhatsNewItem(Feedback.Kind.IDEA.title, "Send us an idea from Settings, straight from your mail app"),
        WhatsNewItem("Under the hood", "Calmer search suggestions, stability and accessibility fixes")
    )

    /**
     * Fresh installs never see notes for the version they installed (onboarding already shows
     * them around), so their first check records the current notes as seen. Everyone else sees
     * them once, while their last seen notes are older than [notesVersionCode].
     */
    fun shouldShow(seenVersionCode: Int?, isFreshInstall: Boolean, notesVersionCode: Int = NOTES_VERSION_CODE): Boolean =
        when {
            seenVersionCode != null -> seenVersionCode < notesVersionCode
            else -> !isFreshInstall
        }
}
