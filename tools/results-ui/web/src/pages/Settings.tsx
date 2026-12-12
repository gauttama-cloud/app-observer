import { useEffect, useState } from "preact/hooks";
import { apiGet, apiSend, token } from "../lib/api";

type Props = { base: string };

type AuthStatus = { configured: boolean; message: string };

type Toggles = {
  deviceToken: string;
  maskingEnabled: boolean;
  aiAnalysisOptIn: boolean;
  voiceOptIn: boolean;
  voiceFrustrationOptIn: boolean;
  screenCaptureOptIn: boolean;
  updatedAtMs: number;
  source: string;
};

const TOGGLE_LABELS: { key: keyof Toggles; label: string; hint: string }[] = [
  {
    key: "maskingEnabled",
    label: "Маскировка ПДн",
    hint: "По умолчанию вкл. Выкл — баннер на телефоне и блок выгрузки.",
  },
  {
    key: "aiAnalysisOptIn",
    label: "ИИ-анализ статистики",
    hint: "По умолчанию выкл.",
  },
  {
    key: "voiceOptIn",
    label: "Голосовой комментарий",
    hint: "По умолчанию выкл.",
  },
  {
    key: "voiceFrustrationOptIn",
    label: "Голосовой триггер (мат)",
    hint: "По умолчанию выкл. Только on-device.",
  },
  {
    key: "screenCaptureOptIn",
    label: "Кадры экрана",
    hint: "По умолчанию выкл. Замаскированные JPEG.",
  },
];

function adminSession(): string {
  if (typeof window === "undefined") return "";
  return sessionStorage.getItem("admin_session") || "";
}

function setAdminSession(v: string) {
  sessionStorage.setItem("admin_session", v);
}

export function Settings({ base }: Props) {
  const [auth, setAuth] = useState<AuthStatus | null>(null);
  const [password, setPassword] = useState("");
  const [session, setSession] = useState(adminSession());
  const [device, setDevice] = useState("_default");
  const [toggles, setToggles] = useState<Toggles | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function loadStatus() {
    setError(null);
    try {
      const s = await apiGet<AuthStatus>("/observer/auth/status");
      setAuth(s);
    } catch (e) {
      setAuth({
        configured: false,
        message: e instanceof Error ? e.message : "недоступно",
      });
    }
  }

  async function loadToggles(sess: string) {
    const data = await apiSend<Toggles>(
      "GET",
      `/observer/toggles?device=${encodeURIComponent(device)}`,
      undefined,
      { "X-Admin-Session": sess },
    );
    setToggles(data);
  }

  useEffect(() => {
    loadStatus();
  }, []);

  useEffect(() => {
    if (session && auth?.configured) {
      loadToggles(session).catch((e) =>
        setError(e instanceof Error ? e.message : "не удалось загрузить тоглы"),
      );
    }
  }, [session, device, auth?.configured]);

  async function onLogin(e: Event) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await apiSend<{ token: string; expiresAtMs: number }>(
        "POST",
        "/observer/auth/login",
        { password },
      );
      setAdminSession(res.token);
      setSession(res.token);
      setPassword("");
      await loadToggles(res.token);
    } catch (err) {
      setError(err instanceof Error ? err.message : "ошибка входа");
    } finally {
      setBusy(false);
    }
  }

  async function patchToggle(key: keyof Toggles, value: boolean) {
    if (!toggles || !session) return;
    setBusy(true);
    setError(null);
    try {
      const body = {
        [key]: value,
        updatedAtMs: Date.now(),
        source: "web",
      };
      const next = await apiSend<Toggles>(
        "PUT",
        `/observer/toggles?device=${encodeURIComponent(device)}`,
        body,
        { "X-Admin-Session": session },
      );
      setToggles(next);
    } catch (err) {
      setError(err instanceof Error ? err.message : "не удалось сохранить");
    } finally {
      setBusy(false);
    }
  }

  const closed = auth && !auth.configured;

  return (
    <main class="page">
      <header class="page-head">
        <a class="back" href={`${base}/`}>
          ← Сессии
        </a>
        <h1>Настройки тоглов</h1>
        <p class="lede">
          Управление согласиями наблюдателя. Пароль задаёт Ilia на сервере; без хэша экран закрыт.
          {token() ? "" : ""}
        </p>
      </header>

      {closed && (
        <section class="card-warn" role="alert">
          <strong>Экран закрыт (fail-closed).</strong>
          <p>{auth?.message}</p>
          <p>
            На VPS: <code>./scripts/set-admin-password.sh</code>, затем перезапуск Ktor. Пароль в
            чат не передавать.
          </p>
        </section>
      )}

      {!closed && !session && (
        <form class="settings-login" onSubmit={onLogin}>
          <label>
            Пароль настроек
            <input
              type="password"
              autocomplete="current-password"
              value={password}
              onInput={(e) => setPassword((e.target as HTMLInputElement).value)}
              disabled={busy}
            />
          </label>
          <button type="submit" disabled={busy || !password}>
            Войти
          </button>
        </form>
      )}

      {session && !closed && (
        <section class="settings-panel">
          <label>
            Устройство (device)
            <input
              value={device}
              onInput={(e) => setDevice((e.target as HTMLInputElement).value)}
            />
          </label>
          {toggles && (
            <ul class="toggle-list">
              {TOGGLE_LABELS.map((t) => (
                <li key={t.key}>
                  <div>
                    <strong>{t.label}</strong>
                    <p>{t.hint}</p>
                  </div>
                  <label class="switch">
                    <input
                      type="checkbox"
                      checked={Boolean(toggles[t.key])}
                      disabled={busy}
                      onChange={(e) =>
                        patchToggle(t.key, (e.target as HTMLInputElement).checked)
                      }
                    />
                  </label>
                </li>
              ))}
            </ul>
          )}
          {toggles && (
            <p class="meta">
              source={toggles.source} · updatedAtMs={toggles.updatedAtMs}
            </p>
          )}
          <button
            type="button"
            class="ghost"
            onClick={() => {
              setAdminSession("");
              setSession("");
              setToggles(null);
            }}
          >
            Выйти
          </button>
        </section>
      )}

      {error && <p class="error">{error}</p>}
    </main>
  );
}
