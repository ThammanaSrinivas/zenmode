package com.zenlauncher.zenmode.onboarding

/** Copy and people shown on the welcome cover. Edit here, not in the composables. */
internal object OnboardingContent {

    data class Contributor(val name: String, val githubLogin: String?, val initials: String)

    /** Shout-outs, top contributor first. The welcome screen adds a "your name next" slot after them. */
    val contributors = listOf(
        Contributor("Srinivas", "ThammanaSrinivas", "SR"),
        Contributor("Kamal", "Kamal007OLica", "KS"),
        Contributor("Sharukhan", null, "SH")
    )

    data class Review(val quote: String, val author: String)

    /**
     * Five-star reviews from the live Play listing, attributed as posted. Long ones are cut to
     * whole sentences; the words are the reviewers' own, with one typo corrected.
     */
    val reviews = listOf(
        Review("Best recommendation for minimalist lovers, parental controls and conscious usage. Overall good experience.", "Sruthi Sreenivasan"),
        Review("A Good user friendly launcher, I suggest everyone to use it once.", "Rithis Saravanan"),
        Review("The UI is simple, smooth, and easy to use. It makes the phone feel organized and lightweight without unnecessary clutter.", "lavanya lavavanya"),
        Review("nice app for maintaining our screen time", "Karthick")
    )

    data class Story(val eyebrow: String, val headline: String, val body: String)

    val stories = listOf(
        Story(
            eyebrow = "Zen Bro & Zen Gang",
            headline = "Quiet the noise, together!",
            body = "Pair up with a Zen Bro or bring your gang. Cheer each other on and keep each other honest."
        ),
        Story(
            eyebrow = "Zen Score",
            headline = "One number for a calmer day",
            body = "Your Zen Score rises when you're present and dips when you doomscroll. Updated live, all day."
        ),
        Story(
            eyebrow = "Zen Gold",
            headline = "Promise less screen. Earn gold.",
            body = "Keep your screen-time promise 5 of 7 days and Invest unlocks for the week."
        )
    )
}
