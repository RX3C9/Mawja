package app.mawja.android.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

private val ReleaseJson = Json { ignoreUnknownKeys = true }
private const val SHA256_PREFIX = "sha256:"
private const val APK_SUFFIX = ".apk"

/** APK name prefixes, newest first: releases are `mawja-*.apk`; `flow-*.apk` is still accepted from older releases. */
private val ApkPrefixes = listOf("mawja", "flow")
private val NightlyApk = Regex("""(?:mawja|flow)-nightly-(\d+)\.apk""", RegexOption.IGNORE_CASE)

private fun GitHubAsset.isNamed(name: String) = this.name.equals(name, ignoreCase = true)

private fun GitHubAsset.isFoss() = ApkPrefixes.any { name.startsWith("$it-foss", ignoreCase = true) }

private fun GitHubAsset.isSplitFor(abi: String) = ApkPrefixes.any { isNamed("$it-$abi$APK_SUFFIX") }

@Serializable
internal data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
internal data class GitHubAsset(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    val size: Long = 0,
    val digest: String? = null,
)

internal fun parseGitHubRelease(json: String): GitHubRelease = ReleaseJson.decodeFromString(GitHubRelease.serializer(), json)

/** [release] as an [AppRelease] when it is newer than [currentVersion], otherwise null. */
internal fun GitHubRelease.toAppReleaseIfNewer(
    currentVersion: String,
    supportedAbis: List<String>,
): AppRelease? {
    if (tagName.isBlank() || !AppVersions.isNewer(tagName, currentVersion)) return null
    return AppRelease(
        version = AppVersions.normalize(tagName),
        tag = tagName,
        notes = body.orEmpty(),
        publishedAt = publishedAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        pageUrl = htmlUrl,
        apk = selectApk(assets, supportedAbis)?.toReleaseApk(),
    )
}

/**
 * The rolling nightly release as an [AppRelease] when its build is newer than [currentRun]. Nightly
 * builds are told apart by their CI run number, which the APK's name carries, so a local build
 * (run 0) never offers one.
 */
internal fun GitHubRelease.toNightlyReleaseIfNewer(currentRun: Int): AppRelease? {
    if (currentRun <= 0) return null
    val (apk, run) =
        assets
            .firstNotNullOfOrNull { asset -> NightlyApk.matchEntire(asset.name)?.let { asset to it.groupValues[1].toInt() } }
            ?: return null
    if (run <= currentRun) return null
    return AppRelease(
        version = "nightly.$run",
        tag = tagName,
        notes = body.orEmpty(),
        publishedAt = publishedAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        pageUrl = htmlUrl,
        apk = apk.toReleaseApk(),
    )
}

/**
 * The github-flavour APK for this device: the split build for its preferred ABI, else the universal
 * `mawja.apk` (or an older `flow.apk`), else any github APK. Foss builds are never picked; they are
 * signed for other stores.
 */
internal fun selectApk(
    assets: List<GitHubAsset>,
    supportedAbis: List<String>,
): GitHubAsset? {
    val github = assets.filter { it.name.endsWith(APK_SUFFIX, ignoreCase = true) && !it.isFoss() }
    val splits = github.filter { asset -> supportedAbis.any { abi -> asset.isSplitFor(abi) } }
    if (splits.isNotEmpty()) {
        return supportedAbis.firstNotNullOfOrNull { abi ->
            ApkPrefixes.firstNotNullOfOrNull { prefix -> splits.firstOrNull { it.isNamed("$prefix-$abi$APK_SUFFIX") } }
        }
    }
    val publishesSplits = github.any { asset -> ApkPrefixes.any { asset.name.startsWith("$it-", ignoreCase = true) } }
    val universal = ApkPrefixes.firstNotNullOfOrNull { prefix -> github.firstOrNull { it.isNamed("$prefix$APK_SUFFIX") } }
    if (publishesSplits && universal == null) return null
    return universal ?: github.firstOrNull()
}

private fun GitHubAsset.toReleaseApk(): ReleaseApk =
    ReleaseApk(
        name = name,
        url = downloadUrl,
        sizeBytes = size,
        sha256 = digest?.takeIf { it.startsWith(SHA256_PREFIX) }?.removePrefix(SHA256_PREFIX)?.lowercase(),
    )
