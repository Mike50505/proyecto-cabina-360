-- Datos de referencia de bingla360 (sin usuarios ni contraseñas).
-- Se aplica DESPUÉS de las migraciones de Django y se puede repetir sin duplicar nada:
--   docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < backend/sql/seed.sql
-- Las cuentas se crean desde la app (registro) o con: manage.py createsuperuser

INSERT INTO events_eventtype (id, code, name, icon, sort_order, is_active) VALUES
  ('83465551-ef77-4cab-97a9-95551d45dd53', 'wedding',     'Boda',               'favorite',   10, true),
  ('458b730c-888a-44ce-85f9-69a55ff14f6c', 'quinceanera', 'XV años',            'celebration', 20, true),
  ('590affd8-ea96-480b-b593-9dcea6b251f5', 'birthday',    'Cumpleaños',         'cake',       30, true),
  ('d24b8256-4fe8-4efb-9c4b-805166285d37', 'graduation',  'Graduación',         'school',     40, true),
  ('6d1ec988-7ee8-4329-8e35-b7832d482250', 'corporate',   'Evento empresarial', 'business',   50, true),
  ('7e241a59-1fbf-4ade-8657-eb441a7f8bb3', 'party',       'Fiesta',             'nightlife',  60, true),
  ('c6e48d52-3a13-47ea-827d-01554baf09e2', 'other',       'Otro',               'more_horiz', 70, true)
ON CONFLICT (code) DO NOTHING;

-- Plan de ejemplo (features es una lista de textos: la app no lee un objeto).
INSERT INTO subscriptions_plan
  (id, code, name, price, currency, max_events_per_month, retention_days, max_storage_bytes,
   max_devices, branding_enabled, features, is_active, created_at, updated_at)
VALUES
  ('441f6f89-ebf4-4a22-94b2-78e1ee26dec4', 'demo', 'Plan Demo', 0.00, 'MXN', 20, 30, 10737418240,
   2, false, '["Galería pública", "Carga reanudable"]', true, now(), now())
ON CONFLICT (code) DO NOTHING;
