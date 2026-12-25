import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Download,
  Trash2,
} from 'lucide-react';
import {
  AlertLogEntry,
  TelemetryPoint,
  VehicleConfig,
  WheelPosition,
} from '../types/tpms';
import {
  convertPressure,
  convertTemperature,
  formatPressureValue,
  formatTemperature,
  getWheelLabel,
} from '../utils/units';

interface HistoryViewProps {
  config: VehicleConfig;
  history: TelemetryPoint[];
  alerts: AlertLogEntry[];
  activePositions: WheelPosition[];
  tripStartMs: number;
  nowTick: number;
  onExportCsv: () => void;
  onClearAlerts: () => void;
}

const WHEEL_SERIES_COLORS: Record<WheelPosition, string> = {
  FL: '#3B82F6', // One UI Blue
  FR: '#34D399', // Emerald
  RL: '#F59E0B', // Amber
  RR: '#A78BFA', // Violet
  SPARE: '#94A3B8', // Slate
};

export const HistoryView: React.FC<HistoryViewProps> = ({
  config,
  history,
  alerts,
  activePositions,
  tripStartMs,
  nowTick,
  onExportCsv,
  onClearAlerts,
}) => {
  const [chartMetric, setChartMetric] = useState<'pressure' | 'temperature'>('pressure');
  const [hoverIdx, setHoverIdx] = useState<number | null>(null);
  const [severityFilter, setSeverityFilter] = useState<'all' | 'critical' | 'warning'>('all');

  const elapsedMin = Math.max(1, Math.floor((nowTick - tripStartMs) / 60_000));

  const tripStats = useMemo(() => {
    let minP = Infinity;
    let maxP = -Infinity;
    let maxT = -Infinity;

    for (const pt of history) {
      for (const pos of activePositions) {
        const p = pt.pressuresPsi[pos];
        const t = pt.temperaturesC[pos];
        if (typeof p === 'number') {
          if (p < minP) minP = p;
          if (p > maxP) maxP = p;
        }
        if (typeof t === 'number' && t > maxT) {
          maxT = t;
        }
      }
    }

    return {
      minP: Number.isFinite(minP) ? minP : config.frontTargetPsi,
      maxP: Number.isFinite(maxP) ? maxP : config.frontTargetPsi,
      maxT: Number.isFinite(maxT) ? maxT : 30,
      samples: history.length,
    };
  }, [history, activePositions, config.frontTargetPsi]);

  const chartGeometry = useMemo(() => {
    const width = 820;
    const height = 270;
    const padL = 52;
    const padR = 16;
    const padT = 18;
    const padB = 30;
    const plotW = width - padL - padR;
    const plotH = height - padT - padB;

    const allValues: number[] = [];
    for (const pt of history) {
      for (const pos of activePositions) {
        if (chartMetric === 'pressure') {
          const p = pt.pressuresPsi[pos];
          if (typeof p === 'number') {
            allValues.push(convertPressure(p, config.pressureUnit));
          }
        } else {
          const t = pt.temperaturesC[pos];
          if (typeof t === 'number') {
            allValues.push(convertTemperature(t, config.temperatureUnit));
          }
        }
      }
    }

    const refTarget =
      chartMetric === 'pressure'
        ? convertPressure(config.frontTargetPsi, config.pressureUnit)
        : convertTemperature(config.highTempLimitC, config.temperatureUnit);

    const refLow =
      chartMetric === 'pressure'
        ? convertPressure(
            Math.max(12, config.frontTargetPsi - config.lowPressureOffsetPsi),
            config.pressureUnit
          )
        : null;

    if (chartMetric === 'pressure') {
      allValues.push(refTarget);
      if (refLow !== null) allValues.push(refLow);
    }

    const rawMin = allValues.length ? Math.min(...allValues) : 0;
    const rawMax = allValues.length ? Math.max(...allValues) : 50;
    const margin = Math.max(1, (rawMax - rawMin) * 0.16);
    const yMin = rawMin - margin;
    const yMax = rawMax + margin;
    const ySpan = Math.max(1, yMax - yMin);

    const xFor = (idx: number) =>
      padL + (history.length <= 1 ? 0 : (idx / (history.length - 1)) * plotW);
    const yFor = (val: number) => padT + plotH - ((val - yMin) / ySpan) * plotH;

    const series = activePositions.map((pos) => {
      const coords = history
        .map((pt, idx) => {
          const raw =
            chartMetric === 'pressure' ? pt.pressuresPsi[pos] : pt.temperaturesC[pos];
          if (typeof raw !== 'number') return null;
          const val =
            chartMetric === 'pressure'
              ? convertPressure(raw, config.pressureUnit)
              : convertTemperature(raw, config.temperatureUnit);
          return `${xFor(idx).toFixed(1)},${yFor(val).toFixed(1)}`;
        })
        .filter(Boolean)
        .join(' ');
      return {
        pos,
        color: WHEEL_SERIES_COLORS[pos],
        points: coords,
      };
    });

    const yTicks = [0, 0.25, 0.5, 0.75, 1].map((ratio) => {
      const val = yMin + ratio * ySpan;
      return {
        y: yFor(val),
        label:
          chartMetric === 'pressure'
            ? config.pressureUnit === 'BAR'
              ? val.toFixed(2)
              : config.pressureUnit === 'kPa'
                ? Math.round(val).toString()
                : val.toFixed(1)
            : `${Math.round(val)}°`,
      };
    });

    return {
      width,
      height,
      padL,
      padR,
      padT,
      padB,
      plotW,
      plotH,
      xFor,
      yFor,
      series,
      yTicks,
      refTargetY: yFor(refTarget),
      refLowY: refLow !== null ? yFor(refLow) : null,
    };
  }, [history, activePositions, chartMetric, config]);

  const filteredAlerts = useMemo(() => {
    if (severityFilter === 'all') return alerts;
    return alerts.filter((a) => a.severity === severityFilter);
  }, [alerts, severityFilter]);

  const activeHoverPoint =
    hoverIdx !== null && history[hoverIdx] ? history[hoverIdx] : null;

  return (
    <div className="space-y-6">
      {/* One UI Header */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4 px-1">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-950 dark:text-white">
            Drive History
          </h1>
          <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
            Session tire curves and recorded threshold alerts.
          </p>
        </div>

        <button
          type="button"
          onClick={onExportCsv}
          className="cielo-btn-primary inline-flex items-center gap-2 px-5 py-2.5 min-h-[44px] rounded-full text-xs font-semibold transition-colors active:scale-95 whitespace-nowrap shrink-0 self-start sm:self-auto"
        >
          <Download className="w-4 h-4" />
          <span>Export CSV</span>
        </button>
      </div>

      {/* 4-Column One UI Summary Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="rounded-[26px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5">
          <div className="text-xs text-slate-500 dark:text-slate-400">Pressure Range</div>
          <div className="mt-1.5 font-mono text-xl font-bold tabular-nums text-slate-950 dark:text-white">
            {formatPressureValue(tripStats.minP, config.pressureUnit)}–
            {formatPressureValue(tripStats.maxP, config.pressureUnit)}
            <span className="text-xs text-slate-400 ml-1 font-medium">{config.pressureUnit}</span>
          </div>
        </div>
        <div className="rounded-[26px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5">
          <div className="text-xs text-slate-500 dark:text-slate-400">Peak Tire Temp</div>
          <div className="mt-1.5 font-mono text-xl font-bold tabular-nums text-slate-950 dark:text-white">
            {formatTemperature(tripStats.maxT, config.temperatureUnit)}
          </div>
        </div>
        <div className="rounded-[26px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5">
          <div className="text-xs text-slate-500 dark:text-slate-400">Session Samples</div>
          <div className="mt-1.5 font-mono text-xl font-bold tabular-nums text-slate-950 dark:text-white">
            {tripStats.samples}
            <span className="text-xs text-slate-400 ml-1.5 font-medium">{elapsedMin}m</span>
          </div>
        </div>
        <div className="rounded-[26px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5">
          <div className="text-xs text-slate-500 dark:text-slate-400">Logged Alerts</div>
          <div className="mt-1.5 font-mono text-xl font-bold tabular-nums text-slate-950 dark:text-white">
            {alerts.length}
          </div>
        </div>
      </div>

      {/* Multi-Wheel Time-Series Card */}
      <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex flex-wrap items-center gap-4">
            <h2 className="text-base font-bold text-slate-950 dark:text-white">
              Multi-Wheel Curve
            </h2>
            <div className="flex flex-wrap items-center gap-3 text-xs font-mono">
              {activePositions.map((pos) => (
                <span
                  key={pos}
                  className="inline-flex items-center gap-1.5 text-slate-600 dark:text-slate-300"
                >
                  <span
                    className="w-3 h-1 rounded-full"
                    style={{ backgroundColor: WHEEL_SERIES_COLORS[pos] }}
                  />
                  <span>{getWheelLabel(pos, config.vehicleType).short}</span>
                </span>
              ))}
            </div>
          </div>

          <div className="inline-flex items-center p-1 rounded-full bg-[#F2F4F8] dark:bg-[#1B1F28] self-start">
            <button
              type="button"
              onClick={() => setChartMetric('pressure')}
              className={`px-4 py-2 min-h-[38px] rounded-full text-xs font-semibold transition-colors whitespace-nowrap ${
                chartMetric === 'pressure'
                  ? 'cielo-btn-primary'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
              }`}
            >
              Pressure ({config.pressureUnit})
            </button>
            <button
              type="button"
              onClick={() => setChartMetric('temperature')}
              className={`px-4 py-2 min-h-[38px] rounded-full text-xs font-semibold transition-colors whitespace-nowrap ${
                chartMetric === 'temperature'
                  ? 'cielo-btn-primary'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
              }`}
            >
              Temp (°{config.temperatureUnit})
            </button>
          </div>
        </div>

        <div className="min-h-[24px] flex flex-wrap items-center gap-x-4 gap-y-1 text-xs font-mono tabular-nums text-slate-500 dark:text-slate-400">
          {activeHoverPoint ? (
            <>
              <span className="text-slate-900 dark:text-slate-100 font-semibold">
                {new Date(activeHoverPoint.timestamp).toLocaleTimeString()}
              </span>
              {activePositions.map((pos) => (
                <span key={pos} style={{ color: WHEEL_SERIES_COLORS[pos] }}>
                  {getWheelLabel(pos, config.vehicleType).short}:{' '}
                  {chartMetric === 'pressure'
                    ? `${formatPressureValue(activeHoverPoint.pressuresPsi[pos] ?? 0, config.pressureUnit)} ${config.pressureUnit}`
                    : formatTemperature(
                        activeHoverPoint.temperaturesC[pos] ?? 0,
                        config.temperatureUnit
                      )}
                </span>
              ))}
            </>
          ) : (
            <span>Hover or drag across the curve to inspect exact timestamped readings.</span>
          )}
        </div>

        <div className="w-full overflow-x-auto">
          <svg
            viewBox={`0 0 ${chartGeometry.width} ${chartGeometry.height}`}
            className="w-full h-64 min-w-[540px] cursor-crosshair select-none"
            onMouseLeave={() => setHoverIdx(null)}
            onMouseMove={(e) => {
              const rect = e.currentTarget.getBoundingClientRect();
              const relX = ((e.clientX - rect.left) / rect.width) * chartGeometry.width;
              const clamped = Math.max(
                chartGeometry.padL,
                Math.min(chartGeometry.width - chartGeometry.padR, relX)
              );
              const ratio = (clamped - chartGeometry.padL) / chartGeometry.plotW;
              const idx = Math.round(ratio * (history.length - 1));
              setHoverIdx(Math.max(0, Math.min(history.length - 1, idx)));
            }}
          >
            {chartGeometry.yTicks.map((tick, i) => (
              <g key={i}>
                <line
                  x1={chartGeometry.padL}
                  y1={tick.y}
                  x2={chartGeometry.width - chartGeometry.padR}
                  y2={tick.y}
                  className="stroke-slate-200 dark:stroke-white/[0.06]"
                  strokeWidth="1"
                />
                <text
                  x={chartGeometry.padL - 8}
                  y={tick.y + 4}
                  textAnchor="end"
                  className="fill-slate-500 dark:fill-slate-400 text-[10px] font-mono"
                >
                  {tick.label}
                </text>
              </g>
            ))}

            {chartMetric === 'pressure' && (
              <>
                <line
                  x1={chartGeometry.padL}
                  y1={chartGeometry.refTargetY}
                  x2={chartGeometry.width - chartGeometry.padR}
                  y2={chartGeometry.refTargetY}
                  stroke="#34D399"
                  strokeOpacity="0.45"
                  strokeDasharray="5 5"
                  strokeWidth="1.2"
                />
                {chartGeometry.refLowY !== null && (
                  <line
                    x1={chartGeometry.padL}
                    y1={chartGeometry.refLowY}
                    x2={chartGeometry.width - chartGeometry.padR}
                    y2={chartGeometry.refLowY}
                    stroke="#F59E0B"
                    strokeOpacity="0.55"
                    strokeDasharray="4 4"
                    strokeWidth="1.2"
                  />
                )}
              </>
            )}

            {chartGeometry.series.map((s) => (
              <polyline
                key={s.pos}
                fill="none"
                stroke={s.color}
                strokeWidth="2.4"
                strokeLinecap="round"
                strokeLinejoin="round"
                points={s.points}
              />
            ))}

            {hoverIdx !== null && history[hoverIdx] && (
              <line
                x1={chartGeometry.xFor(hoverIdx)}
                y1={chartGeometry.padT}
                x2={chartGeometry.xFor(hoverIdx)}
                y2={chartGeometry.height - chartGeometry.padB}
                className="stroke-slate-400 dark:stroke-slate-500"
                strokeWidth="1"
                strokeDasharray="3 3"
              />
            )}

            {history.length > 0 && (
              <>
                <text
                  x={chartGeometry.padL}
                  y={chartGeometry.height - 8}
                  className="fill-slate-400 dark:fill-slate-500 text-[10px] font-mono"
                >
                  {new Date(history[0].timestamp).toLocaleTimeString([], {
                    hour: '2-digit',
                    minute: '2-digit',
                    second: '2-digit',
                  })}
                </text>
                <text
                  x={chartGeometry.width - chartGeometry.padR}
                  y={chartGeometry.height - 8}
                  textAnchor="end"
                  className="fill-slate-400 dark:fill-slate-500 text-[10px] font-mono"
                >
                  {new Date(history[history.length - 1].timestamp).toLocaleTimeString([], {
                    hour: '2-digit',
                    minute: '2-digit',
                    second: '2-digit',
                  })}
                </text>
              </>
            )}
          </svg>
        </div>
      </section>

      {/* Alert Event List */}
      <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-base font-bold text-slate-950 dark:text-white">
            Alert Log
          </h2>

          <div className="flex flex-wrap items-center gap-2">
            <div className="inline-flex items-center p-1 rounded-full bg-[#F2F4F8] dark:bg-[#1B1F28]">
              {(['all', 'critical', 'warning'] as const).map((level) => (
                <button
                  key={level}
                  type="button"
                  onClick={() => setSeverityFilter(level)}
                  className={`px-3.5 py-1.5 rounded-full text-xs font-semibold capitalize transition-colors ${
                    severityFilter === level
                      ? 'cielo-btn-primary'
                      : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                  }`}
                >
                  {level}
                </button>
              ))}
            </div>

            {alerts.length > 0 && (
              <button
                type="button"
                onClick={onClearAlerts}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 min-h-[38px] rounded-full text-xs font-semibold bg-[#F2F4F8] dark:bg-[#1B1F28] text-slate-600 dark:text-slate-300 hover:text-rose-500 transition-colors"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>Clear</span>
              </button>
            )}
          </div>
        </div>

        {filteredAlerts.length === 0 ? (
          <div className="py-10 text-center text-sm text-slate-500 dark:text-slate-400">
            No tire alerts logged yet. Trigger a scenario from the Drive Quick Panel or pair live sensors.
          </div>
        ) : (
          <div className="divide-y divide-slate-100 dark:divide-white/[0.06]">
            {filteredAlerts.map((entry) => (
              <div
                key={entry.id}
                className="py-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-2"
              >
                <div className="flex items-start gap-3">
                  <AlertTriangle
                    className={`w-4 h-4 mt-0.5 shrink-0 ${
                      entry.severity === 'critical'
                        ? 'text-rose-500'
                        : entry.severity === 'warning'
                          ? 'text-amber-500'
                          : 'text-slate-400'
                    }`}
                  />
                  <div>
                    <div className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                      {entry.message}
                    </div>
                    <div className="mt-0.5 text-xs font-mono text-slate-500 dark:text-slate-400">
                      {entry.severity.toUpperCase()} · Wheel {entry.position} ·{' '}
                      {entry.acknowledged ? 'Acknowledged' : 'Active'}
                    </div>
                  </div>
                </div>
                <span className="text-xs font-mono tabular-nums text-slate-500 dark:text-slate-400 sm:text-right shrink-0">
                  {new Date(entry.timestamp).toLocaleTimeString()}
                </span>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
};
