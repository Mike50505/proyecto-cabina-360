package com.cabina360.operator.ui

import com.cabina360.operator.data.local.LocalVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class FinalPreviewSourceTest {
    private val anyFileExists: (String) -> Boolean = { true }
    private val noFileExists: (String) -> Boolean = { false }

    @Test
    fun `effects applied on the phone are shown from the local final file right away`() {
        val video = video(effect = "SLOW_MOTION", processingState = "COMPLETED", uploadState = "PENDING")
        assertEquals(FinalPreviewSource.LOCAL, video.finalPreviewSource(anyFileExists))
    }

    @Test
    fun `local file is preferred even after the server finishes`() {
        val video = video(effect = "NORMAL", processingState = "COMPLETED", status = "READY")
        assertEquals(FinalPreviewSource.LOCAL, video.finalPreviewSource(anyFileExists))
    }

    @Test
    fun `nothing is shown while effects and music are still being applied`() {
        val video = video(effect = "NORMAL", processingState = "PROCESSING")
        assertEquals(FinalPreviewSource.NONE, video.finalPreviewSource(anyFileExists))
    }

    @Test
    fun `server-side effects wait for the backend before showing the final video`() {
        for (effect in listOf("REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE")) {
            val uploading = video(effect = effect, processingState = "COMPLETED", uploadState = "UPLOADING")
            val ready = video(effect = effect, processingState = "COMPLETED", uploadState = "UPLOADED", status = "READY")
            assertEquals(effect, FinalPreviewSource.NONE, uploading.finalPreviewSource(anyFileExists))
            assertEquals(effect, FinalPreviewSource.REMOTE, ready.finalPreviewSource(anyFileExists))
        }
    }

    @Test
    fun `effects finished on the phone are shown locally before uploading`() {
        for (effect in listOf("REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE")) {
            val video = video(effect = effect, processingState = "COMPLETED", uploadState = "AWAITING_APPROVAL", temporalRendered = true)
            assertEquals(effect, FinalPreviewSource.LOCAL, video.finalPreviewSource(anyFileExists))
        }
    }

    @Test
    fun `missing local file falls back to the public stream`() {
        val video = video(effect = "NORMAL", processingState = "COMPLETED", status = "READY")
        assertEquals(FinalPreviewSource.REMOTE, video.finalPreviewSource(noFileExists))
    }

    private fun video(
        effect: String,
        processingState: String,
        uploadState: String = "PENDING",
        status: String = "SAVED",
        temporalRendered: Boolean = false,
    ) = LocalVideo(
        id = "video-id",
        eventId = "event-id",
        localPath = "/videos/video-id_final.mp4",
        finalPath = "/videos/video-id_final.mp4",
        status = status,
        publicUrl = "https://example.test/v/token/",
        captureState = "SAVED",
        processingState = processingState,
        uploadState = uploadState,
        processingConfigJson = """{"effect_mode":"$effect","temporal_rendered":$temporalRendered}""",
    )
}
