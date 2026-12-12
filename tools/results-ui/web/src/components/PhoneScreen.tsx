type Frame = {
  id: string;
  imagePath: string;
  screenClass: string | null;
  timestampMs: number;
};

type Cue = {
  screenClass: string;
  packageName: string | null;
};

type Overlay = {
  hung: boolean;
  latencyMs: number | null;
  label: string | null;
};

type Props = {
  mode: "frames" | "reconstructed";
  note: string;
  frame: Frame | null;
  cue: Cue | null;
  apiBase: string;
  token: string;
  highlight?: { x: number; y: number } | null;
  /** Текущее действие: задержка / зависание — синхронно с плеером. */
  overlay?: Overlay | null;
  /** Условный размер экрана для реконструкции / теплокарты. */
  logicalWidth?: number;
  logicalHeight?: number;
};

function formatOverlayMs(ms: number | null): string {
  if (ms == null || !Number.isFinite(ms)) return "—";
  return ms >= 1000 ? `${(ms / 1000).toFixed(1)} с` : `${Math.round(ms)} мс`;
}

/** Живой / текущий экран: кадр если есть, иначе реконструкция по screenClass. */
export function PhoneScreen({
  mode,
  note,
  frame,
  cue,
  apiBase,
  token,
  highlight,
  overlay = null,
  logicalWidth = 1080,
  logicalHeight = 2340,
}: Props) {
  const qs = token ? `?token=${encodeURIComponent(token)}` : "";
  const src = frame ? `${apiBase}/api${frame.imagePath}${qs}` : null;

  return (
    <div class="phone-wrap">
      <div class={`phone-bezel ${overlay?.hung ? "phone-bezel--hung" : ""}`} aria-label="Экран устройства">
        {src ? (
          <img class="phone-frame" src={src} alt={frame?.screenClass || "кадр"} />
        ) : (
          <div class="phone-fallback">
            <div class="phone-fallback__title">{cue?.screenClass || "Нет кадра"}</div>
            <div class="phone-fallback__sub">{cue?.packageName || "реконструкция по событиям"}</div>
          </div>
        )}
        {highlight && (
          <div
            class="phone-tap"
            style={{
              left: `${(highlight.x / logicalWidth) * 100}%`,
              top: `${(highlight.y / logicalHeight) * 100}%`,
            }}
          />
        )}
        {overlay && (overlay.hung || overlay.latencyMs != null || overlay.label) && (
          <div class={`phone-overlay ${overlay.hung ? "bad" : ""}`}>
            {overlay.hung ? "Зависание" : overlay.label || "Действие"}
            {overlay.latencyMs != null ? ` · ${formatOverlayMs(overlay.latencyMs)}` : ""}
          </div>
        )}
      </div>
      <p class="phone-note">
        {mode === "frames" ? "Кадры" : "Запасной режим"} · {note}
      </p>
    </div>
  );
}
