package com.cabina360.operator.data.video

import android.content.Context
import com.cabina360.operator.BuildConfig
import com.cabina360.operator.data.remote.CabinaApi
import com.cabina360.operator.data.remote.CatalogAssetDto
import com.cabina360.operator.data.remote.networkJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal object CatalogFiles {
    private val filenamePattern = Regex("catalog_([a-f0-9]{32})\\.(png|webp|ttf|otf)")

    fun assetId(filename: String): String? {
        val hex = filenamePattern.matchEntire(filename)?.groupValues?.get(1) ?: return null
        return listOf(hex.take(8), hex.substring(8, 12), hex.substring(12, 16), hex.substring(16, 20), hex.substring(20))
            .joinToString("-")
    }

    fun file(context: Context, filename: String): File = File(context.filesDir, "design-catalog/$filename")
}

class DesignCatalog(private val context: Context, private val api: CabinaApi) {
    private val preferences = context.getSharedPreferences("design_catalog", Context.MODE_PRIVATE)
    private val downloads = Mutex()

    fun cached(): List<CatalogAssetDto> = preferences.getString("assets", null)?.let {
        runCatching { networkJson.decodeFromString<List<CatalogAssetDto>>(it) }.getOrNull()
    }.orEmpty()

    suspend fun refresh(): List<CatalogAssetDto> {
        if (BuildConfig.LOCAL_ONLY) return emptyList()
        return api.designCatalog().also { preferences.edit().putString("assets", networkJson.encodeToString(it)).apply() }
    }

    suspend fun ensureTemplate(template: OverlayTemplate) {
        val files = OverlayRenderer.bitmapPaths(template).map { it.substringAfterLast('/') } +
            template.elements.filter { it.isText }.map { it.font }
        files.distinct().forEach { ensureFile(it) }
    }

    suspend fun ensureFile(filename: String) {
        val id = CatalogFiles.assetId(filename) ?: return
        if (BuildConfig.LOCAL_ONLY) return
        withContext(Dispatchers.IO) {
            val destination = CatalogFiles.file(context, filename)
            if (destination.isFile) return@withContext
            downloads.withLock {
                if (destination.isFile) return@withLock
                val response = api.designAsset(id)
                if (!response.isSuccessful) throw HttpException(response)
                val body = response.body() ?: throw IOException("El recurso no está disponible.")
                body.use {
                    val expected = response.headers()["X-Asset-SHA256"]
                    val digest = MessageDigest.getInstance("SHA-256")
                    val parent = requireNotNull(destination.parentFile)
                    parent.mkdirs()
                    val temporary = File.createTempFile("resource-", ".download", parent)
                    try {
                        var received = 0L
                        it.byteStream().use { input ->
                            temporary.outputStream().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    received += read
                                    if (received > MAX_SIZE) throw IOException("El recurso supera el tamaño admitido.")
                                    digest.update(buffer, 0, read)
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                        val actual = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
                        if (received == 0L || expected != actual) throw IOException("El recurso se descargó incompleto.")
                        Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    } finally {
                        temporary.delete()
                    }
                }
            }
        }
    }

    private companion object {
        const val MAX_SIZE = 8 * 1024 * 1024
    }
}
