package com.cabina360.operator.data

import com.cabina360.operator.data.local.EventDao
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.remote.CreateEventRequest
import com.cabina360.operator.data.remote.EventSettingsDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.cabina360.operator.data.sync.savedLocally
import java.time.Instant

class LocalEventRepositoryTest {
    private val dao = FakeEventDao()
    private val repository = LocalEventRepository(
        dao = dao,
        now = { Instant.parse("2026-11-28T10:00:00Z") },
        newId = { "evento-1" },
    )

    @Test
    fun `finishing an event keeps it in the list as finished`() = runTest {
        repository.create(request())
        repository.finish("evento-1")
        repository.finish("evento-1")
        assertEquals("FINISHED", repository.observeEvents().first().single().status)
    }

    @Test
    fun `local event types use the same codes as the server catalog`() {
        assertEquals(
            listOf("wedding", "quinceanera", "birthday", "graduation", "corporate", "party", "other"),
            LocalEventTypes.all.map { it.code },
        )
    }

    @Test
    fun `created events are active, trimmed and have no public link`() = runTest {
        val created = repository.create(request(name = "  Fiesta de Ana  ", type = "quinceanera"))

        assertEquals("evento-1", created.id)
        assertEquals("Fiesta de Ana", created.name)
        assertEquals("quinceanera", created.eventType)
        assertEquals("XV años", created.eventTypeDetail.name)
        assertEquals("ACTIVE", created.status)
        assertEquals("", created.publicUrl)
        assertEquals("XV años", dao.getById("evento-1")?.typeName)
    }

    @Test
    fun `settings survive the round trip through the local database`() = runTest {
        repository.create(request(settings = EventSettingsDto(durationSeconds = 12)))

        val details = repository.details("evento-1")

        assertEquals(12, details.settings.durationSeconds)
    }

    @Test
    fun `updating keeps the same event and replaces its values`() = runTest {
        repository.create(request(name = "Boda", type = "wedding"))

        repository.update("evento-1", " Boda de Luis ", "party", EventSettingsDto(durationSeconds = 6))

        val rows = repository.observeEvents().first()
        assertEquals(1, rows.size)
        assertEquals("Boda de Luis", rows.single().name)
        assertEquals("Fiesta", rows.single().typeName)
        assertEquals(6, repository.details("evento-1").settings.durationSeconds)
    }

    @Test
    fun `local events never have videos from a server and refresh does nothing`() = runTest {
        repository.create(request())

        repository.refresh()

        assertTrue(repository.videos("evento-1").isEmpty())
    }

    @Test
    fun `deleting an event removes only that event`() = runTest {
        repository.create(request(name = "Uno"))
        val other = LocalEventRepository(dao, newId = { "evento-2" }).create(request(name = "Dos"))

        repository.delete("evento-1")

        assertEquals(listOf(other.id), repository.observeEvents().first().map { it.id })
    }

    @Test
    fun `unknown events are reported instead of invented`() = runTest {
        val error = runCatching { repository.details("no-existe") }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertNull(dao.getById("no-existe"))
    }

    private fun request(
        name: String = "Evento",
        type: String = "party",
        settings: EventSettingsDto = EventSettingsDto(),
    ) = CreateEventRequest(
        name = name,
        eventType = type,
        eventDate = "2026-12-05T20:00:00Z",
        settings = settings,
    )
}

private class FakeEventDao : EventDao {
    private val rows = MutableStateFlow<Map<String, LocalEvent>>(emptyMap())

    override fun observeAll(): Flow<List<LocalEvent>> = rows.map { it.values.toList() }

    override fun observeById(id: String): Flow<LocalEvent?> = rows.map { it[id] }

    override suspend fun getById(id: String): LocalEvent? = rows.value[id]

    override suspend fun upsertAll(events: List<LocalEvent>) {
        rows.value = rows.value + events.associateBy { it.id }
    }

    override suspend fun clear() {
        rows.value = emptyMap()
    }

    override suspend fun clearSynced() {
        rows.value = rows.value.filterValues { it.pendingRequest != null }
    }

    override suspend fun pendingEvents(operatorId: String) =
        rows.value.values.filter { it.pendingOperator == operatorId && it.pendingRequest != null }

    override suspend fun deleteById(id: String) {
        rows.value = rows.value - id
    }
}

class SavedLocallyTest {
    @Test
    fun `a video saved on the phone is ready to play without any link or network state`() {
        val pending = com.cabina360.operator.data.local.LocalVideo(
            id = "video-1",
            eventId = "evento-1",
            localPath = "/data/x/final.mp4",
            status = "PENDING_UPLOAD",
            publicUrl = null,
            finalPath = "/data/x/final.mp4",
            uploadState = "PENDING",
            processingState = "COMPLETED",
        )

        val saved = pending.savedLocally(sizeBytes = 2048, at = Instant.parse("2026-11-28T10:00:00Z"))

        assertEquals("READY", saved.status)
        assertEquals("UPLOADED", saved.uploadState)
        assertEquals("2026-11-28T10:00:00Z", saved.uploadedAt)
        assertEquals(2048L, saved.sizeBytes)
        assertNull(saved.publicUrl)
        assertNull(saved.publicToken)
        assertEquals("/data/x/final.mp4", saved.finalPath)
    }
}
