package com.cabina360.operator.ui

import com.cabina360.operator.data.local.LocalVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoDeliveryStatusTest {
    @Test
    fun `uploaded video stays processing until backend reports ready`() {
        assertEquals(VideoDeliveryStage.PROCESSING, video(uploadState = "UPLOADED", status = "UPLOADED").deliveryStatus().stage)
        assertEquals(VideoDeliveryStage.READY, video(uploadState = "UPLOADED", status = "READY").deliveryStatus().stage)
    }

    @Test
    fun `expired remote state takes priority over local upload state`() {
        assertEquals(VideoDeliveryStage.EXPIRED, video(uploadState = "UPLOADED", status = "EXPIRED").deliveryStatus().stage)
    }

    @Test
    fun `upload progress and failures have explicit stages`() {
        assertEquals(VideoDeliveryStage.UPLOADING, video(uploadState = "UPLOADING", processingState = "COMPLETED").deliveryStatus().stage)
        assertEquals(VideoDeliveryStage.ERROR, video(uploadState = "FAILED", processingState = "COMPLETED").deliveryStatus().stage)
    }

    @Test
    fun `new capture waits for operator approval`() {
        assertEquals(
            VideoDeliveryStage.REVIEW,
            video(uploadState = "AWAITING_APPROVAL", processingState = "AWAITING_APPROVAL").deliveryStatus().stage,
        )
    }

    @Test
    fun `processed take waits for the operator before uploading`() {
        assertEquals(
            VideoDeliveryStage.REVIEW,
            video(uploadState = "AWAITING_APPROVAL", processingState = "COMPLETED").deliveryStatus().stage,
        )
        assertEquals(
            VideoDeliveryStage.PROCESSING,
            video(uploadState = "AWAITING_APPROVAL", processingState = "PROCESSING").deliveryStatus().stage,
        )
    }

    private fun video(
        uploadState: String,
        status: String = "SAVED",
        processingState: String = "PENDING",
    ) = LocalVideo(
        id = "video-id",
        eventId = "event-id",
        localPath = null,
        status = status,
        publicUrl = "https://example.test/v/token/",
        captureState = "SAVED",
        processingState = processingState,
        uploadState = uploadState,
    )
}
