package com.lastwave.app.data.skin

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** [list] is what a repo calls its list of them, [manifest] the file at the root of each. */
enum class PluginKind(val list: String, val manifest: String) {
    SKIN("index.json", "skin.json"),
    SOUND("sounds.json", "sound.json"),
}

/** What a GitHub link turned out to be. */
sealed interface GithubFind {
    /** The repo has a list of its own, which is now part of the online list. */
    data class Repo(val count: Int) : GithubFind

    /** Something to fetch with [PluginCatalog.fetch]. More than one: the user picks. */
    data class Packages(val all: List<GithubPackage>) : GithubFind
}

/** A file to download, or a folder to pack when [file] is null. */
data class GithubPackage(val name: String, val link: GithubLink, val file: HttpUrl?)

/** LastWave's own list and those of the repos the user added. */
@Singleton
class PluginCatalog @Inject constructor(
    @ApplicationContext context: Context,
    private val online: OnlineSkins,
) {
    private val prefs = context.getSharedPreferences("lastwave_plugin_repos", Context.MODE_PRIVATE)

    fun repos(kind: PluginKind): List<GithubRepo> = prefs.getString(kind.name, null).orEmpty().lines().mapNotNull { GithubRepo.read(it) }

    fun removeRepo(kind: PluginKind, repo: GithubRepo) = keep(kind, repos(kind) - repo)

    private fun keep(kind: PluginKind, repos: List<GithubRepo>) = prefs.edit().putString(kind.name, repos.joinToString("\n")).apply()

    /** [saved] is what was last loaded, without asking the network; it throws when there is none. */
    suspend fun load(kind: PluginKind, saved: Boolean): List<OnlineSkin> = coroutineScope {
        val added = repos(kind).map { repo -> async { listOf(repo, kind, saved) } }
        // LastWave's own first: an added repo cannot take the place of one of these.
        val combined = (online.list(kind, saved = saved) + added.awaitAll().flatten()).distinctBy { it.id }
        val releases = combined.flatMap { skin ->
            buildList {
                OnlineSkins.releaseRef(skin.download)?.let(::add)
                skin.older.forEach { past -> OnlineSkins.releaseRef(past.download)?.let(::add) }
            }
        }.distinct()
        val stats = releases.map { (repo, tag) ->
            async { (repo to tag) to online.releaseAssetStats(repo, tag, saved) }
        }.awaitAll().toMap()
        OnlineSkins.applyReleaseStats(combined, stats)
    }

    // One added repo that is gone or broken must not take the whole list with it.
    private suspend fun listOf(repo: GithubRepo, kind: PluginKind, saved: Boolean): List<OnlineSkin> = try {
        online.list(kind, repo, saved)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        if (saved) emptyList() else listOf(repo, kind, saved = true)
    }

    /** Looks at what the user pasted. Throws [SkinParser.InvalidSkin] with the reason when it leads nowhere. */
    suspend fun find(kind: PluginKind, text: String): GithubFind {
        val link = GithubLink.parse(text) ?: throw SkinParser.InvalidSkin("this is not a link to a GitHub repo")
        val folder = GithubPackage(link.path.lastOrNull() ?: link.repo.name, link, null)
        if (link.file != null) return GithubFind.Packages(listOf(GithubPackage(link.file.pathSegments.last(), link, link.file)))
        if (link.tag == null && (link.path.isNotEmpty() || link.ref != GithubLink.HEAD)) return GithubFind.Packages(listOf(folder))
        if (link.tag == null) {
            if (link.repo.toString().equals(OnlineSkins.OWN.toString(), ignoreCase = true)) throw SkinParser.InvalidSkin("this repo is already in the list")
            val listed = listOrNull(kind, link.repo)
            if (!listed.isNullOrEmpty()) {
                keep(kind, (repos(kind) + link.repo).distinctBy { it.toString().lowercase() })
                return GithubFind.Repo(listed.size)
            }
        }
        val files = online.releaseFiles(link.repo, link.tag).map { GithubPackage(it.pathSegments.last(), link, it) }
        if (files.isEmpty() && link.tag != null) throw SkinParser.InvalidSkin("this release has no .lwp file")
        return GithubFind.Packages(files.ifEmpty { listOf(folder) })
    }

    private suspend fun listOrNull(kind: PluginKind, repo: GithubRepo): List<OnlineSkin>? = try {
        online.list(kind, repo)
    } catch (_: OnlineSkins.HttpStatus) {
        null
    } catch (_: OnlineSkins.NotAList) {
        null
    }

    suspend fun fetch(kind: PluginKind, found: GithubPackage, target: File) = try {
        if (found.file != null) online.fetch(found.file, target) else online.fetchFolder(found.link, kind.manifest, target)
    } catch (e: OnlineSkins.HttpStatus) {
        throw if (e.code == 404) SkinParser.InvalidSkin("GitHub has nothing public at this link") else IOException(e)
    }

    /** A picture of the list, null when it cannot be had now. */
    suspend fun picture(url: HttpUrl): ByteArray? = try {
        online.picture(url)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
