package com.cabina360.operator.data.video

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class ImportedAudio(val id: String, val name: String)

@Serializable
data class AudioLibraryItem(
    val id: String,
    val name: String,
    val favorite: Boolean = false,
    val addedAt: String = Instant.EPOCH.toString(),
)

class AudioAssetStore(private val context: Context) {
    private val directory = File(context.filesDir, "audio")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    suspend fun import(uri: Uri): ImportedAudio = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty()
        val name = displayName(uri).take(100).ifBlank { "Audio del evento" }
        val extension = name.substringAfterLast('.', "").lowercase()
        require(mime.startsWith("audio/") || extension in SUPPORTED_EXTENSIONS) { "Selecciona un archivo MP3, M4A, AAC, WAV, OGG o FLAC válido." }
        val temporary = File(directory.apply(File::mkdirs), ".${UUID.randomUUID()}.tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "No se pudo abrir el audio seleccionado." }
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_BYTES) { "El audio debe pesar máximo 30 MB." }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            require(total > 0) { "El archivo de audio está vacío." }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(temporary.absolutePath)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                require(duration > 0L) { "No se pudo leer la duración del audio." }
            } finally {
                retriever.release()
            }
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            val destination = fileFor(id)
            if (destination.exists()) temporary.delete() else require(temporary.renameTo(destination)) { "No se pudo guardar el audio." }
            val previous = listInternal().firstOrNull { it.id == id }
            updateLibrary(
                listInternal().filterNot { it.id == id } + AudioLibraryItem(
                    id = id,
                    name = name,
                    favorite = previous?.favorite ?: false,
                    addedAt = previous?.addedAt ?: Instant.now().toString(),
                ),
            )
            ImportedAudio(id, name)
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    fun fileFor(id: String): File = File(directory, "$id.audio")

    suspend fun list(): List<AudioLibraryItem> = withContext(Dispatchers.IO) { listInternal() }

    suspend fun toggleFavorite(id: String): List<AudioLibraryItem> = withContext(Dispatchers.IO) {
        val updated = listInternal().map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
        updateLibrary(updated)
        listInternal()
    }

    private fun listInternal(): List<AudioLibraryItem> {
        val items = runCatching { json.decodeFromString<List<AudioLibraryItem>>(manifest.readText()) }.getOrDefault(emptyList())
        return items.filter { fileFor(it.id).isFile }.sortedWith(compareByDescending<AudioLibraryItem> { it.favorite }.thenByDescending { it.addedAt })
    }

    private fun updateLibrary(items: List<AudioLibraryItem>) {
        directory.mkdirs()
        val temporary = File(directory, ".library-${UUID.randomUUID()}.tmp")
        temporary.writeText(json.encodeToString(items))
        if (!temporary.renameTo(manifest)) {
            temporary.copyTo(manifest, overwrite = true)
            temporary.delete()
        }
    }

    private val manifest: File get() = File(directory, "library.json")

    private fun displayName(uri: Uri): String = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else "" }.orEmpty()

    companion object {
        private const val MAX_BYTES = 30L * 1024 * 1024
        private val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac")
    }
}
