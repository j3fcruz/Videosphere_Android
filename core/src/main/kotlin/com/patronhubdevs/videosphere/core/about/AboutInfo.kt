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
        "0.3.5" to listOf(
            Change(ChangeKind.FIX, "On the playback error screen, the Skip button now appears or disappears correctly as the queue changes."),
        ),
        "0.3.4" to listOf(
            Change(ChangeKind.FIX, "Display-cutout support is now applied only on Android 8.1 and newer, so Android 8.0 devices use a compatible theme."),
        ),
        "0.3.3" to listOf(
            Change(ChangeKind.FIX, "Fixed a build error in the navigation menu code introduced in 0.3.1."),
        ),
        "0.3.2" to listOf(
            Change(ChangeKind.SECURITY, "The build now checks the downloaded Gradle distribution against a pinned SHA-256 checksum."),
        ),
        "0.3.1" to listOf(
            Change(ChangeKind.IMPROVEMENT, "Refreshed look: consistent colours, type and spacing in light, dark and AMOLED themes, with clear success, warning and information status colours."),
            Change(ChangeKind.IMPROVEMENT, "Smoother screen changes and haptic feedback in the menu; animations are skipped when system animations are turned off."),
            Change(ChangeKind.IMPROVEMENT, "Accessibility: settings switches act as single controls for screen readers, clearer button descriptions, and PIN and password fields stay visible above the keyboard."),
        ),
        "0.3.0" to listOf(
            Change(ChangeKind.NEW, "New VideoSphere app icon (adaptive, round and themed variants)."),
            Change(ChangeKind.NEW, "About > PatronHubDevs Release Integrity: import an official release manifest (.json) from your storage, view it, and verify the installed app's package, version, signing certificate and APK SHA-256 against it."),
            Change(ChangeKind.SECURITY, "Manifests are validated strictly before use, stored privately and never trusted just because they say PatronHubDevs: authenticity is shown as not verified."),
        ),
        "0.2.0" to listOf(
            Change(ChangeKind.NEW, "Unlock the private vault with a 6-8 digit PIN or, where your device supports strong biometrics, fingerprint or face. The Master Password always works."),
            Change(ChangeKind.NEW, "Security Center: see which unlock methods are on, change the Master Password, set or remove the PIN, turn biometric unlock on or off and check biometric availability."),
            Change(ChangeKind.NEW, "Left dashboard panel: a permanent panel on tablets and a slide-out menu on phones, replacing the bottom bar."),
            Change(ChangeKind.SECURITY, "PIN attempts are throttled and the PIN is disabled after 10 failures; the vault re-locks 30 seconds after the app is left."),
            Change(ChangeKind.IMPROVEMENT, "Appearance and Playback settings are separate dashboard pages."),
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
