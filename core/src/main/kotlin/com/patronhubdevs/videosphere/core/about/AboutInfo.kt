package com.patronhubdevs.videosphere.core.about

/** PatronHubDevs official About signature (Standard 1.1). Pure Kotlin so it is unit-testable on the JVM. */
object PublisherIdentity {
    const val NAME = "PatronHubDevs IT Services"
    const val WEBSITE_LABEL = "Official Website"
    const val WEBSITE = "https://patronhubdevs.com"
    const val PRODUCT_WEBSITE_LABEL = "Official Product Website"
    /** VideoSphere's own assigned site per the PatronHubDevs standard. Not verified to be live; the app never claims it is. */
    const val PRODUCT_WEBSITE = "https://videosphere.patronhubdevs.com"

    /** Only well-formed https URLs may be shown/opened. */
    fun isSafeHttps(url: String): Boolean {
        if (!url.startsWith("https://") || url.length > 200) return false
        val rest = url.removePrefix("https://")
        val host = rest.substringBefore('/')
        return host.isNotEmpty() && '@' !in host && ' ' !in url && host.all { it.isLetterOrDigit() || it == '.' || it == '-' }
    }

    fun copyright(year: Int) = "© $year $NAME. All rights reserved."
}

enum class ChangeKind(val title: String) {
    NEW("New features"), IMPROVEMENT("Improvements"), FIX("Bug fixes"), PERFORMANCE("Performance"), SECURITY("Security")
}

data class Change(val kind: ChangeKind, val text: String)

/**
 * Version-specific release notes. RULE: each patch release adds exactly its own entry (tools/package_release.sh enforces it).
 * Only describe what was really changed; never claim device verification that has not happened.
 */
object ReleaseNotes {
    private val notes: Map<String, List<Change>> = mapOf(
        "0.1.1" to listOf(
            Change(ChangeKind.FIX, "Pressing Play after a video had ended did nothing; it now replays from the start."),
            Change(ChangeKind.FIX, "The Private vault button on Home no longer wraps mid-word."),
            Change(ChangeKind.NEW, "Settings > About shows version, build, package, Android version and LibVLC version."),
        ),
        "0.1.2" to listOf(
            Change(ChangeKind.NEW, "Settings > About is now a full screen following the PatronHubDevs About standard 1.1: application, device and technology details, this version's release notes, official product and publisher websites (HTTPS, open in your browser) and copyright."),
            Change(ChangeKind.IMPROVEMENT, "About works fully offline; only tapping a website link needs a connection."),
        ),
        "0.1.0" to listOf(
            Change(ChangeKind.NEW, "First source release: library, player, subtitles, private vault."),
        ),
    )

    /** Notes for exactly this version. A build suffix such as "-debug" is ignored; other versions are never shown. */
    fun forVersion(versionName: String): List<Change> = notes[versionName.substringBefore('-')].orEmpty()
    fun hasEntry(versionName: String) = notes.containsKey(versionName)
}
