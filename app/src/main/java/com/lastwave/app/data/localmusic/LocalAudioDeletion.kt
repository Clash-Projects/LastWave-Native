package com.lastwave.app.data.localmusic

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.playlist.PlaylistRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

internal sealed interface DeleteResult {
    data class Request(val uri: Uri, val sender: IntentSender) : DeleteResult
    data class Deleted(val urls: Set<String>) : DeleteResult
    object Failed : DeleteResult
}

internal enum class DeleteStep { CANCEL, RETRY, VERIFY }

// Q grants permission to retry. R+ performs the deletion itself, never delete twice.
internal fun afterConsent(approved: Boolean, sdk: Int): DeleteStep = when {
    !approved -> DeleteStep.CANCEL
    sdk >= 30 -> DeleteStep.VERIFY
    else -> DeleteStep.RETRY
}

internal fun deletionVerified(affected: Boolean, rowGone: Boolean, fileExists: Boolean) =
    affected && rowGone && !fileExists

class LocalAudioDeletion @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlists: PlaylistRepository,
    private val downloads: DownloadedTrackDao,
    private val library: LocalMusicLibrary,
) {
    private val resolver get() = context.contentResolver

    // Only accept a single indexed audio row or an audio document from a granted folder.
    // No filename searches, collection deletes, arbitrary providers or raw filesystem fallback.
    @Suppress("DEPRECATION")
    private fun mediaRow(path: String): Uri? {
        val collection = if (path.substringAfterLast('.').lowercase() in setOf("dsf", "dff"))
            MediaStore.Files.getContentUri("external") else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        return resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DATA} = ?", arrayOf(path), null)?.use {
            if (it.count == 1 && it.moveToFirst()) ContentUris.withAppendedId(collection, it.getLong(0)) else null
        }
    }

    private fun documentFor(file: File, url: String): Uri? {
        val tree = library.getFolderForTrack(url) ?: return null
        if (tree.authority != "com.android.externalstorage.documents") return null
        val volume = DocumentsContract.getTreeDocumentId(tree).substringBefore(':')
        val base = if (volume == "primary") android.os.Environment.getExternalStorageDirectory() else File("/storage", volume)
        if (!file.path.startsWith(base.path + "/")) return null
        val id = volume + ":" + file.relativeTo(base).invariantSeparatorsPath
        return DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    internal suspend fun delete(url: String, consentUri: Uri? = null): DeleteResult {
        if (playlists.getLocalSongs()?.tracks?.none { it.url == url } != false) return DeleteResult.Failed
        val path = when {
            url.startsWith("/") -> url
            url.startsWith("file://") -> Uri.parse(url).path ?: return DeleteResult.Failed
            url.startsWith("content://") -> null
            else -> return DeleteResult.Failed
        }
        val file = path?.let(::File)
        val uri = consentUri ?: if (file != null) {
            if (!file.isFile || file.canonicalPath != path || !LocalAudioFormats.isSupported(file.name)) return DeleteResult.Failed
            mediaRow(file.path) ?: documentFor(file, url) ?: return DeleteResult.Failed
        } else Uri.parse(url)
        val media = uri.authority == MediaStore.AUTHORITY &&
            uri.path?.matches(Regex("/external/(audio/media|file)/[0-9]+")) == true
        val document = !media && DocumentsContract.isDocumentUri(context, uri) &&
            DocumentsContract.isTreeUri(uri) && resolver.persistedUriPermissions.any {
                it.isWritePermission && it.uri.authority == uri.authority &&
                    DocumentsContract.isTreeUri(it.uri) &&
                    DocumentsContract.getTreeDocumentId(it.uri) == DocumentsContract.getTreeDocumentId(uri)
            }
        if (!media && !document) return DeleteResult.Failed
        val verifyOnly = consentUri != null && Build.VERSION.SDK_INT >= 30
        if (!verifyOnly) {
            if (consentUri != null && (if (path != null) mediaRow(path) else Uri.parse(url)) != uri) return DeleteResult.Failed
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.count == 1 && it.moveToFirst()) it.getString(0) else null
            } ?: return DeleteResult.Failed
            if (!LocalAudioFormats.isSupported(name) || (file != null && name != file.name)) return DeleteResult.Failed
        }
        val affected = when {
            verifyOnly -> true
            document -> DocumentsContract.deleteDocument(resolver, uri)
            Build.VERSION.SDK_INT >= 30 -> return DeleteResult.Request(uri,
                MediaStore.createDeleteRequest(resolver, listOf(uri)).intentSender)
            else -> try {
                resolver.delete(uri, null, null) == 1
            } catch (error: SecurityException) {
                if (Build.VERSION.SDK_INT == 29 && error is RecoverableSecurityException && consentUri == null)
                    return DeleteResult.Request(uri, error.userAction.actionIntent.intentSender)
                throw error
            }
        }
        val gone = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { it.count == 0 } == true
        } catch (_: java.io.FileNotFoundException) { true }
        if (!deletionVerified(affected, gone, file?.exists() == true)) return DeleteResult.Failed
        val aliases = setOfNotNull(url, uri.toString(), path, file?.let { Uri.fromFile(it).toString() })
        library.removeTracks(aliases)
        downloads.getAllList().filter { it.filePath in aliases || it.mediaStoreUri in aliases }.forEach {
            downloads.deleteById(it.id)
        }
        library.cleanupOrphansAsync()
        return DeleteResult.Deleted(aliases)
    }
}
