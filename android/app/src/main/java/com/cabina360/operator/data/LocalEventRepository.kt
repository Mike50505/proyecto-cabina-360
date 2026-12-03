package com.cabina360.operator.data

import com.cabina360.operator.data.local.EventDao
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.remote.CreateEventRequest
import com.cabina360.operator.data.remote.EventDto
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.remote.EventTypeDto
import com.cabina360.operator.data.remote.VideoDto
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

/** Tipos de evento de la edición local: mismos códigos y nombres que el catálogo del servidor. */
object LocalEventTypes {
    val all: List<EventTypeDto> = listOf(
        EventTypeDto("wedding", "wedding", "Boda", "favorite"),
        EventTypeDto("quinceanera", "quinceanera", "XV años", "celebration"),
        EventTypeDto("birthday", "birthday", "Cumpleaños", "cake"),
        EventTypeDto("graduation", "graduation", "Graduación", "school"),
        EventTypeDto("corporate", "corporate", "Evento empresarial", "business"),
        EventTypeDto("party", "party", "Fiesta", "nightlife"),
        EventTypeDto("other", "other", "Otro", "more_horiz"),
    )

    fun byCode(code: String): EventTypeDto? = all.firstOrNull { it.code == code }

    /** El nombre se guarda en la base local; si ya no existe, se trata como "Otro". */
    fun byName(name: String): EventTypeDto = all.firstOrNull { it.name == name } ?: all.last()
}

/**
 * Eventos de la edición local: viven solo en la base de datos del teléfono y funcionan sin red.
 * Expone la misma interfaz que el repositorio con servidor, así las pantallas no cambian.
 */
class LocalEventRepository(
    private val dao: EventDao,
    private val now: () -> Instant = Instant::now,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : EventRepository {
    override fun observeEvents(): Flow<List<LocalEvent>> = dao.observeAll()

    override suspend fun refresh() = Unit

    override suspend fun eventTypes(): List<EventTypeDto> = LocalEventTypes.all

    override suspend fun details(eventId: String): EventDto =
        requireNotNull(dao.getById(eventId)) { "El evento ya no está en el teléfono." }.toDto()

    /** Los videos de un evento local se listan desde la base de videos; el kiosco no existe aquí. */
    override suspend fun videos(eventId: String): List<VideoDto> = emptyList()

    override suspend fun create(request: CreateEventRequest): EventDto {
        val type = LocalEventTypes.byCode(request.eventType) ?: LocalEventTypes.all.last()
        val event = LocalEvent(
            id = newId(),
            name = request.name.trim(),
            description = request.description.trim(),
            typeName = type.name,
            eventDate = request.eventDate,
            status = "ACTIVE",
            publicUrl = "",
            settingsJson = json.encodeToString(request.settings),
            updatedAt = now().toString(),
        )
        dao.upsertAll(listOf(event))
        return event.toDto()
    }

    override suspend fun delete(eventId: String) = dao.deleteById(eventId)

    override suspend fun finish(eventId: String) {
        val event = requireNotNull(dao.getById(eventId)) { "El evento ya no está en el teléfono." }
        if (event.status == "FINISHED") return
        check(event.status == "ACTIVE") { "Solo se puede finalizar un evento activo." }
        dao.upsertAll(listOf(event.copy(status = "FINISHED", updatedAt = now().toString())))
    }

    override suspend fun update(
        eventId: String,
        name: String,
        eventType: String,
        settings: EventSettingsDto,
    ): EventDto {
        val current = requireNotNull(dao.getById(eventId)) { "El evento ya no está en el teléfono." }
        val type = LocalEventTypes.byCode(eventType) ?: LocalEventTypes.all.last()
        val updated = current.copy(
            name = name.trim(),
            typeName = type.name,
            settingsJson = json.encodeToString(settings),
            updatedAt = now().toString(),
        )
        dao.upsertAll(listOf(updated))
        return updated.toDto()
    }

    private fun LocalEvent.toDto(): EventDto {
        val type = LocalEventTypes.byName(typeName)
        return EventDto(
            id = id,
            name = name,
            description = description,
            eventType = type.code,
            eventTypeDetail = type,
            eventDate = eventDate,
            status = status,
            settings = runCatching { json.decodeFromString<EventSettingsDto>(settingsJson) }
                .getOrDefault(EventSettingsDto()),
            publicUrl = publicUrl,
            updatedAt = updatedAt,
        )
    }

    private companion object {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    }
}
