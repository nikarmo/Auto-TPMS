import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Bluetooth,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Layers,
  Pause,
  Play,
  RotateCcw,
  Volume2,
  VolumeX,
} from 'lucide-react';
import {
  SimulationScenario,
  TelemetryPoint,
  TireAlertStatus,
  TireTelemetry,
  VehicleConfig,
  WheelPosition,
} from '../types/tpms';
import {
  convertPressure,
  formatPressureDelta,
  formatPressureValue,
  formatSignalQuality,
  formatTemperature,
  formatTimeAgo,
  getTargetPressurePsi,
  getWheelLabel,
} from '../utils/units';
import { TireCard } from './TireCard';
import { VehicleChassisSvg } from './VehicleChassisSvg';

interface MonitorViewProps {
  config: VehicleConfig;
  updateConfig: (patch: Partial<VehicleConfig>) => void;
  tires: Record<WheelPosition, TireTelemetry>;
  statuses: Record<WheelPosition, TireAlertStatus>;
  activePositions: WheelPosition[];
  activeFaults: {
    position: WheelPosition;
    tire: TireTelemetry;
    status: TireAlertStatus;
  }[];
  isBannerSilenced: boolean;
  onAcknowledgeAlerts: () => void;
  history: TelemetryPoint[];
  simulationRunning: boolean;
  setSimulationRunning: (running: boolean) => void;
  scenario: SimulationScenario;
  onSelectScenario: (scenario: SimulationScenario) => void;
  onRestoreNominal: () => void;
  speedMph: number;
  nowTick: number;
  connectedBleCount: number;
  onPairWheelBle: (pos: WheelPosition) => void;
  bleConnecting: boolean;
}

const SCENARIO_OPTIONS: { id: SimulationScenario; label: string }[] = [
  { id: 'highway', label: 'Highway' },
  { id: 'cold_start', label: 'Cold Start' },
  { id: 'slow_leak_rl', label: 'Slow Leak RL' },
  { id: 'rapid_puncture_fr', label: 'Rapid Leak FR' },
  { id: 'brake_heat_fl', label: 'Overheat FL' },
  { id: 'low_battery_rr', label: 'Low Cell RR' },
];

export const MonitorView: React.FC<MonitorViewProps> = ({
  config,
  updateConfig,
  tires,
  statuses,
  activePositions,
  activeFaults,
  isBannerSilenced,
  onAcknowledgeAlerts,
  history,
  simulationRunning,
  setSimulationRunning,
  scenario,
  onSelectScenario,
  onRestoreNominal,
  speedMph,
  nowTick,
  connectedBleCount,
  onPairWheelBle,
  bleConnecting,
}) => {
  const [selectedWheel, setSelectedWheel] = useState<WheelPosition>('FL');
  const [floatingTab, setFloatingTab] = useState<'diagnostics' | 'scenarios'>('diagnostics');

  const activeSelectedWheel = activePositions.includes(selectedWheel)
    ? selectedWheel
    : activePositions[0];

  const selectedTire = tires[activeSelectedWheel];
  const selectedStatus = statuses[activeSelectedWheel];
  const selectedTargetPsi = getTargetPressurePsi(activeSelectedWheel, config);
  const selectedLabel = getWheelLabel(activeSelectedWheel, config.vehicleType);

  const axleMetrics = useMemo(() => {
    if (config.vehicleType === 'motorcycle') {
      return {
        frontAvg: tires.FL.pressurePsi,
        rearAvg: tires.RL.pressurePsi,
        maxTempC: Math.max(tires.FL.temperatureC, tires.RL.temperatureC),
      };
    }
    const frontAvg = (tires.FL.pressurePsi + tires.FR.pressurePsi) / 2;
    const rearAvg = (tires.RL.pressurePsi + tires.RR.pressurePsi) / 2;
    const maxTempC = Math.max(
      tires.FL.temperatureC,
      tires.FR.temperatureC,
      tires.RL.temperatureC,
      tires.RR.temperatureC
    );
    return { frontAvg, rearAvg, maxTempC };
  }, [config.vehicleType, tires]);

  const sparkline = useMemo(() => {
    const slice = history.slice(-30);
    if (slice.length < 2) return null;
    const values = slice.map((p) =>
      convertPressure(
        p.pressuresPsi[activeSelectedWheel] ?? selectedTire.pressurePsi,
        config.pressureUnit
      )
    );
    const targetVal = convertPressure(selectedTargetPsi, config.pressureUnit);
    const minVal = Math.min(...values, targetVal - convertPressure(4, config.pressureUnit));
    const maxVal = Math.max(...values, targetVal + convertPressure(4, config.pressureUnit));
    const span = Math.max(0.5, maxVal - minVal);

    const w = 310;
    const h = 76;
    const padY = 8;

    const coords = values.map((v, idx) => {
      const x = (idx / (values.length - 1)) * w;
      const y = h - padY - ((v - minVal) / span) * (h - padY * 2);
      return { x, y };
    });

    const linePoints = coords.map((c) => `${c.x.toFixed(1)},${c.y.toFixed(1)}`).join(' ');
    const areaPath = `M ${coords[0].x.toFixed(1)},${h} L ${coords
      .map((c) => `${c.x.toFixed(1)},${c.y.toFixed(1)}`)
      .join(' L ')} L ${coords[coords.length - 1].x.toFixed(1)},${h} Z`;

    const targetY = h - padY - ((targetVal - minVal) / span) * (h - padY * 2);
    return { linePoints, areaPath, targetY, w, h };
  }, [
    history,
    activeSelectedWheel,
    selectedTire.pressurePsi,
    config.pressureUnit,
    selectedTargetPsi,
  ]);

  const isMotorcycle = config.vehicleType === 'motorcycle';
  const floatingOpen = config.floatingPanelsOpen;
  const primaryFault = activeFaults[0];

  const sparkStrokeColor =
    selectedStatus.severity === 'critical'
      ? '#F43F5E'
      : selectedStatus.severity === 'warning'
        ? '#F59E0B'
        : 'var(--cielo-accent)';

  return (
    <div className="space-y-4">
      {/* Cielo Edge-to-Edge Full-Bleed Primary Stage */}
      <div className="relative rounded-[36px] overflow-hidden bg-white dark:bg-[#0F131B] border border-slate-200/80 dark:border-white/[0.07] shadow-xl shadow-black/[0.03] dark:shadow-black/40 min-h-[600px] xl:min-h-[650px] flex flex-col">
        {/* Ambient Material 3 Expressive Radial Canvas Backdrop + Subtle Road Horizon Lines */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0"
          style={{
            background:
              'radial-gradient(ellipse 65% 55% at 42% 48%, var(--cielo-glow), transparent 72%)',
          }}
        />
        <svg
          aria-hidden="true"
          viewBox="0 0 1200 700"
          preserveAspectRatio="none"
          className="pointer-events-none absolute inset-0 w-full h-full opacity-[0.35] dark:opacity-[0.18]"
        >
          <path
            d="M 380 0 L 240 700"
            className="stroke-slate-300 dark:stroke-slate-700"
            strokeWidth="1.5"
            strokeDasharray="10 14"
          />
          <path
            d="M 640 0 L 780 700"
            className="stroke-slate-300 dark:stroke-slate-700"
            strokeWidth="1.5"
            strokeDasharray="10 14"
          />
        </svg>

        {/* Top Floating Bar inside the Edge-to-Edge Stage */}
        <div className="relative z-10 flex flex-wrap items-center justify-between gap-4 px-5 sm:px-7 pt-5 sm:pt-6">
          <div>
            <h1 className="text-xl sm:text-2xl font-bold tracking-tight text-slate-950 dark:text-white text-balance">
              {config.vehicleName}
            </h1>
            <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs font-mono tabular-nums text-slate-500 dark:text-slate-400">
              <span>
                {connectedBleCount > 0
                  ? `${connectedBleCount} BLE linked`
                  : 'Simulated Drive'}
              </span>
              <span aria-hidden="true">·</span>
              <span>{speedMph} mph</span>
              <span aria-hidden="true">·</span>
              <span>
                Front {formatPressureValue(axleMetrics.frontAvg, config.pressureUnit)} / Rear{' '}
                {formatPressureValue(axleMetrics.rearAvg, config.pressureUnit)}{' '}
                {config.pressureUnit}
              </span>
              <span aria-hidden="true">·</span>
              <span>Peak {formatTemperature(axleMetrics.maxTempC, config.temperatureUnit)}</span>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => updateConfig({ floatingPanelsOpen: !floatingOpen })}
              className={`inline-flex items-center gap-2 px-4 py-2.5 min-h-[42px] rounded-full text-xs font-semibold transition-all active:scale-95 whitespace-nowrap ${
                floatingOpen
                  ? 'cielo-tint-bg'
                  : 'bg-slate-100/90 dark:bg-white/[0.08] text-slate-700 dark:text-slate-200 hover:bg-slate-200/80 dark:hover:bg-white/[0.12]'
              }`}
            >
              <Layers className="w-4 h-4 shrink-0" />
              <span>{floatingOpen ? 'Hide Floating Card' : 'Show Floating Card'}</span>
            </button>
          </div>
        </div>

        {/* Floating Cielo Heads-Up Alert Toast (when active) */}
        {primaryFault && (
          <div className="relative z-20 px-5 sm:px-7 mt-4">
            <div
              role="alert"
              className={`rounded-[26px] p-4 sm:px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-lg ${
                primaryFault.status.severity === 'critical'
                  ? 'bg-rose-600 text-white dark:bg-[#C81E35]'
                  : 'bg-amber-500 text-slate-950 dark:bg-[#D97706] dark:text-white'
              }`}
            >
              <div className="flex items-start gap-3">
                <div className="w-10 h-10 rounded-full bg-black/15 flex items-center justify-center shrink-0">
                  <AlertTriangle className="w-5 h-5" />
                </div>
                <div className="space-y-0.5">
                  <div className="text-sm sm:text-base font-bold leading-snug">
                    {getWheelLabel(primaryFault.position, config.vehicleType).full} —{' '}
                    {primaryFault.status.label}
                    {activeFaults.length > 1 ? ` (+${activeFaults.length - 1} more)` : ''}
                  </div>
                  <p className="text-xs font-mono opacity-90">
                    {formatPressureValue(primaryFault.tire.pressurePsi, config.pressureUnit)}{' '}
                    {config.pressureUnit} ·{' '}
                    {formatTemperature(primaryFault.tire.temperatureC, config.temperatureUnit)} ·{' '}
                    {primaryFault.status.detail}
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-2 shrink-0">
                {!isBannerSilenced && (
                  <button
                    type="button"
                    onClick={onAcknowledgeAlerts}
                    className="px-4 py-2.5 min-h-[44px] rounded-full text-xs font-bold bg-white text-slate-950 hover:bg-slate-100 transition-colors active:scale-95 whitespace-nowrap"
                  >
                    Silence
                  </button>
                )}
                <button
                  type="button"
                  onClick={onRestoreNominal}
                  className="inline-flex items-center gap-1.5 px-4 py-2.5 min-h-[44px] rounded-full text-xs font-semibold bg-black/20 hover:bg-black/30 text-current transition-colors active:scale-95 whitespace-nowrap"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Reset Normal</span>
                </button>
              </div>
            </div>
          </div>
        )}

        {/* Primary Edge-to-Edge Vehicle + Tire Telemetry Area */}
        <div
          className={`relative z-10 flex-1 flex flex-col justify-center px-5 sm:px-7 py-6 transition-all duration-200 ${
            floatingOpen ? 'xl:pr-[396px]' : ''
          }`}
        >
          {isMotorcycle ? (
            <div className="grid grid-cols-1 sm:grid-cols-[1fr_190px_1fr] gap-5 items-center max-w-4xl mx-auto w-full">
              <TireCard
                tire={tires.FL}
                status={statuses.FL}
                config={config}
                selected={activeSelectedWheel === 'FL'}
                onSelect={() => setSelectedWheel('FL')}
                largeHeadUnit={!floatingOpen}
              />
              <VehicleChassisSvg
                config={config}
                tires={tires}
                statuses={statuses}
                selectedWheel={activeSelectedWheel}
                onSelectWheel={setSelectedWheel}
                compact={floatingOpen}
              />
              <TireCard
                tire={tires.RL}
                status={statuses.RL}
                config={config}
                selected={activeSelectedWheel === 'RL'}
                onSelect={() => setSelectedWheel('RL')}
                align="right"
                largeHeadUnit={!floatingOpen}
              />
            </div>
          ) : (
            <div className="grid grid-cols-1 lg:grid-cols-[1fr_205px_1fr] gap-4 sm:gap-5 items-center max-w-5xl mx-auto w-full">
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-1 gap-4">
                <TireCard
                  tire={tires.FL}
                  status={statuses.FL}
                  config={config}
                  selected={activeSelectedWheel === 'FL'}
                  onSelect={() => setSelectedWheel('FL')}
                  largeHeadUnit={!floatingOpen}
                />
                <TireCard
                  tire={tires.RL}
                  status={statuses.RL}
                  config={config}
                  selected={activeSelectedWheel === 'RL'}
                  onSelect={() => setSelectedWheel('RL')}
                  largeHeadUnit={!floatingOpen}
                />
              </div>

              <div className="flex flex-col items-center justify-center py-1">
                <VehicleChassisSvg
                  config={config}
                  tires={tires}
                  statuses={statuses}
                  selectedWheel={activeSelectedWheel}
                  onSelectWheel={setSelectedWheel}
                  compact={floatingOpen}
                />
                <div className="mt-2.5 flex items-center gap-1.5 text-xs font-semibold">
                  {activeFaults.length === 0 ? (
                    <>
                      <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500" />
                      <span className="text-emerald-600 dark:text-emerald-400">
                        All Tires Nominal
                      </span>
                    </>
                  ) : (
                    <>
                      <AlertTriangle className="w-3.5 h-3.5 text-amber-500" />
                      <span className="text-amber-600 dark:text-amber-400">
                        {activeFaults.length} Active Alert{activeFaults.length > 1 ? 's' : ''}
                      </span>
                    </>
                  )}
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-1 gap-4">
                <TireCard
                  tire={tires.FR}
                  status={statuses.FR}
                  config={config}
                  selected={activeSelectedWheel === 'FR'}
                  onSelect={() => setSelectedWheel('FR')}
                  align="right"
                  largeHeadUnit={!floatingOpen}
                />
                <TireCard
                  tire={tires.RR}
                  status={statuses.RR}
                  config={config}
                  selected={activeSelectedWheel === 'RR'}
                  onSelect={() => setSelectedWheel('RR')}
                  align="right"
                  largeHeadUnit={!floatingOpen}
                />
              </div>
            </div>
          )}

          {!isMotorcycle && config.includeSpare && (
            <div className="mt-5 max-w-md mx-auto w-full">
              <TireCard
                tire={tires.SPARE}
                status={statuses.SPARE}
                config={config}
                selected={activeSelectedWheel === 'SPARE'}
                onSelect={() => setSelectedWheel('SPARE')}
                largeHeadUnit={!floatingOpen}
              />
            </div>
          )}
        </div>

        {/* CIELO OVERLAPPING FLOATING WINDOW (Frosted Material 3 Expressive Panel) */}
        {floatingOpen ? (
          <aside
            aria-label="Cielo Floating Inspector"
            className="relative xl:absolute xl:right-5 xl:bottom-5 xl:w-[356px] z-20 mx-4 mb-5 xl:m-0 rounded-[30px] bg-white/88 dark:bg-[#171C27]/86 backdrop-blur-2xl border border-slate-200/90 dark:border-white/[0.1] shadow-2xl shadow-black/15 dark:shadow-black/50 p-5 space-y-4"
          >
            {/* Floating Window Header: Expressive Segmented Tabs + Minimize */}
            <div className="flex items-center justify-between gap-2">
              <div className="inline-flex items-center p-1 rounded-full bg-slate-100/90 dark:bg-white/[0.07]">
                <button
                  type="button"
                  onClick={() => setFloatingTab('diagnostics')}
                  className={`px-3.5 py-1.5 min-h-[34px] rounded-full text-xs font-semibold transition-all whitespace-nowrap ${
                    floatingTab === 'diagnostics'
                      ? 'cielo-btn-primary shadow-xs'
                      : 'text-slate-600 dark:text-slate-300'
                  }`}
                >
                  {selectedLabel.short} Detail
                </button>
                <button
                  type="button"
                  onClick={() => setFloatingTab('scenarios')}
                  className={`px-3.5 py-1.5 min-h-[34px] rounded-full text-xs font-semibold transition-all whitespace-nowrap ${
                    floatingTab === 'scenarios'
                      ? 'cielo-btn-primary shadow-xs'
                      : 'text-slate-600 dark:text-slate-300'
                  }`}
                >
                  Drive Sim
                </button>
              </div>

              <button
                type="button"
                onClick={() => updateConfig({ floatingPanelsOpen: false })}
                aria-label="Minimize floating card"
                title="Minimize floating card"
                className="w-9 h-9 rounded-full flex items-center justify-center bg-slate-100 dark:bg-white/[0.08] text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-white/[0.14] transition-colors"
              >
                <ChevronDown className="w-4 h-4" />
              </button>
            </div>

            {floatingTab === 'diagnostics' ? (
              <div className="space-y-4">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <div className="text-base font-bold text-slate-950 dark:text-white">
                      {selectedLabel.full}
                    </div>
                    <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
                      {selectedTire.sensorId} · {formatTimeAgo(selectedTire.lastUpdated, nowTick)}
                    </div>
                  </div>
                  <button
                    type="button"
                    disabled={bleConnecting}
                    onClick={() => onPairWheelBle(activeSelectedWheel)}
                    className="cielo-tint-bg inline-flex items-center gap-1.5 px-3.5 py-2 min-h-[38px] rounded-full text-xs font-semibold transition-all active:scale-95 whitespace-nowrap disabled:opacity-50"
                  >
                    <Bluetooth className="w-3.5 h-3.5" />
                    <span>{selectedTire.source === 'ble' ? 'Re-Pair' : 'Pair BLE'}</span>
                  </button>
                </div>

                {/* 2x2 Expressive Soft Metric Tiles */}
                <div className="grid grid-cols-2 gap-2.5">
                  <div className="rounded-[20px] bg-slate-100/80 dark:bg-white/[0.05] p-3">
                    <div className="text-[11px] text-slate-500 dark:text-slate-400">Deviation</div>
                    <div className="mt-0.5 font-mono text-sm font-bold tabular-nums text-slate-950 dark:text-white">
                      {formatPressureDelta(
                        selectedTire.pressurePsi - selectedTargetPsi,
                        config.pressureUnit
                      )}
                    </div>
                  </div>
                  <div className="rounded-[20px] bg-slate-100/80 dark:bg-white/[0.05] p-3">
                    <div className="text-[11px] text-slate-500 dark:text-slate-400">Leak Rate</div>
                    <div className="mt-0.5 font-mono text-sm font-bold tabular-nums text-slate-950 dark:text-white">
                      {selectedTire.pressureRatePsiPerMin === 0
                        ? '0.0 /min'
                        : `${formatPressureDelta(selectedTire.pressureRatePsiPerMin, config.pressureUnit)}/m`}
                    </div>
                  </div>
                  <div className="rounded-[20px] bg-slate-100/80 dark:bg-white/[0.05] p-3">
                    <div className="text-[11px] text-slate-500 dark:text-slate-400">Battery Cell</div>
                    <div className="mt-0.5 font-mono text-sm font-bold tabular-nums text-slate-950 dark:text-white">
                      {selectedTire.batteryVoltage.toFixed(2)}V · {selectedTire.batteryPercent}%
                    </div>
                  </div>
                  <div className="rounded-[20px] bg-slate-100/80 dark:bg-white/[0.05] p-3">
                    <div className="text-[11px] text-slate-500 dark:text-slate-400">Signal</div>
                    <div className="mt-0.5 font-mono text-sm font-bold tabular-nums text-slate-950 dark:text-white">
                      {selectedTire.rssi} dBm · {formatSignalQuality(selectedTire.rssi)}
                    </div>
                  </div>
                </div>

                {/* Live Trend Sparkline */}
                <div>
                  <div className="flex items-center justify-between text-[11px] text-slate-500 dark:text-slate-400 mb-1.5">
                    <span>Pressure Trend ({config.pressureUnit})</span>
                    <span className="font-mono tabular-nums">
                      {selectedTire.packetCount} frames
                    </span>
                  </div>
                  {sparkline && (
                    <svg
                      viewBox={`0 0 ${sparkline.w} ${sparkline.h}`}
                      className="w-full h-20 overflow-visible"
                      preserveAspectRatio="none"
                    >
                      <defs>
                        <linearGradient id="cieloSparkFill" x1="0" y1="0" x2="0" y2="1">
                          <stop offset="0%" stopColor={sparkStrokeColor} stopOpacity="0.28" />
                          <stop offset="100%" stopColor={sparkStrokeColor} stopOpacity="0" />
                        </linearGradient>
                      </defs>
                      <line
                        x1="0"
                        y1={sparkline.targetY}
                        x2={sparkline.w}
                        y2={sparkline.targetY}
                        className="stroke-slate-300 dark:stroke-white/15"
                        strokeWidth="1"
                        strokeDasharray="4 4"
                      />
                      <path d={sparkline.areaPath} fill="url(#cieloSparkFill)" />
                      <polyline
                        fill="none"
                        stroke={sparkStrokeColor}
                        strokeWidth="2.5"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                        points={sparkline.linePoints}
                      />
                    </svg>
                  )}
                </div>
              </div>
            ) : (
              <div className="space-y-3.5">
                {/* Stream & Chime Expressive Pill Controls */}
                <div className="grid grid-cols-2 gap-2.5">
                  <button
                    type="button"
                    onClick={() => setSimulationRunning(!simulationRunning)}
                    className={`flex items-center justify-center gap-2 py-3 px-3 min-h-[46px] rounded-[20px] text-xs font-semibold transition-all active:scale-95 ${
                      simulationRunning
                        ? 'cielo-btn-primary'
                        : 'bg-slate-100 dark:bg-white/[0.06] text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {simulationRunning ? (
                      <Pause className="w-4 h-4 shrink-0" />
                    ) : (
                      <Play className="w-4 h-4 shrink-0" />
                    )}
                    <span>{simulationRunning ? 'Live Feed' : 'Paused'}</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => updateConfig({ audibleAlerts: !config.audibleAlerts })}
                    className={`flex items-center justify-center gap-2 py-3 px-3 min-h-[46px] rounded-[20px] text-xs font-semibold transition-all active:scale-95 ${
                      config.audibleAlerts
                        ? 'cielo-btn-primary'
                        : 'bg-slate-100 dark:bg-white/[0.06] text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {config.audibleAlerts ? (
                      <Volume2 className="w-4 h-4 shrink-0" />
                    ) : (
                      <VolumeX className="w-4 h-4 shrink-0" />
                    )}
                    <span>{config.audibleAlerts ? 'Chimes On' : 'Muted'}</span>
                  </button>
                </div>

                {/* Road-Test & Fault Injection Grid */}
                <div className="grid grid-cols-2 gap-2">
                  {SCENARIO_OPTIONS.map((opt) => {
                    const active = scenario === opt.id;
                    const isFault = opt.id !== 'highway' && opt.id !== 'cold_start';
                    return (
                      <button
                        key={opt.id}
                        type="button"
                        onClick={() => onSelectScenario(opt.id)}
                        className={`px-3 py-2.5 min-h-[44px] rounded-[18px] text-xs font-semibold transition-all active:scale-95 whitespace-nowrap truncate ${
                          active
                            ? isFault
                              ? 'bg-rose-500/18 text-rose-600 dark:text-rose-400 ring-1 ring-rose-500/50'
                              : 'cielo-tint-bg cielo-accent-ring'
                            : 'bg-slate-100/90 dark:bg-white/[0.05] text-slate-700 dark:text-slate-300 hover:bg-slate-200/80 dark:hover:bg-white/[0.1]'
                        }`}
                      >
                        {opt.label}
                      </button>
                    );
                  })}
                </div>
              </div>
            )}
          </aside>
        ) : (
          /* Collapsed Cielo Floating Mini-Pill Dock (Edge-to-Edge Mode!) */
          <div className="relative xl:absolute xl:right-5 xl:bottom-5 z-20 mx-5 mb-5 xl:m-0 flex justify-end">
            <button
              type="button"
              onClick={() => updateConfig({ floatingPanelsOpen: true })}
              className="inline-flex items-center gap-3 px-4 py-2.5 min-h-[48px] rounded-full bg-white/90 dark:bg-[#171C27]/90 backdrop-blur-2xl border border-slate-200/90 dark:border-white/[0.1] shadow-xl text-xs font-semibold text-slate-900 dark:text-white hover:scale-[1.01] transition-transform active:scale-95"
            >
              <span className="font-mono cielo-accent-text">
                {selectedLabel.short}{' '}
                {formatPressureValue(selectedTire.pressurePsi, config.pressureUnit)}{' '}
                {config.pressureUnit}
              </span>
              <span aria-hidden="true" className="text-slate-300 dark:text-slate-600">
                ·
              </span>
              <span>Open Inspector</span>
              <ChevronUp className="w-4 h-4 text-slate-400" />
            </button>
          </div>
        )}
      </div>
    </div>
  );
};
