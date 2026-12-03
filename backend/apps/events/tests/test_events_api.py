from datetime import timedelta
import hashlib
from unittest.mock import patch

from django.core.cache import cache
from django.core.files.uploadedfile import SimpleUploadedFile
from django.utils import timezone
from django.test import override_settings
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account
from apps.core.throttles import EventMutationRateThrottle
from apps.events.models import Event, EventType
from apps.storage.service import StorageService, get_storage_provider


def event_payload(event_type, **overrides):
    payload = {
        "name": "Boda Ana y Carlos",
        "description": "Nuestro evento de prueba",
        "event_type": str(event_type.id),
        "event_date": (timezone.now() + timedelta(days=7)).isoformat(),
        "token_pool_size": 3,
        "settings": {
            "resolution": "1080p",
            "camera_id": "back-main",
            "bitrate_mode": "AUTOMATIC",
            "duration_seconds": 8,
            "countdown_seconds": 3,
            "orientation": "PORTRAIT",
        },
    }
    payload.update(overrides)
    return payload


class EventApiTests(APITestCase):
    def setUp(self):
        cache.clear()
        self.user, self.operator, self.plan, self.subscription = create_operator_account(
            "events"
        )
        self.event_type = EventType.objects.get(code="wedding")
        self.client.force_authenticate(self.user)

    def tearDown(self):
        cache.clear()

    def create_event(self, **overrides):
        return self.client.post(
            "/api/v1/events/",
            event_payload(self.event_type, **overrides),
            format="json",
        )

    def test_create_event_reserves_public_video_tokens(self):
        response = self.create_event()

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["status"], Event.Status.DRAFT)
        self.assertEqual(len(response.data["reserved_video_tokens"]), 3)
        self.assertTrue(response.data["public_url"].startswith("http://localhost/e/"))
        self.assertEqual(Event.objects.get().operator, self.operator)

    @override_settings(
        PUBLIC_URL_FROM_REQUEST=True,
        ALLOWED_HOSTS=["192.168.1.50"],
    )
    def test_development_public_urls_use_reachable_request_host(self):
        response = self.client.post(
            "/api/v1/events/",
            event_payload(self.event_type),
            format="json",
            HTTP_HOST="192.168.1.50:8000",
        )

        self.assertEqual(response.status_code, 201)
        self.assertTrue(response.data["public_url"].startswith("http://192.168.1.50:8000/e/"))
        self.assertTrue(
            response.data["reserved_video_tokens"][0]["public_url"].startswith(
                "http://192.168.1.50:8000/v/"
            )
        )

    def test_event_mutations_are_rate_limited_per_operator(self):
        with patch.object(
            EventMutationRateThrottle, "rate", "1/minute", create=True
        ):
            first = self.create_event()
            limited = self.create_event(name="Segundo evento")

        self.assertEqual(first.status_code, 201)
        self.assertEqual(limited.status_code, 429)
        self.assertEqual(limited.data["error"]["code"], "THROTTLED")

    def test_other_operator_event_returns_not_found(self):
        event_id = self.create_event().data["id"]
        other_user, _, _, _ = create_operator_account("events-other")
        self.client.force_authenticate(other_user)

        response = self.client.get(f"/api/v1/events/{event_id}/")

        self.assertEqual(response.status_code, 404)

    def test_deleted_event_still_counts_toward_monthly_limit(self):
        self.plan.max_events_per_month = 1
        self.plan.save(update_fields=("max_events_per_month",))
        first = self.create_event()
        deleted = self.client.delete(f"/api/v1/events/{first.data['id']}/")

        second = self.create_event(name="Segundo evento")

        self.assertEqual(deleted.status_code, 204)
        self.assertEqual(second.status_code, 400)
        self.assertEqual(second.data["error"]["code"], "EVENT_LIMIT_REACHED")
        self.assertEqual(Event.objects.count(), 1)

    def test_start_and_finish_are_idempotent(self):
        event_id = self.create_event().data["id"]
        first_start = self.client.post(f"/api/v1/events/{event_id}/start/")
        second_start = self.client.post(f"/api/v1/events/{event_id}/start/")

        self.subscription.expires_at = timezone.now() - timedelta(seconds=1)
        self.subscription.save(update_fields=("expires_at",))
        first_finish = self.client.post(f"/api/v1/events/{event_id}/finish/")
        second_finish = self.client.post(f"/api/v1/events/{event_id}/finish/")

        self.assertEqual(first_start.status_code, 200)
        self.assertEqual(second_start.status_code, 200)
        self.assertEqual(first_finish.status_code, 200)
        self.assertEqual(second_finish.status_code, 200)
        self.assertEqual(first_finish.data["status"], Event.Status.FINISHED)
        self.assertIsNotNone(first_finish.data["retention_until"])

    def test_deleted_events_disappear_from_list_and_finished_events_stay_visible(self):
        deleted_id = self.create_event().data["id"]
        kept_id = self.create_event().data["id"]
        self.client.post(f"/api/v1/events/{kept_id}/start/")
        self.client.post(f"/api/v1/events/{kept_id}/finish/")
        self.assertEqual(self.client.delete(f"/api/v1/events/{deleted_id}/").status_code, 204)

        listing = self.client.get("/api/v1/events/")
        self.assertEqual([(row["id"], row["status"]) for row in listing.data], [(kept_id, "FINISHED")])

    def test_invalid_state_transition_returns_consistent_error(self):
        event_id = self.create_event().data["id"]

        response = self.client.post(f"/api/v1/events/{event_id}/finish/")

        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["error"]["code"], "INVALID_EVENT_TRANSITION")

    def test_reserve_more_tokens(self):
        event_id = self.create_event().data["id"]

        response = self.client.post(
            f"/api/v1/events/{event_id}/video-tokens/reserve/",
            {"quantity": 2},
            format="json",
        )

        self.assertEqual(response.status_code, 201)
        self.assertEqual(len(response.data), 2)
        self.assertEqual(Event.objects.get().video_tokens.count(), 5)

    def test_advanced_bitrate_requires_value(self):
        payload = event_payload(self.event_type)
        payload["settings"]["bitrate_mode"] = "ADVANCED"

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)
        self.assertEqual(Event.objects.count(), 0)

    def test_slow_motion_settings_are_persisted(self):
        payload = event_payload(self.event_type)
        payload["settings"].update(
            {"effect_mode": "SLOW_MOTION", "speed_factor": 0.5}
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["settings"]["effect_mode"], "SLOW_MOTION")
        self.assertEqual(response.data["settings"]["speed_factor"], 0.5)

    def test_slow_motion_rejects_normal_or_fast_speed(self):
        payload = event_payload(self.event_type)
        payload["settings"].update(
            {"effect_mode": "SLOW_MOTION", "speed_factor": 1.0}
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)
        self.assertEqual(Event.objects.count(), 0)

    def test_frame_rate_and_quality_level_are_persisted(self):
        payload = event_payload(self.event_type)
        payload["settings"].update({"resolution": "4K", "frame_rate": 60, "bitrate_mode": "MAXIMUM", "bitrate": 90_000_000})

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        settings = Event.objects.get(pk=response.data["id"]).settings
        self.assertEqual(settings["frame_rate"], 60)
        self.assertEqual(settings["bitrate_mode"], "MAXIMUM")
        self.assertEqual(settings["resolution"], "4K")

    def test_unsupported_frame_rate_is_rejected(self):
        payload = event_payload(self.event_type)
        payload["settings"].update({"frame_rate": 240})

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)

    def test_boomerang_settings_are_persisted(self):
        payload = event_payload(self.event_type)
        payload["settings"].update({"effect_mode": "BOOMERANG"})

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["settings"]["effect_mode"], "BOOMERANG")

    def test_audio_mix_settings_are_persisted(self):
        payload = event_payload(self.event_type)
        payload["settings"].update(
            {
                "audio_asset_id": "b" * 64,
                "audio_name": "Entrada",
                "audio_music_volume": 0.6,
                "audio_mic_volume": 0.35,
                "audio_start_seconds": 12.5,
                "audio_fade_in_seconds": 1.0,
                "audio_fade_out_seconds": 1.5,
            }
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["settings"]["audio_music_volume"], 0.6)
        self.assertEqual(response.data["settings"]["audio_mic_volume"], 0.35)
        self.assertEqual(response.data["settings"]["audio_start_seconds"], 12.5)

    def test_composite_design_settings_can_be_updated_after_start(self):
        event_id = self.create_event().data["id"]
        started = self.client.post(f"/api/v1/events/{event_id}/start/")
        settings = started.data["settings"] | {
            "effect_mode": "NORMAL_SLOW_REVERSE",
            "bitrate_mode": "ADVANCED",
            "bitrate": 18_000_000,
            "overlay_text": "Ana & Carlos",
            "overlay_font": "SERIF",
            "overlay_color": "#FFD166",
            "sticker": "HEARTS",
            "frame_style": "GOLD",
        }

        response = self.client.patch(
            f"/api/v1/events/{event_id}/",
            {
                "name": "Evento actualizado",
                "event_type": str(EventType.objects.get(code="party").id),
                "settings": settings,
            },
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["name"], "Evento actualizado")
        self.assertEqual(response.data["event_type_detail"]["code"], "party")
        self.assertEqual(response.data["settings"]["effect_mode"], "NORMAL_SLOW_REVERSE")
        self.assertEqual(response.data["settings"]["bitrate"], 18_000_000)
        self.assertEqual(response.data["settings"]["overlay_font"], "SERIF")
        self.assertEqual(response.data["settings"]["sticker"], "HEARTS")
        self.assertEqual(response.data["settings"]["frame_style"], "GOLD")
        self.assertEqual(response.data["settings_version"], 2)

    def test_visual_template_persists_normalized_layers(self):
        payload = event_payload(self.event_type)
        payload["settings"]["design"] = {
            "aspect_ratio": "9:16",
            "frame_asset": "frame_xv_02.webp",
            "elements": [
                {
                    "id": "text_001",
                    "type": "TEXT",
                    "content": "Mis XV Años",
                    "font": "amelina_script.ttf",
                    "font_size": 72,
                    "color": "#FFFFFF",
                    "x": 0.5,
                    "y": 0.15,
                    "scale": 1.2,
                    "rotation": -5,
                    "z_index": 2,
                },
                {
                    "id": "sticker_001",
                    "type": "STICKER",
                    "asset": "sticker_fiesta_01.webp",
                    "x": 0.8,
                    "y": 0.22,
                    "scale": 0.7,
                    "rotation": 10,
                    "z_index": 1,
                },
            ],
        }

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        design = response.data["settings"]["design"]
        self.assertEqual(design["frame_asset"], "frame_xv_02.webp")
        self.assertEqual(len(design["elements"]), 2)
        self.assertEqual(design["elements"][0]["x"], 0.5)
        self.assertEqual(design["elements"][1]["rotation"], 10.0)

    def test_visual_template_keeps_editor_text_styles(self):
        payload = event_payload(self.event_type)
        payload["settings"]["design"] = {
            "aspect_ratio": "9:16",
            "frame_asset": "boda_01_arco_salvia.webp",
            "elements": [
                {
                    "id": "text_styled",
                    "type": "TEXT",
                    "content": "Ana\n&\nCarlos",
                    "opacity": 0.8,
                    "stroke_width": 0.06,
                    "stroke_color": "#7B1E3A",
                    "shadow": True,
                    "background_color": "#F7E7CE",
                    "letter_spacing": 0.12,
                },
                {
                    "id": "sticker_flipped",
                    "type": "STICKER",
                    "asset": "sticker_fiesta_01.webp",
                    "flip_x": True,
                },
            ],
        }

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        design = response.data["settings"]["design"]
        self.assertEqual(design["frame_asset"], "boda_01_arco_salvia.webp")
        text, sticker = design["elements"]
        self.assertEqual(text["content"], "Ana\n&\nCarlos")
        self.assertEqual(text["stroke_color"], "#7B1E3A")
        self.assertEqual(text["background_color"], "#F7E7CE")
        self.assertTrue(text["shadow"])
        self.assertAlmostEqual(text["letter_spacing"], 0.12)
        self.assertTrue(sticker["flip_x"])
        # Lo que no se envía toma el valor de siempre (sin contorno, sin fondo, opaco).
        self.assertEqual(sticker["opacity"], 1)
        self.assertEqual(sticker["background_color"], "")

    def test_visual_template_rejects_more_than_three_lines_and_bad_styles(self):
        for element in (
            {"id": "t1", "type": "TEXT", "content": "1\n2\n3\n4"},
            {"id": "t2", "type": "TEXT", "content": "Hola", "opacity": 0},
            {"id": "t3", "type": "TEXT", "content": "Hola", "stroke_width": 0.5},
            {"id": "t4", "type": "TEXT", "content": "Hola", "background_color": "rojo"},
        ):
            payload = event_payload(self.event_type)
            payload["settings"]["design"] = {"frame_asset": "NONE", "elements": [element]}

            response = self.client.post("/api/v1/events/", payload, format="json")

            self.assertEqual(response.status_code, 400, element)

    def test_visual_template_rejects_duplicate_ids_and_invalid_coordinates(self):
        payload = event_payload(self.event_type)
        element = {
            "id": "duplicate",
            "type": "STICKER",
            "asset": "sticker_fiesta_06.webp",
            "x": 1.2,
            "y": 0.5,
        }
        payload["settings"]["design"] = {
            "aspect_ratio": "9:16",
            "frame_asset": "NONE",
            "elements": [element, element],
        }

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)

    def test_capture_rejects_duration_over_thirty_seconds(self):
        payload = event_payload(self.event_type)
        payload["settings"].update(
            {"effect_mode": "REVERSE", "duration_seconds": 31}
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)

    def test_segmented_speed_and_personalization_options_are_persisted(self):
        payload = event_payload(self.event_type)
        payload["settings"].update(
            {
                "capture_mode": "360",
                "speed_effect": "custom",
                "speed_segments": [
                    {"order": 0, "speed": 1.0, "start_ratio": 0.0, "end_ratio": 0.5},
                    {"order": 1, "speed": 0.5, "start_ratio": 0.5, "end_ratio": 1.0},
                ],
                "audio_end_seconds": 24.0,
                "boomerang_enabled": True,
                "motion_sensor_enabled": True,
            }
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["settings"]["speed_effect"], "custom")
        self.assertEqual(len(response.data["settings"]["speed_segments"]), 2)
        self.assertTrue(response.data["settings"]["boomerang_enabled"])

    def test_normalized_text_overlay_is_persisted(self):
        payload = event_payload(self.event_type)
        payload["settings"].update(
            {
                "overlay_text": "Ana & Carlos",
                "overlay_x": 0.25,
                "overlay_y": -0.75,
                "overlay_scale": 0.6,
                "overlay_opacity": 0.8,
            }
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["settings"]["overlay_text"], "Ana & Carlos")
        self.assertEqual(response.data["settings"]["overlay_x"], 0.25)
        self.assertEqual(response.data["settings"]["overlay_y"], -0.75)

    def test_overlay_rejects_coordinates_outside_normalized_space(self):
        payload = event_payload(self.event_type)
        payload["settings"].update({"overlay_text": "Marca", "overlay_x": 1.1})

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)
        self.assertEqual(Event.objects.count(), 0)

    def test_normalized_image_overlay_is_persisted(self):
        payload = event_payload(self.event_type)
        asset_id = "a" * 64
        payload["settings"].update(
            {
                "overlay_asset_id": asset_id,
                "overlay_image_x": 0.7,
                "overlay_image_y": -0.7,
                "overlay_image_scale": 0.25,
                "overlay_image_opacity": 0.85,
            }
        )

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.data["settings"]["overlay_asset_id"], asset_id)
        self.assertEqual(response.data["settings"]["overlay_image_scale"], 0.25)

    def test_image_overlay_rejects_invalid_asset_identifier(self):
        payload = event_payload(self.event_type)
        payload["settings"].update({"overlay_asset_id": "../../logo.png"})

        response = self.client.post("/api/v1/events/", payload, format="json")

        self.assertEqual(response.status_code, 400)
        self.assertEqual(Event.objects.count(), 0)

    def test_branding_asset_upload_and_authenticated_download(self):
        content = b"\x89PNG\r\n\x1a\n" + b"cabina360-logo"
        asset_id = hashlib.sha256(content).hexdigest()
        payload = event_payload(self.event_type)
        payload["settings"].update({"overlay_asset_id": asset_id})
        event_id = self.client.post("/api/v1/events/", payload, format="json").data["id"]
        key = StorageService.branding_asset_key(self.operator.id, event_id, asset_id)
        self.addCleanup(get_storage_provider().delete, key)

        uploaded = self.client.put(
            f"/api/v1/events/{event_id}/branding/{asset_id}/",
            {"file": SimpleUploadedFile("logo.png", content, content_type="image/png")},
            format="multipart",
        )
        listing = self.client.get("/api/v1/events/")
        downloaded = self.client.get(
            f"/api/v1/events/{event_id}/branding/{asset_id}/"
        )

        self.assertEqual(uploaded.status_code, 201)
        self.assertEqual(uploaded.data["asset_id"], asset_id)
        self.assertIn(asset_id, listing.data[0]["available_branding_asset_ids"])
        self.assertEqual(downloaded.status_code, 200)
        self.assertEqual(b"".join(downloaded.streaming_content), content)
        self.assertEqual(downloaded["X-Asset-SHA256"], asset_id)

    def test_event_cover_uses_the_authenticated_image_channel(self):
        content = b"\x89PNG\r\n\x1a\n" + b"cabina360-cover"
        asset_id = hashlib.sha256(content).hexdigest()
        payload = event_payload(self.event_type)
        payload["settings"].update({"cover_asset_id": asset_id})
        created = self.client.post("/api/v1/events/", payload, format="json")
        event_id = created.data["id"]
        key = StorageService.branding_asset_key(self.operator.id, event_id, asset_id)
        self.addCleanup(get_storage_provider().delete, key)

        uploaded = self.client.put(
            f"/api/v1/events/{event_id}/branding/{asset_id}/",
            {"file": SimpleUploadedFile("cover.png", content, content_type="image/png")},
            format="multipart",
        )

        self.assertEqual(created.status_code, 201)
        self.assertEqual(created.data["settings"]["cover_asset_id"], asset_id)
        self.assertEqual(uploaded.status_code, 201)

    def test_branding_asset_rejects_checksum_mismatch(self):
        configured_asset_id = "a" * 64
        payload = event_payload(self.event_type)
        payload["settings"].update({"overlay_asset_id": configured_asset_id})
        event_id = self.client.post("/api/v1/events/", payload, format="json").data["id"]

        response = self.client.put(
            f"/api/v1/events/{event_id}/branding/{configured_asset_id}/",
            {
                "file": SimpleUploadedFile(
                    "logo.png", b"\x89PNG\r\n\x1a\nwrong", content_type="image/png"
                )
            },
            format="multipart",
        )

        self.assertEqual(response.status_code, 400)
