-- Демо-данные для Grafana (замаскированные). Помечены id prefix demo-grafana-*.
-- Безопасно перезапускать: удаляет только свои demo-сессии.

DELETE FROM events WHERE session_id LIKE 'demo-grafana-%';
DELETE FROM sessions WHERE id LIKE 'demo-grafana-%';

-- Eva: наблюдаем calc / типовой allowlist-пакет (не PII)
INSERT INTO sessions (id, target_package, started_at_ms, ended_at_ms, status, device_token, ai_analysis_opt_in)
VALUES
  ('demo-grafana-eva-1', 'com.miui.calculator', 1733900000000, 1733900300000, 'ENDED', 'demo-device-eva', false),
  ('demo-grafana-eva-2', 'ru.gauttama.appobserver', 1733901000000, NULL, 'ACTIVE', 'demo-device-eva', false);

-- Mary: MSK Field
INSERT INTO sessions (id, target_package, started_at_ms, ended_at_ms, status, device_token, ai_analysis_opt_in)
VALUES
  ('demo-grafana-mary-1', 'com.mts.msk.field', 1733902000000, 1733902400000, 'ENDED', 'demo-device-mary', false),
  ('demo-grafana-mary-2', 'com.mts.msk.field', 1733903000000, NULL, 'ACTIVE', 'demo-device-mary', false);

-- Eva events: latency (числовые ms) + клики с маской email
INSERT INTO events (id, session_id, timestamp_ms, source, type, payload_json, elapsed_realtime_nanos, seq, operator_action_id)
VALUES
  ('demo-grafana-eva-1-e1', 'demo-grafana-eva-1', 1733900005000, 'TARGET_APP', 'view_clicked',
   '{"text":"user@######.##","className":"MainActivity","demo":true}', 5000000000, 1, NULL),
  ('demo-grafana-eva-1-e2', 'demo-grafana-eva-1', 1733900012000, 'SYSTEM', 'latency',
   '{"latencyMs":420,"actionType":"CLICK","packageName":"com.miui.calculator","screenClass":"MainActivity","hung":false,"actionAtMs":1733900010000,"demo":true}', 12000000000, 2, NULL),
  ('demo-grafana-eva-1-e3', 'demo-grafana-eva-1', 1733900028000, 'SYSTEM', 'latency',
   '{"latencyMs":980,"actionType":"CLICK","packageName":"com.miui.calculator","screenClass":"MainActivity","hung":false,"actionAtMs":1733900025000,"demo":true}', 28000000000, 3, NULL),
  ('demo-grafana-eva-1-e4', 'demo-grafana-eva-1', 1733900045000, 'SYSTEM', 'latency',
   '{"latencyMs":2100,"actionType":"CLICK","packageName":"com.miui.calculator","screenClass":"ResultActivity","hung":true,"actionAtMs":1733900035000,"demo":true}', 45000000000, 4, NULL),
  ('demo-grafana-eva-1-e5', 'demo-grafana-eva-1', 1733900050000, 'VOICE', 'voice_frustration',
   '{"nearestLatencyEventId":"demo-grafana-eva-1-e4","nearestLatencyMsAgo":500,"demo":true}', 50000000000, 5, NULL),
  ('demo-grafana-eva-2-e1', 'demo-grafana-eva-2', 1733901008000, 'TARGET_APP', 'view_clicked',
   '{"text":"********","className":"SettingsActivity","demo":true}', 8000000000, 1, NULL),
  ('demo-grafana-eva-2-e2', 'demo-grafana-eva-2', 1733901015000, 'SYSTEM', 'latency',
   '{"latencyMs":310,"actionType":"CLICK","packageName":"ru.gauttama.appobserver","screenClass":"SettingsActivity","hung":false,"actionAtMs":1733901013000,"demo":true}', 15000000000, 2, NULL),
  ('demo-grafana-eva-2-e3', 'demo-grafana-eva-2', 1733901030000, 'SYSTEM', 'latency',
   '{"latencyMs":640,"actionType":"CLICK","packageName":"ru.gauttama.appobserver","screenClass":"SessionActivity","hung":false,"actionAtMs":1733901028000,"demo":true}', 30000000000, 3, NULL);

-- Mary events
INSERT INTO events (id, session_id, timestamp_ms, source, type, payload_json, elapsed_realtime_nanos, seq, operator_action_id)
VALUES
  ('demo-grafana-mary-1-e1', 'demo-grafana-mary-1', 1733902004000, 'TARGET_APP', 'view_clicked',
   '{"text":"+7 ### ###-##-##","className":"LoginActivity","demo":true}', 4000000000, 1, NULL),
  ('demo-grafana-mary-1-e2', 'demo-grafana-mary-1', 1733902010000, 'SYSTEM', 'latency',
   '{"latencyMs":1500,"actionType":"CLICK","packageName":"com.mts.msk.field","screenClass":"LoginActivity","hung":false,"actionAtMs":1733902008000,"demo":true}', 10000000000, 2, NULL),
  ('demo-grafana-mary-1-e3', 'demo-grafana-mary-1', 1733902025000, 'SYSTEM', 'latency',
   '{"latencyMs":720,"actionType":"CLICK","packageName":"com.mts.msk.field","screenClass":"MapActivity","hung":false,"actionAtMs":1733902022000,"demo":true}', 25000000000, 3, NULL),
  ('demo-grafana-mary-1-e4', 'demo-grafana-mary-1', 1733902040000, 'SYSTEM', 'latency',
   '{"latencyMs":3200,"actionType":"CLICK","packageName":"com.mts.msk.field","screenClass":"TaskActivity","hung":true,"actionAtMs":1733902030000,"demo":true}', 40000000000, 4, NULL),
  ('demo-grafana-mary-2-e1', 'demo-grafana-mary-2', 1733903010000, 'TARGET_APP', 'view_clicked',
   '{"text":"#######","className":"HomeActivity","demo":true}', 10000000000, 1, NULL),
  ('demo-grafana-mary-2-e2', 'demo-grafana-mary-2', 1733903022000, 'SYSTEM', 'latency',
   '{"latencyMs":540,"actionType":"CLICK","packageName":"com.mts.msk.field","screenClass":"HomeActivity","hung":false,"actionAtMs":1733903020000,"demo":true}', 22000000000, 2, NULL),
  ('demo-grafana-mary-2-e3', 'demo-grafana-mary-2', 1733903040000, 'SYSTEM', 'latency',
   '{"latencyMs":890,"actionType":"CLICK","packageName":"com.mts.msk.field","screenClass":"RouteActivity","hung":false,"actionAtMs":1733903037000,"demo":true}', 40000000000, 3, NULL);
