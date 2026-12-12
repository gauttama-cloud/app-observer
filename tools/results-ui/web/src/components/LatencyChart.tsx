type Point = {
  timestampMs: number;
  latencyMs: number;
  hung: boolean;
};

type Props = {
  points: Point[];
};

/** Адаптивный SVG-график латентности (читается с 280px). */
export function LatencyChart({ points }: Props) {
  if (!points.length) {
    return <p class="empty">Нет измерений задержки</p>;
  }

  const w = 640;
  const h = 200;
  const padL = 40;
  const padR = 12;
  const padT = 16;
  const padB = 28;
  const maxY = Math.max(1000, ...points.map((p) => p.latencyMs)) * 1.1;
  const minX = points[0].timestampMs;
  const maxX = points[points.length - 1].timestampMs;
  const spanX = Math.max(1, maxX - minX);

  const xOf = (t: number) => padL + ((t - minX) / spanX) * (w - padL - padR);
  const yOf = (v: number) => padT + (1 - v / maxY) * (h - padT - padB);

  const line = points
    .map((p, i) => `${i === 0 ? "M" : "L"} ${xOf(p.timestampMs).toFixed(1)} ${yOf(p.latencyMs).toFixed(1)}`)
    .join(" ");

  const ticks = [0, 0.25, 0.5, 0.75, 1].map((f) => Math.round(maxY * f));

  return (
    <div class="chart-wrap" role="img" aria-label="График задержек интерфейса">
      <svg class="chart" viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="xMidYMid meet">
        {ticks.map((t) => (
          <g key={t}>
            <line
              x1={padL}
              x2={w - padR}
              y1={yOf(t)}
              y2={yOf(t)}
              stroke="currentColor"
              stroke-opacity="0.12"
            />
            <text x={4} y={yOf(t) + 4} font-size="11" fill="currentColor" fill-opacity="0.55">
              {t}
            </text>
          </g>
        ))}
        <path d={line} fill="none" stroke="currentColor" stroke-width="2.5" stroke-opacity="0.85" />
        {points.map((p) => (
          <circle
            key={`${p.timestampMs}-${p.latencyMs}`}
            cx={xOf(p.timestampMs)}
            cy={yOf(p.latencyMs)}
            r={p.hung ? 5.5 : 4}
            fill={p.hung ? "var(--bad)" : "var(--accent)"}
          >
            <title>
              {Math.round(p.latencyMs)} мс{p.hung ? " (зависание)" : ""}
            </title>
          </circle>
        ))}
        <text x={padL} y={h - 8} font-size="11" fill="currentColor" fill-opacity="0.55">
          время →
        </text>
        <text
          x={8}
          y={14}
          font-size="11"
          fill="currentColor"
          fill-opacity="0.55"
          transform={`rotate(-90 12 ${h / 2})`}
        >
          мс
        </text>
      </svg>
    </div>
  );
}
