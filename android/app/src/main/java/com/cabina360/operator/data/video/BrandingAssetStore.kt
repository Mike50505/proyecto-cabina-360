package com.cabina360.operator.data.video

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

class BrandingAssetStore(context: Context) {
    private val resolver = context.contentResolver
    private val directory = File(context.filesDir, DIRECTORY)

    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        resolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "No se pudo abrir la imagen seleccionada." }
            save(input)
        }
    }

    suspend fun import(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val temporary = File.createTempFile("cover-", ".jpg", directory.apply(File::mkdirs))
        try {
            FileOutputStream(temporary).use { output ->
                require(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)) { "No se pudo preparar la foto." }
                output.fd.sync()
            }
            temporary.inputStream().use(::save)
        } finally {
            temporary.delete()
        }
    }

    suspend fun importDownloaded(assetId: String, input: InputStream): File = withContext(Dispatchers.IO) {
        require(ASSET_ID.matches(assetId)) { "El identificador del logo no es válido." }
        val savedId = save(input)
        require(savedId == assetId) { "El checksum del logo descargado no coincide." }
        fileFor(savedId)
    }

    fun contains(assetId: String): Boolean = ASSET_ID.matches(assetId) && fileFor(assetId).isFile

    private fun save(input: InputStream): String {
        directory.mkdirs()
        val temporary = File(directory, ".${UUID.randomUUID()}.tmp")
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            input.use {
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = it.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_ASSET_BYTES) { "El logo debe pesar máximo 5 MB." }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            require(total > 0) { "La imagen seleccionada está vacía." }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temporary.absolutePath, options)
            require(options.outWidth in 1..MAX_IMAGE_EDGE && options.outHeight in 1..MAX_IMAGE_EDGE) {
                "Selecciona una imagen válida de máximo 4096 × 4096 px."
            }
            val assetId = digest.digest().joinToString("") { "%02x".format(it) }
            val destination = fileFor(assetId)
            if (destination.exists()) {
                temporary.delete()
            } else {
                require(temporary.renameTo(destination)) { "No se pudo guardar el logo." }
            }
            assetId
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    fun fileFor(assetId: String): File = File(directory, "$assetId.image")

    companion object {
        private val ASSET_ID = Regex("^[a-f0-9]{64}$")
        private const val DIRECTORY = "branding"
        private const val MAX_ASSET_BYTES = 5L * 1024 * 1024
        private const val MAX_IMAGE_EDGE = 4096
    }
}
