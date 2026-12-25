import React from 'react';
import {
  Moon,
  RotateCcw,
  Sun,
  Volume2,
} from 'lucide-react';
import { audioAlertService } from '../services/audioAlertService';
import {
  DynamicAccent,
  PressureUnit,
  TemperatureUnit,
  VehicleConfig,
  VehicleType,
} from '../types/tpms';
import { formatPressureValue, formatTemperature } from '../utils/units';

interface SettingsViewProps {
  config: VehicleConfig;
  updateConfig: (patch: Partial<VehicleConfig>) => void;
  onResetConfig: () => void;
}

const VEHICLE_PRESETS: {
  type: VehicleType;
  label: string;
  defaultFront: number;
  defaultRear: number;
  desc: string;
}[] = [
  {
    type: 'sedan',
    label: 'Sedan / Coupe',
    defaultFront: 33,
    defaultRear: 33,
    desc: '4-wheel passenger layout',
  },
  {
    type: 'suv',
    label: 'SUV / Crossover',
    defaultFront: 35,
    defaultRear: 36,
    desc: '4-wheel + optional spare',
  },
  {
    type: 'truck',
    label: 'Pickup / Tow Rig',
    defaultFront: 40,
    defaultRear: 48,
    desc: 'Split front/rear load rating',
  },
  {
    type: 'motorcycle',
    label: 'Motorcycle',
    defaultFront: 36,
    defaultRear: 42,
    desc: '2-wheel front & rear',
  },
];

const ACCENT_OPTIONS: { id: DynamicAccent; label: string; dot: string }[] = [
  { id: 'sky', label: 'Cobalt Sky', dot: '#3B82F6' },
  { id: 'sage', label: 'Sage Mint', dot: '#22C55E' },
  { id: 'amber', label: 'Amber Dusk', dot: '#F59E0B' },
  { id: 'violet', label: 'Iris Violet', dot: '#8B5CF6' },
];

export const SettingsView: React.FC<SettingsViewProps> = ({
  config,
  updateConfig,
  onResetConfig,
}) => {
  const handleSelectVehicleType = (preset: (typeof VEHICLE_PRESETS)[number]) => {
    updateConfig({
      vehicleType: preset.type,
      frontTargetPsi: preset.defaultFront,
      rearTargetPsi: preset.defaultRear,
      includeSpare: preset.type === 'motorcycle' ? false : config.includeSpare,
    });
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4 px-1">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-950 dark:text-white">
            Vehicle Settings
          </h1>
          <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
            Configure door-jamb placard pressures, thresholds, Cielo theme, and Material 3 Expressive dynamic color.
          </p>
        </div>

        <button
          type="button"
          onClick={onResetConfig}
          className="inline-flex items-center gap-2 px-4 py-2.5 min-h-[44px] rounded-full text-xs font-semibold bg-white dark:bg-[#131720] border border-slate-200/80 dark:border-white/[0.08] text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-[#1C2230] transition-colors whitespace-nowrap shrink-0 self-start sm:self-auto"
        >
          <RotateCcw className="w-3.5 h-3.5" />
          <span>Reset Defaults</span>
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
        <div className="lg:col-span-6 space-y-5">
          <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-5">
            <h2 className="text-base font-bold text-slate-950 dark:text-white">
              Vehicle Profile
            </h2>

            <label className="block">
              <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                Vehicle Name
              </span>
              <input
                type="text"
                value={config.vehicleName}
                onChange={(e) => updateConfig({ vehicleName: e.target.value })}
                className="mt-1.5 w-full px-4 py-3 min-h-[48px] rounded-[20px] bg-[#F3F6FA] dark:bg-[#1B202C] text-sm font-medium text-slate-950 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
            </label>

            <div className="space-y-2.5">
              <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                Chassis Layout
              </span>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                {VEHICLE_PRESETS.map((preset) => {
                  const active = config.vehicleType === preset.type;
                  return (
                    <button
                      key={preset.type}
                      type="button"
                      onClick={() => handleSelectVehicleType(preset)}
                      className={`p-4 rounded-[22px] text-left transition-all active:scale-95 ${
                        active
                          ? 'cielo-btn-primary shadow-sm'
                          : 'bg-[#F3F6FA] dark:bg-[#1B202C] hover:bg-slate-200/70 dark:hover:bg-[#232A3A]'
                      }`}
                    >
                      <div className="text-sm font-bold">{preset.label}</div>
                      <div
                        className={`mt-0.5 text-xs ${
                          active ? 'opacity-85' : 'text-slate-500 dark:text-slate-400'
                        }`}
                      >
                        {preset.desc}
                      </div>
                    </button>
                  );
                })}
              </div>
            </div>

            {config.vehicleType !== 'motorcycle' && (
              <div className="flex items-center justify-between pt-3 border-t border-slate-100 dark:border-white/[0.06]">
                <div>
                  <div className="text-sm font-semibold text-slate-900 dark:text-white">
                    Monitor 5th Spare Tire
                  </div>
                  <div className="text-xs text-slate-500 dark:text-slate-400">
                    Adds rear spare wheel slot to cluster and pairing
                  </div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={config.includeSpare}
                  onClick={() => updateConfig({ includeSpare: !config.includeSpare })}
                  className={`relative w-13 h-7 rounded-full transition-colors shrink-0 ${
                    config.includeSpare
                      ? 'cielo-btn-primary'
                      : 'bg-slate-300 dark:bg-slate-700'
                  }`}
                >
                  <span
                    className={`block w-5 h-5 rounded-full bg-white shadow-sm transition-transform ${
                      config.includeSpare ? 'translate-x-7' : 'translate-x-1'
                    }`}
                  />
                </button>
              </div>
            )}
          </section>

          <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-5">
            <h2 className="text-base font-bold text-slate-950 dark:text-white">
              Cielo Appearance, Units & Audio
            </h2>

            {/* Material 3 Expressive Dynamic Color */}
            <div className="space-y-2">
              <div className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                Dynamic Color Palette
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                {ACCENT_OPTIONS.map((opt) => {
                  const active = config.accentTheme === opt.id;
                  return (
                    <button
                      key={opt.id}
                      type="button"
                      onClick={() => updateConfig({ accentTheme: opt.id })}
                      className={`py-2.5 px-3 rounded-[18px] flex items-center justify-center gap-2 text-xs font-semibold transition-all active:scale-95 ${
                        active
                          ? 'cielo-tint-bg cielo-accent-ring'
                          : 'bg-[#F3F6FA] dark:bg-[#1B202C] text-slate-700 dark:text-slate-300'
                      }`}
                    >
                      <span
                        className="w-3.5 h-3.5 rounded-full shrink-0"
                        style={{ backgroundColor: opt.dot }}
                      />
                      <span className="truncate">{opt.label.split(' ')[0]}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <div className="text-xs font-semibold text-slate-500 dark:text-slate-400 mb-2">
                  Pressure Unit
                </div>
                <div className="grid grid-cols-3 p-1 rounded-full bg-[#F3F6FA] dark:bg-[#1B202C]">
                  {(['PSI', 'BAR', 'kPa'] as PressureUnit[]).map((u) => (
                    <button
                      key={u}
                      type="button"
                      onClick={() => updateConfig({ pressureUnit: u })}
                      className={`py-2 rounded-full text-xs font-mono font-semibold transition-colors ${
                        config.pressureUnit === u
                          ? 'cielo-btn-primary'
                          : 'text-slate-600 dark:text-slate-400'
                      }`}
                    >
                      {u}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <div className="text-xs font-semibold text-slate-500 dark:text-slate-400 mb-2">
                  Temperature Unit
                </div>
                <div className="grid grid-cols-2 p-1 rounded-full bg-[#F3F6FA] dark:bg-[#1B202C]">
                  {(['F', 'C'] as TemperatureUnit[]).map((u) => (
                    <button
                      key={u}
                      type="button"
                      onClick={() => updateConfig({ temperatureUnit: u })}
                      className={`py-2 rounded-full text-xs font-mono font-semibold transition-colors ${
                        config.temperatureUnit === u
                          ? 'cielo-btn-primary'
                          : 'text-slate-600 dark:text-slate-400'
                      }`}
                    >
                      °{u}
                    </button>
                  ))}
                </div>
              </div>
            </div>

            <div>
              <div className="text-xs font-semibold text-slate-500 dark:text-slate-400 mb-2">
                Cielo Theme Mode
              </div>
              <div className="grid grid-cols-2 gap-2.5">
                <button
                  type="button"
                  onClick={() => updateConfig({ autoTheme: 'dark' })}
                  className={`flex items-center justify-center gap-2 py-3 min-h-[46px] rounded-[20px] text-xs font-semibold transition-all active:scale-95 ${
                    config.autoTheme === 'dark'
                      ? 'cielo-btn-primary'
                      : 'bg-[#F3F6FA] dark:bg-[#1B202C] text-slate-700 dark:text-slate-300'
                  }`}
                >
                  <Moon className="w-4 h-4" />
                  <span>Cielo Dark</span>
                </button>
                <button
                  type="button"
                  onClick={() => updateConfig({ autoTheme: 'light' })}
                  className={`flex items-center justify-center gap-2 py-3 min-h-[46px] rounded-[20px] text-xs font-semibold transition-all active:scale-95 ${
                    config.autoTheme === 'light'
                      ? 'cielo-btn-primary'
                      : 'bg-[#F3F6FA] dark:bg-[#1B202C] text-slate-700 dark:text-slate-300'
                  }`}
                >
                  <Sun className="w-4 h-4" />
                  <span>Cielo Light</span>
                </button>
              </div>
            </div>

            <div className="pt-3 border-t border-slate-100 dark:border-white/[0.06] space-y-3">
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-sm font-semibold text-slate-900 dark:text-white">
                    Cabin Warning Chimes
                  </div>
                  <div className="text-xs text-slate-500 dark:text-slate-400">
                    Synthesized automotive tones on pressure or heat alerts
                  </div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={config.audibleAlerts}
                  onClick={() => updateConfig({ audibleAlerts: !config.audibleAlerts })}
                  className={`relative w-13 h-7 rounded-full transition-colors shrink-0 ${
                    config.audibleAlerts
                      ? 'cielo-btn-primary'
                      : 'bg-slate-300 dark:bg-slate-700'
                  }`}
                >
                  <span
                    className={`block w-5 h-5 rounded-full bg-white shadow-sm transition-transform ${
                      config.audibleAlerts ? 'translate-x-7' : 'translate-x-1'
                    }`}
                  />
                </button>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => audioAlertService.playWarningChime(true)}
                  className="inline-flex items-center gap-1.5 px-4 py-2 min-h-[40px] rounded-full text-xs font-semibold bg-[#F3F6FA] dark:bg-[#1B202C] text-slate-700 dark:text-slate-200 hover:bg-amber-500/15 hover:text-amber-600 dark:hover:text-amber-400 transition-colors"
                >
                  <Volume2 className="w-3.5 h-3.5 text-amber-500" />
                  <span>Test Warning</span>
                </button>
                <button
                  type="button"
                  onClick={() => audioAlertService.playCriticalChime(true)}
                  className="inline-flex items-center gap-1.5 px-4 py-2 min-h-[40px] rounded-full text-xs font-semibold bg-[#F3F6FA] dark:bg-[#1B202C] text-slate-700 dark:text-slate-200 hover:bg-rose-500/15 hover:text-rose-500 transition-colors"
                >
                  <Volume2 className="w-3.5 h-3.5 text-rose-500" />
                  <span>Test Critical</span>
                </button>
              </div>
            </div>
          </section>
        </div>

        <div className="lg:col-span-6 space-y-5">
          <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-6">
            <div>
              <h2 className="text-base font-bold text-slate-950 dark:text-white">
                Target Pressures & Limits
              </h2>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                Match the cold inflation values on your driver-side door jamb placard.
              </p>
            </div>

            <div className="space-y-2.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-700 dark:text-slate-300">
                  Front Target Pressure
                </span>
                <span className="font-mono font-bold tabular-nums text-slate-950 dark:text-white">
                  {formatPressureValue(config.frontTargetPsi, config.pressureUnit)}{' '}
                  {config.pressureUnit}
                </span>
              </div>
              <input
                type="range"
                min={24}
                max={80}
                step={1}
                value={config.frontTargetPsi}
                onChange={(e) => updateConfig({ frontTargetPsi: Number(e.target.value) })}
                className="w-full"
              />
            </div>

            <div className="space-y-2.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-700 dark:text-slate-300">
                  Rear Target Pressure
                </span>
                <span className="font-mono font-bold tabular-nums text-slate-950 dark:text-white">
                  {formatPressureValue(config.rearTargetPsi, config.pressureUnit)}{' '}
                  {config.pressureUnit}
                </span>
              </div>
              <input
                type="range"
                min={24}
                max={80}
                step={1}
                value={config.rearTargetPsi}
                onChange={(e) => updateConfig({ rearTargetPsi: Number(e.target.value) })}
                className="w-full"
              />
            </div>

            <div className="space-y-2.5 pt-3 border-t border-slate-100 dark:border-white/[0.06]">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-700 dark:text-slate-300">
                  Low Pressure Warning Drop
                </span>
                <span className="font-mono font-bold tabular-nums text-amber-600 dark:text-amber-400">
                  -{formatPressureValue(config.lowPressureOffsetPsi, config.pressureUnit)}{' '}
                  {config.pressureUnit}
                </span>
              </div>
              <input
                type="range"
                min={2}
                max={12}
                step={1}
                value={config.lowPressureOffsetPsi}
                onChange={(e) =>
                  updateConfig({
                    lowPressureOffsetPsi: Number(e.target.value),
                    criticalLowOffsetPsi: Math.max(
                      Number(e.target.value) + 2,
                      config.criticalLowOffsetPsi
                    ),
                  })
                }
                className="w-full"
              />
            </div>

            <div className="space-y-2.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-700 dark:text-slate-300">
                  Over-Inflation Margin
                </span>
                <span className="font-mono font-bold tabular-nums text-amber-600 dark:text-amber-400">
                  +{formatPressureValue(config.highPressureOffsetPsi, config.pressureUnit)}{' '}
                  {config.pressureUnit}
                </span>
              </div>
              <input
                type="range"
                min={4}
                max={18}
                step={1}
                value={config.highPressureOffsetPsi}
                onChange={(e) =>
                  updateConfig({ highPressureOffsetPsi: Number(e.target.value) })
                }
                className="w-full"
              />
            </div>

            <div className="space-y-2.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-700 dark:text-slate-300">
                  High Tire Temperature Alert
                </span>
                <span className="font-mono font-bold tabular-nums text-rose-600 dark:text-rose-400">
                  {formatTemperature(config.highTempLimitC, config.temperatureUnit)}
                </span>
              </div>
              <input
                type="range"
                min={50}
                max={90}
                step={1}
                value={config.highTempLimitC}
                onChange={(e) => updateConfig({ highTempLimitC: Number(e.target.value) })}
                className="w-full"
              />
            </div>

            <div className="space-y-2.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-700 dark:text-slate-300">
                  Rapid Leak Trigger Rate
                </span>
                <span className="font-mono font-bold tabular-nums text-rose-600 dark:text-rose-400">
                  {formatPressureValue(config.rapidLeakThresholdPsiPerMin, config.pressureUnit)}{' '}
                  {config.pressureUnit}/min
                </span>
              </div>
              <input
                type="range"
                min={0.5}
                max={5}
                step={0.5}
                value={config.rapidLeakThresholdPsiPerMin}
                onChange={(e) =>
                  updateConfig({ rapidLeakThresholdPsiPerMin: Number(e.target.value) })
                }
                className="w-full"
              />
            </div>
          </section>

          <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-2.5">
            <h2 className="text-base font-bold text-slate-950 dark:text-white">
              Compatible BLE Hardware
            </h2>
            <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
              Supports BLE 4.0/5.0 valve-cap and internal TPMS sensors broadcasting standard 18-byte frames (Sysgration, iTPMS, Jansite, Deelife, Steelmate) or Environmental Sensing GATT services (0xFBB0, 0xFFE0, 0x181A).
            </p>
          </section>
        </div>
      </div>
    </div>
  );
};
