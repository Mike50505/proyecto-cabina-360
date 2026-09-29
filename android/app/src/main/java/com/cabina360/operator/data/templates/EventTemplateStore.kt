package com.cabina360.operator.data.templates

import android.content.Context
import com.cabina360.operator.data.remote.EventSettingsDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.util.UUID

@Serializable
data class EventTemplate(
    val id: String,
    val name: String,
    val settings: EventSettingsDto,
    val createdAt: String,
    val updatedAt: String,
)

class EventTemplateStore(context: Context) {
    private val directory = File(context.filesDir, "event_templates")
    private val manifest = File(directory, "templates.json")
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    suspend fun list(): List<EventTemplate> = withContext(Dispatchers.IO) { readTemplates() }

    suspend fun save(name: String, settings: EventSettingsDto): List<EventTemplate> = withContext(Dispatchers.IO) {
        val normalizedName = normalizeTemplateName(name)
        val now = Instant.now().toString()
        val existing = readTemplates().firstOrNull { it.name.equals(normalizedName, ignoreCase = true) }
        val template = EventTemplate(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = normalizedName,
            settings = settings.copy(overlayAssetId = "", coverAssetId = ""),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        writeTemplates(readTemplates().filterNot { it.id == template.id } + template)
        readTemplates()
    }

    suspend fun delete(id: String): List<EventTemplate> = withContext(Dispatchers.IO) {
        writeTemplates(readTemplates().filterNot { it.id == id })
        readTemplates()
    }

    private fun readTemplates(): List<EventTemplate> = runCatching {
        json.decodeFromString<List<EventTemplate>>(manifest.readText())
    }.getOrDefault(emptyList()).sortedByDescending(EventTemplate::updatedAt)

    private fun writeTemplates(templates: List<EventTemplate>) {
        directory.mkdirs()
        val temporary = File(directory, ".templates-${UUID.randomUUID()}.tmp")
        temporary.writeText(json.encodeToString(templates))
        if (!temporary.renameTo(manifest)) {
            temporary.copyTo(manifest, overwrite = true)
            temporary.delete()
        }
    }
}

internal fun normalizeTemplateName(value: String): String {
    val normalized = value.trim().replace(Regex("\\s+"), " ").take(40)
    require(normalized.isNotBlank()) { "Escribe un nombre para la plantilla." }
    return normalized
}
