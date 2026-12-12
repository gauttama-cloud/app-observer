type Point = {
  x: number;
  y: number;
  weight: number;
  screenClass: string | null;
};

type Props = {
  points: Point[];
  width?: number;
  height?: number;
};

/** Тепловая карта по центрам bounds элементов (не координаты пальца). */
export function Heatmap({ points, width = 1080, height = 2340 }: Props) {
  if (!points.length) {
    return (
      <p class="empty">
        Нет точек: в payload жестов нет boundsLeft/Top/Right/Bottom (координаты пальца недоступны в
        Accessibility).
      </p>
    );
  }
  const maxW = Math.max(...points.map((p) => p.weight));
  const viewW = 280;
  const viewH = Math.round((viewW * height) / width);

  return (
    <div>
      <p class="hint">Центры bounds элементов, по которым система отправила клик/свайп.</p>
      <svg
        class="heatmap"
        viewBox={`0 0 ${viewW} ${viewH}`}
        role="img"
        aria-label="Тепловая карта касаний"
      >
        <rect x="0" y="0" width={viewW} height={viewH} fill="var(--bg)" rx="12" />
        {points.map((p, i) => {
          const cx = (p.x / width) * viewW;
          const cy = (p.y / height) * viewH;
          const r = 6 + (p.weight / maxW) * 18;
          const opacity = 0.25 + (p.weight / maxW) * 0.55;
          return (
            <circle
              key={`${p.x}-${p.y}-${i}`}
              cx={cx}
              cy={cy}
              r={r}
              fill="var(--bad)"
              fill-opacity={opacity}
            >
              <title>
                {p.screenClass || "экран"} · вес {p.weight}
              </title>
            </circle>
          );
        })}
      </svg>
    </div>
  );
}
