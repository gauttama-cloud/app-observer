-- Сид для локальных тестов и скриншотов (замаскированные данные).
-- Префикс id: demo-results-*. Безопасно перезапускать.
-- Универсальные пакеты (не MSK Field).

-- Сначала кадры (FK), затем events/sessions. Таблица session_frames опциональна.
DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM information_schema.tables
    WHERE table_schema = 'public' AND table_name = 'session_frames'
  ) THEN
    DELETE FROM session_frames WHERE session_id LIKE 'demo-results-%';
  END IF;
END $$;
DELETE FROM events WHERE session_id LIKE 'demo-results-%';
DELETE FROM sessions WHERE id LIKE 'demo-results-%';

INSERT INTO sessions (id, target_package, started_at_ms, ended_at_ms, status, device_token, ai_analysis_opt_in)
VALUES
  ('demo-results-calc-1', 'com.miui.calculator', 1733900000000, 1733900300000, 'ENDED', 'demo-device-a', false),
  ('demo-results-obs-1', 'ru.gauttama.appobserver', 1733901000000, NULL, 'ACTIVE', 'demo-device-a', false),
  ('demo-results-maps-1', 'com.example.maps', 1733902000000, 1733902500000, 'ENDED', 'demo-device-b', false),
  ('demo-results-fail-1', 'com.example.shop', 1733903000000, 1733903100000, 'ERROR', 'demo-device-b', false);

-- Прогон calc: тапы с bounds элемента + latency/hung (теплокарта по центрам bounds)
INSERT INTO events (id, session_id, timestamp_ms, source, type, payload_json, elapsed_realtime_nanos, seq, operator_action_id)
VALUES
  ('demo-results-calc-1-e1', 'demo-results-calc-1', 1733900001000, 'TARGET_APP', 'tap',
   '{"actionKind":"click","packageName":"com.miui.calculator","screenClass":"MainActivity","boundsLeft":120,"boundsTop":800,"boundsRight":360,"boundsBottom":920,"fingerXYAvailable":false,"demo":true}', 1000000000, 1, 'op-1'),
  ('demo-results-calc-1-e2', 'demo-results-calc-1', 1733900001500, 'SYSTEM', 'latency',
   '{"latencyMs":420,"actionType":"tap","packageName":"com.miui.calculator","screenClass":"MainActivity","hung":false,"actionAtMs":1733900001000,"demo":true}', 1500000000, 2, 'op-1'),
  ('demo-results-calc-1-e3', 'demo-results-calc-1', 1733900004000, 'TARGET_APP', 'view_scrolled',
   '{"packageName":"com.miui.calculator","screenClass":"MainActivity","demo":true}', 4000000000, 3, 'op-2'),
  ('demo-results-calc-1-e4', 'demo-results-calc-1', 1733900004800, 'SYSTEM', 'latency',
   '{"latencyMs":310,"actionType":"view_scrolled","packageName":"com.miui.calculator","screenClass":"MainActivity","hung":false,"actionAtMs":1733900004000,"demo":true}', 4800000000, 4, 'op-2'),
  ('demo-results-calc-1-e5', 'demo-results-calc-1', 1733900007000, 'TARGET_APP', 'swipe',
   '{"direction":"left","packageName":"com.miui.calculator","screenClass":"MainActivity","boundsLeft":80,"boundsTop":400,"boundsRight":900,"boundsBottom":700,"demo":true}', 7000000000, 5, 'op-3'),
  ('demo-results-calc-1-e6', 'demo-results-calc-1', 1733900007900, 'SYSTEM', 'latency',
   '{"latencyMs":520,"actionType":"swipe","packageName":"com.miui.calculator","screenClass":"MainActivity","hung":false,"actionAtMs":1733900007000,"demo":true}', 7900000000, 6, 'op-3'),
  ('demo-results-calc-1-e7', 'demo-results-calc-1', 1733900010000, 'TARGET_APP', 'view_text_changed',
   '{"text":"####","packageName":"com.miui.calculator","screenClass":"MainActivity","demo":true}', 10000000000, 7, 'op-4'),
  ('demo-results-calc-1-e8', 'demo-results-calc-1', 1733900012000, 'SYSTEM', 'latency',
   '{"latencyMs":980,"actionType":"view_text_changed","packageName":"com.miui.calculator","screenClass":"MainActivity","hung":false,"actionAtMs":1733900010000,"demo":true}', 12000000000, 8, 'op-4'),
  ('demo-results-calc-1-e9', 'demo-results-calc-1', 1733900015000, 'TARGET_APP', 'back',
   '{"packageName":"com.miui.calculator","screenClass":"MainActivity","demo":true}', 15000000000, 9, 'op-5'),
  ('demo-results-calc-1-e10', 'demo-results-calc-1', 1733900016200, 'SYSTEM', 'latency',
   '{"latencyMs":2100,"actionType":"back","packageName":"com.miui.calculator","screenClass":"Home","hung":true,"actionAtMs":1733900015000,"demo":true}', 16200000000, 10, 'op-5'),
  ('demo-results-calc-1-e11', 'demo-results-calc-1', 1733900017000, 'TARGET_APP', 'window_state_changed',
   '{"className":"Home","packageName":"com.miui.calculator","demo":true}', 17000000000, 11, NULL),
  -- Пауза >8 с до следующего жеста оператора → алерт long_idle при чтении
  ('demo-results-calc-1-e12', 'demo-results-calc-1', 1733900030000, 'TARGET_APP', 'tap',
   '{"actionKind":"click","packageName":"com.miui.calculator","screenClass":"Home","boundsLeft":200,"boundsTop":1400,"boundsRight":400,"boundsBottom":1550,"fingerXYAvailable":false,"demo":true}', 30000000000, 12, 'op-6'),
  ('demo-results-calc-1-e13', 'demo-results-calc-1', 1733900030800, 'SYSTEM', 'latency',
   '{"latencyMs":380,"actionType":"tap","packageName":"com.miui.calculator","screenClass":"Home","hung":false,"actionAtMs":1733900030000,"demo":true}', 30800000000, 13, 'op-6');

INSERT INTO events (id, session_id, timestamp_ms, source, type, payload_json, elapsed_realtime_nanos, seq, operator_action_id)
VALUES
  ('demo-results-obs-1-e1', 'demo-results-obs-1', 1733901005000, 'TARGET_APP', 'tap',
   '{"actionKind":"click","packageName":"ru.gauttama.appobserver","screenClass":"SessionActivity","boundsLeft":40,"boundsTop":200,"boundsRight":980,"boundsBottom":320,"demo":true}', 5000000000, 1, 'op-a'),
  ('demo-results-obs-1-e2', 'demo-results-obs-1', 1733901005800, 'SYSTEM', 'latency',
   '{"latencyMs":310,"actionType":"tap","packageName":"ru.gauttama.appobserver","screenClass":"SessionActivity","hung":false,"actionAtMs":1733901005000,"demo":true}', 5800000000, 2, 'op-a'),
  ('demo-results-obs-1-e3', 'demo-results-obs-1', 1733901012000, 'TARGET_APP', 'view_scrolled',
   '{"packageName":"ru.gauttama.appobserver","screenClass":"SessionActivity","demo":true}', 12000000000, 3, 'op-b');

INSERT INTO events (id, session_id, timestamp_ms, source, type, payload_json, elapsed_realtime_nanos, seq, operator_action_id)
VALUES
  ('demo-results-maps-1-e1', 'demo-results-maps-1', 1733902003000, 'TARGET_APP', 'tap',
   '{"actionKind":"click","packageName":"com.example.maps","screenClass":"MapActivity","boundsLeft":500,"boundsTop":900,"boundsRight":700,"boundsBottom":1100,"demo":true}', 3000000000, 1, 'op-m1'),
  ('demo-results-maps-1-e2', 'demo-results-maps-1', 1733902004000, 'SYSTEM', 'latency',
   '{"latencyMs":640,"actionType":"tap","packageName":"com.example.maps","screenClass":"MapActivity","hung":false,"actionAtMs":1733902003000,"demo":true}', 4000000000, 2, 'op-m1'),
  ('demo-results-maps-1-e3', 'demo-results-maps-1', 1733902010000, 'TARGET_APP', 'swipe',
   '{"direction":"up","packageName":"com.example.maps","screenClass":"MapActivity","demo":true}', 10000000000, 3, 'op-m2'),
  ('demo-results-maps-1-e4', 'demo-results-maps-1', 1733902010800, 'SYSTEM', 'latency',
   '{"latencyMs":450,"actionType":"swipe","packageName":"com.example.maps","screenClass":"MapActivity","hung":false,"actionAtMs":1733902010000,"demo":true}', 10800000000, 4, 'op-m2'),
  ('demo-results-maps-1-e5', 'demo-results-maps-1', 1733902020000, 'TARGET_APP', 'view_scrolled',
   '{"packageName":"com.example.maps","screenClass":"ListActivity","demo":true}', 20000000000, 5, 'op-m3'),
  ('demo-results-maps-1-e6', 'demo-results-maps-1', 1733902025000, 'SYSTEM', 'latency',
   '{"latencyMs":1500,"actionType":"view_scrolled","packageName":"com.example.maps","screenClass":"ListActivity","hung":false,"actionAtMs":1733902020000,"demo":true}', 25000000000, 6, 'op-m3');

INSERT INTO events (id, session_id, timestamp_ms, source, type, payload_json, elapsed_realtime_nanos, seq, operator_action_id)
VALUES
  ('demo-results-fail-1-e1', 'demo-results-fail-1', 1733903002000, 'TARGET_APP', 'tap',
   '{"actionKind":"click","packageName":"com.example.shop","screenClass":"CartActivity","boundsLeft":100,"boundsTop":600,"boundsRight":300,"boundsBottom":720,"demo":true}', 2000000000, 1, 'op-f1'),
  ('demo-results-fail-1-e2', 'demo-results-fail-1', 1733903008000, 'SYSTEM', 'latency',
   '{"latencyMs":5200,"actionType":"tap","packageName":"com.example.shop","screenClass":"CartActivity","hung":true,"actionAtMs":1733903002000,"demo":true}', 8000000000, 2, 'op-f1'),
  ('demo-results-fail-1-e3', 'demo-results-fail-1', 1733903010000, 'SYSTEM', 'session_error',
   '{"message":"timeout","demo":true}', 10000000000, 3, NULL),
  -- Универсальный признак экрана ошибки (класс), без привязки к пакету
  ('demo-results-fail-1-e4', 'demo-results-fail-1', 1733903012000, 'TARGET_APP', 'window_state_changed',
   '{"className":"SomethingErrorActivity","packageName":"com.example.shop","title":"Something went wrong","demo":true}', 12000000000, 4, NULL);
