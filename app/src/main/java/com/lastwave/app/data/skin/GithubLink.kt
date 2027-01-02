package com.lastwave.app.data.skin

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class GithubRepo(val owner: String, val name: String) {
    override fun toString() = "$owner/$name"

    val page get() = "https://github.com/$owner/$name"

    fun raw(ref: String, path: List<String>): HttpUrl =
        "https://raw.githubusercontent.com".toHttpUrl().newBuilder().addPathSegment(owner).addPathSegment(name).addPathSegment(ref)
            .apply { path.forEach(::addPathSegment) }.build()

    companion object {
        private val Name = Regex("[A-Za-z0-9._-]{1,100}")

        fun of(owner: String, name: String): GithubRepo? =
            GithubRepo(owner, name.removeSuffix(".git")).takeIf { Name.matches(it.owner) && Name.matches(it.name) && it.name.any { c -> c != '.' } }

        fun read(text: String): GithubRepo? = text.split('/').takeIf { it.size == 2 }?.let { (owner, name) -> of(owner, name) }
    }
}

/** What a link to GitHub points at: a [file], a release's files, or a folder, which is the whole repo when [path] is empty. */
data class GithubLink(
    val repo: GithubRepo,
    val ref: String = HEAD,
    val path: List<String> = emptyList(),
    val tag: String? = null,
    val file: HttpUrl? = null,
) {
    companion object {
        /** The default branch, whatever it is called. */
        const val HEAD = "HEAD"
        private val Packages = setOf("lwp", "zip")
        private val Manifests = PluginKind.entries.map { it.manifest }

        /** `owner/repo`, or any address of a repo, folder, file or release; null when it is none of these. */
        fun parse(text: String): GithubLink? {
            val typed = text.trim()
            val url = when {
                "://" in typed -> typed
                typed.substringBefore('/').endsWith(".com") -> "https://$typed"
                else -> "https://github.com/$typed"
            }.toHttpUrlOrNull() ?: return null
            val parts = url.pathSegments.filter { it.isNotEmpty() }
            val repo = if (parts.size >= 2) GithubRepo.of(parts[0], parts[1]) else null
            val rest = parts.drop(2)
            return when {
                repo == null -> null
                url.host == "raw.githubusercontent.com" -> {
                    val from = if (rest.firstOrNull() == "refs") rest.drop(2) else rest
                    if (from.size < 2) null else at(repo, from[0], from.drop(1))
                }
                url.host != "github.com" && url.host != "www.github.com" -> null
                rest.size >= 2 && rest[0] in setOf("tree", "blob", "raw") -> at(repo, rest[1], rest.drop(2))
                rest.size == 4 && rest[0] == "releases" && rest[1] == "download" ->
                    GithubLink(repo, file = "https://github.com".toHttpUrl().newBuilder().apply { parts.forEach(::addPathSegment) }.build())
                rest.size == 3 && rest[0] == "releases" && rest[1] == "tag" -> GithubLink(repo, tag = rest[2])
                else -> GithubLink(repo)
            }
        }

        private fun at(repo: GithubRepo, ref: String, path: List<String>): GithubLink {
            val name = path.lastOrNull().orEmpty()
            return when {
                name in Manifests -> GithubLink(repo, ref, path.dropLast(1))
                name.substringAfterLast('.', "").lowercase() in Packages -> GithubLink(repo, file = repo.raw(ref, path))
                else -> GithubLink(repo, ref, path)
            }
        }
    }
}
