import React from 'react';
import {
  AlertTriangle,
  BatteryLow,
  Bluetooth,
  CheckCircle2,
  Flame,
  Radio,
  WifiOff,
} from 'lucide-react';
import { TireAlertStatus, TireTelemetry, VehicleConfig } from '../types/tpms';
import {
  formatPressureDelta,
  formatPressureValue,
  formatTemperature,
  getTargetPressurePsi,
  getWheelLabel,
} from '../utils/units';

interface TireCardProps {
  tire: TireTelemetry;
  status: TireAlertStatus;
  config: VehicleConfig;
  selected: boolean;
  onSelect: () => void;
  align?: 'left' | 'right';
  largeHeadUnit?: boolean;
}

export const TireCard: React.FC<TireCardProps> = ({
  tire,
  status,
  config,
  selected,
  onSelect,
  align = 'left',
  largeHeadUnit = false,
}) => {
  const targetPsi = getTargetPressurePsi(tire.position, config);
  const deltaPsi = tire.pressurePsi - targetPsi;
  const label = getWheelLabel(tire.position, config.vehicleType);

  const minGauge = Math.max(8, targetPsi - 14);
  const maxGauge = targetPsi + 14;
  const fillPct = Math.min(
    100,
    Math.max(4, ((tire.pressurePsi - minGauge) / (maxGauge - minGauge)) * 100)
  );
  const targetMarkerPct = ((targetPsi - minGauge) / (maxGauge - minGauge)) * 100;

  const tone = {
    nominal: {
      surface: selected
        ? 'bg-white/95 dark:bg-[#1A2130]/95 cielo-accent-ring shadow-lg shadow-black/[0.04]'
        : 'bg-slate-100/80 dark:bg-[#171C26]/85 backdrop-blur-md hover:bg-slate-100 dark:hover:bg-[#1E2432]',
      statusText: 'text-emerald-600 dark:text-emerald-400',
      bar: 'bg-emerald-500 dark:bg-emerald-400',
      value: 'text-slate-950 dark:text-white',
    },
    warning: {
      surface: selected
        ? 'bg-amber-50/95 dark:bg-[#2A2113]/95 ring-2 ring-amber-500 shadow-lg'
        : 'bg-amber-50/80 dark:bg-[#241C11]/90 ring-1 ring-amber-500/45 hover:ring-amber-500/80',
      statusText: 'text-amber-700 dark:text-amber-400',
      bar: 'bg-amber-500',
      value: 'text-amber-700 dark:text-amber-300',
    },
    critical: {
      surface: selected
        ? 'bg-rose-50/95 dark:bg-[#2E1419]/95 ring-2 ring-rose-500 shadow-lg'
        : 'bg-rose-50/85 dark:bg-[#261216]/90 ring-1 ring-rose-500/60 hover:ring-rose-500',
      statusText: 'text-rose-600 dark:text-rose-400',
      bar: 'bg-rose-500',
      value: 'text-rose-600 dark:text-rose-400',
    },
    offline: {
      surface: selected
        ? 'bg-slate-100 dark:bg-[#1A1F29] cielo-accent-ring'
        : 'bg-slate-100/75 dark:bg-[#161A22]/85',
      statusText: 'text-slate-500 dark:text-slate-400',
      bar: 'bg-slate-400 dark:bg-slate-600',
      value: 'text-slate-400 dark:text-slate-500',
    },
  }[status.severity];

  const StatusIcon =
    status.code === 'HIGH_TEMP'
      ? Flame
      : status.code === 'LOW_BATTERY'
        ? BatteryLow
        : status.severity === 'offline'
          ? WifiOff
          : status.severity === 'nominal'
            ? CheckCircle2
            : AlertTriangle;

  const isRightAligned = align === 'right';

  return (
    <button
      type="button"
      onClick={onSelect}
      className={`w-full text-left rounded-[26px] transition-all duration-150 active:scale-[0.985] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 ${
        largeHeadUnit ? 'p-5 sm:p-6' : 'p-4 sm:p-5'
      } ${tone.surface}`}
    >
      <div
        className={`flex items-center justify-between gap-2 ${
          isRightAligned ? 'sm:flex-row-reverse' : ''
        }`}
      >
        <div
          className={`flex items-center gap-1.5 min-w-0 ${
            isRightAligned ? 'sm:flex-row-reverse' : ''
          }`}
        >
          <span className="text-sm font-bold text-slate-900 dark:text-slate-100 whitespace-nowrap">
            {label.full}
          </span>
          <span className="text-xs font-mono text-slate-400 dark:text-slate-500 whitespace-nowrap">
            {label.short}
          </span>
        </div>

        <div
          className={`flex items-center gap-1 text-xs font-semibold whitespace-nowrap shrink-0 ${tone.statusText}`}
        >
          <StatusIcon className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
          <span>{status.label}</span>
        </div>
      </div>

      <div
        className={`mt-3 flex items-baseline gap-1.5 ${
          isRightAligned ? 'sm:justify-end' : ''
        }`}
      >
        <span
          className={`font-mono font-bold tracking-tight tabular-nums leading-none ${
            largeHeadUnit ? 'text-5xl sm:text-[56px]' : 'text-4xl sm:text-[42px]'
          } ${tone.value}`}
        >
          {status.severity === 'offline'
            ? '--.-'
            : formatPressureValue(tire.pressurePsi, config.pressureUnit)}
        </span>
        <span className="text-xs font-mono font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
          {config.pressureUnit}
        </span>
      </div>

      <div className="mt-4 relative h-2 w-full rounded-full bg-slate-200/90 dark:bg-white/[0.08] overflow-visible">
        <div
          className={`h-full rounded-full transition-all duration-300 ${tone.bar}`}
          style={{ width: `${status.severity === 'offline' ? 0 : fillPct}%` }}
        />
        <div
          className="absolute -top-1 h-4 w-1 bg-slate-900/75 dark:bg-white/80 rounded-full"
          style={{ left: `calc(${targetMarkerPct}% - 2px)` }}
          title={`Target ${formatPressureValue(targetPsi, config.pressureUnit)} ${config.pressureUnit}`}
        />
      </div>

      <div
        className={`mt-3.5 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs font-mono tabular-nums text-slate-600 dark:text-slate-400 ${
          isRightAligned ? 'sm:justify-end' : ''
        }`}
      >
        <span className="font-medium text-slate-800 dark:text-slate-200">
          {status.severity === 'offline'
            ? '--'
            : formatTemperature(tire.temperatureC, config.temperatureUnit)}
        </span>
        <span aria-hidden="true" className="text-slate-300 dark:text-slate-600">
          ·
        </span>
        <span
          className={
            Math.abs(deltaPsi) >= config.lowPressureOffsetPsi
              ? tone.statusText
              : ''
          }
        >
          {status.severity === 'offline'
            ? 'No link'
            : formatPressureDelta(deltaPsi, config.pressureUnit)}
        </span>
        <span aria-hidden="true" className="text-slate-300 dark:text-slate-600">
          ·
        </span>
        <span>{tire.batteryPercent}%</span>
        <span aria-hidden="true" className="text-slate-300 dark:text-slate-600">
          ·
        </span>
        <span className="inline-flex items-center gap-1">
          {tire.source === 'ble' ? (
            <Bluetooth className="w-3 h-3 cielo-accent-text" aria-hidden="true" />
          ) : (
            <Radio className="w-3 h-3 text-slate-400" aria-hidden="true" />
          )}
          <span>{tire.source === 'ble' ? 'BLE' : 'Sim'}</span>
        </span>
      </div>
    </button>
  );
};
