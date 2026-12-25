import React, { useState } from 'react';
import {
  ArrowLeftRight,
  Bluetooth,
  BluetoothConnected,
  Check,
  Edit3,
  Radio,
  RefreshCw,
  Terminal,
  Unlink,
} from 'lucide-react';
import {
  buildSampleTpmsHexFrame,
  parseHexStringToBytes,
  parseTpmsRawBytes,
  WebBluetoothSupportInfo,
} from '../services/bleTpmsService';
import {
  DecodedTpmsPacket,
  TireTelemetry,
  VehicleConfig,
  WheelPosition,
} from '../types/tpms';
import {
  formatPressureValue,
  formatSignalQuality,
  formatTemperature,
  formatTimeAgo,
  getWheelLabel,
} from '../utils/units';

interface SensorsViewProps {
  config: VehicleConfig;
  tires: Record<WheelPosition, TireTelemetry>;
  activePositions: WheelPosition[];
  webBluetoothSupport: WebBluetoothSupportInfo;
  bleConnecting: boolean;
  bleError: string | null;
  onDismissBleError: () => void;
  onPairWheelBle: (pos: WheelPosition) => void;
  onDisconnectBle: (pos: WheelPosition) => void;
  onUpdateSensorId: (pos: WheelPosition, sensorId: string, deviceName?: string) => void;
  onSwapWheels: (a: WheelPosition, b: WheelPosition) => void;
  onApplyRotationPreset: (
    preset: 'front_to_rear' | 'cross_front' | 'cross_rear' | 'x_pattern'
  ) => void;
  onInjectDecodedPacket: (pos: WheelPosition, packet: DecodedTpmsPacket) => void;
  nowTick: number;
}

export const SensorsView: React.FC<SensorsViewProps> = ({
  config,
  tires,
  activePositions,
  webBluetoothSupport,
  bleConnecting,
  bleError,
  onDismissBleError,
  onPairWheelBle,
  onDisconnectBle,
  onUpdateSensorId,
  onSwapWheels,
  onApplyRotationPreset,
  onInjectDecodedPacket,
  nowTick,
}) => {
  const [editingWheel, setEditingWheel] = useState<WheelPosition | null>(null);
  const [draftSensorId, setDraftSensorId] = useState('');
  const [draftDeviceName, setDraftDeviceName] = useState('');

  const [swapOrigin, setSwapOrigin] = useState<WheelPosition | null>(null);
  const [rotationFeedback, setRotationFeedback] = useState<string | null>(null);

  const [packetTargetWheel, setPacketTargetWheel] = useState<WheelPosition>('FL');
  const [hexInput, setHexInput] = useState(() =>
    buildSampleTpmsHexFrame({
      sensorMac: '80:EA:CA:10:4B:11',
      pressurePsi: 35.4,
      temperatureC: 32.0,
      batteryPercent: 93,
      rapidLeak: false,
    })
  );
  const [injectSuccess, setInjectSuccess] = useState<string | null>(null);

  const decodedPreview = (() => {
    const bytes = parseHexStringToBytes(hexInput);
    if (!bytes) return null;
    return parseTpmsRawBytes(bytes, tires[packetTargetWheel].sensorId);
  })();

  const handleStartEdit = (pos: WheelPosition) => {
    setEditingWheel(pos);
    setDraftSensorId(tires[pos].sensorId);
    setDraftDeviceName(tires[pos].deviceName);
  };

  const handleSaveEdit = (pos: WheelPosition) => {
    if (draftSensorId.trim()) {
      onUpdateSensorId(pos, draftSensorId, draftDeviceName);
    }
    setEditingWheel(null);
  };

  const handleWheelTapForSwap = (pos: WheelPosition) => {
    if (!swapOrigin) {
      setSwapOrigin(pos);
      setRotationFeedback(null);
      return;
    }
    if (swapOrigin === pos) {
      setSwapOrigin(null);
      return;
    }
    onSwapWheels(swapOrigin, pos);
    const labelA = getWheelLabel(swapOrigin, config.vehicleType).short;
    const labelB = getWheelLabel(pos, config.vehicleType).short;
    setRotationFeedback(`Swapped ${labelA} and ${labelB} sensor bindings.`);
    setSwapOrigin(null);
  };

  const handlePresetRotate = (
    preset: 'front_to_rear' | 'cross_front' | 'cross_rear' | 'x_pattern',
    name: string
  ) => {
    onApplyRotationPreset(preset);
    setSwapOrigin(null);
    setRotationFeedback(`Applied ${name} rotation to all 4 sensor IDs.`);
  };

  const handleLoadSampleFrame = (kind: 'normal' | 'leak' | 'overheat') => {
    const mac = tires[packetTargetWheel].sensorId;
    if (kind === 'normal') {
      setHexInput(
        buildSampleTpmsHexFrame({
          sensorMac: mac,
          pressurePsi: 35.4,
          temperatureC: 31.5,
          batteryPercent: 94,
          rapidLeak: false,
        })
      );
    } else if (kind === 'leak') {
      setHexInput(
        buildSampleTpmsHexFrame({
          sensorMac: mac,
          pressurePsi: 24.8,
          temperatureC: 44.2,
          batteryPercent: 86,
          rapidLeak: true,
        })
      );
    } else {
      setHexInput(
        buildSampleTpmsHexFrame({
          sensorMac: mac,
          pressurePsi: 41.6,
          temperatureC: 73.5,
          batteryPercent: 88,
          rapidLeak: false,
        })
      );
    }
    setInjectSuccess(null);
  };

  const handleInjectFrame = () => {
    if (!decodedPreview) return;
    onInjectDecodedPacket(packetTargetWheel, decodedPreview);
    setInjectSuccess(
      `Applied ${formatPressureValue(decodedPreview.pressurePsi, config.pressureUnit)} ${config.pressureUnit} frame to ${getWheelLabel(packetTargetWheel, config.vehicleType).full}.`
    );
  };

  return (
    <div className="space-y-6">
      {/* One UI Header */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3 px-1">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-950 dark:text-white">
            Bluetooth Sensors
          </h1>
          <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
            Pair BLE valve transmitters, swap IDs after tire rotation, or test raw 18-byte frames.
          </p>
        </div>

        <span className="text-xs font-mono text-slate-500 dark:text-slate-400">
          {webBluetoothSupport.supported
            ? 'Web Bluetooth ready'
            : 'Web Bluetooth unavailable'}
        </span>
      </div>

      {!webBluetoothSupport.supported && (
        <div className="rounded-[24px] bg-amber-500/12 dark:bg-amber-500/15 p-4 text-sm text-amber-900 dark:text-amber-200">
          {webBluetoothSupport.reason}
        </div>
      )}

      {bleError && (
        <div className="rounded-[24px] bg-rose-500/12 dark:bg-rose-500/15 p-4 flex items-center justify-between gap-4 text-sm text-rose-900 dark:text-rose-200">
          <span>{bleError}</span>
          <button
            type="button"
            onClick={onDismissBleError}
            className="px-4 py-2 rounded-full text-xs font-semibold bg-black/10 dark:bg-white/10 hover:bg-black/15 dark:hover:bg-white/20 whitespace-nowrap"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Wheel Transmitter Cards */}
      <section className="rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-4">
        <h2 className="text-base font-bold text-slate-950 dark:text-white">
          Paired Transmitters
        </h2>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {activePositions.map((pos) => {
            const tire = tires[pos];
            const label = getWheelLabel(pos, config.vehicleType);
            const isEditing = editingWheel === pos;
            const isLiveBle = tire.source === 'ble' && tire.connected;

            return (
              <div
                key={pos}
                className="rounded-[22px] bg-[#F5F7FA] dark:bg-[#1B1F28] p-4 sm:p-5 space-y-4"
              >
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="text-base font-bold text-slate-950 dark:text-white">
                        {label.full}
                      </span>
                      <span className="text-xs font-mono text-slate-400">
                        {label.short}
                      </span>
                    </div>
                    <div className="mt-0.5 text-xs font-mono text-slate-500 dark:text-slate-400">
                      {tire.deviceName} · {isLiveBle ? 'Live BLE' : 'Simulated'}
                    </div>
                  </div>

                  <div className="flex items-center gap-1.5 text-xs font-mono tabular-nums text-slate-600 dark:text-slate-300">
                    {isLiveBle ? (
                      <BluetoothConnected className="w-4 h-4 text-blue-500" />
                    ) : (
                      <Radio className="w-4 h-4 text-slate-400" />
                    )}
                    <span>{tire.rssi} dBm</span>
                  </div>
                </div>

                {isEditing ? (
                  <div className="space-y-3 pt-3 border-t border-slate-200/80 dark:border-white/[0.06]">
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                      <label className="block">
                        <span className="text-xs text-slate-500 dark:text-slate-400">
                          Sensor MAC / ID
                        </span>
                        <input
                          type="text"
                          value={draftSensorId}
                          onChange={(e) => setDraftSensorId(e.target.value)}
                          className="mt-1 w-full px-3.5 py-2.5 rounded-2xl bg-white dark:bg-[#12151C] font-mono text-xs text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500"
                        />
                      </label>
                      <label className="block">
                        <span className="text-xs text-slate-500 dark:text-slate-400">
                          Label
                        </span>
                        <input
                          type="text"
                          value={draftDeviceName}
                          onChange={(e) => setDraftDeviceName(e.target.value)}
                          className="mt-1 w-full px-3.5 py-2.5 rounded-2xl bg-white dark:bg-[#12151C] text-xs text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500"
                        />
                      </label>
                    </div>
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => handleSaveEdit(pos)}
                        className="cielo-btn-primary inline-flex items-center gap-1.5 px-4 py-2 min-h-[40px] rounded-full text-xs font-semibold transition-colors"
                      >
                        <Check className="w-3.5 h-3.5" />
                        <span>Save</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => setEditingWheel(null)}
                        className="px-4 py-2 min-h-[40px] rounded-full text-xs font-medium text-slate-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-white/10 transition-colors"
                      >
                        Cancel
                      </button>
                    </div>
                  </div>
                ) : (
                  <div className="flex flex-wrap items-center justify-between gap-3 pt-3 border-t border-slate-200/80 dark:border-white/[0.06]">
                    <div className="space-y-0.5 text-xs font-mono tabular-nums text-slate-500 dark:text-slate-400">
                      <div className="text-slate-900 dark:text-slate-200 font-semibold">
                        {tire.sensorId}
                      </div>
                      <div>
                        {formatPressureValue(tire.pressurePsi, config.pressureUnit)}{' '}
                        {config.pressureUnit} ·{' '}
                        {formatTemperature(tire.temperatureC, config.temperatureUnit)} ·{' '}
                        {formatSignalQuality(tire.rssi)} · {formatTimeAgo(tire.lastUpdated, nowTick)}
                      </div>
                    </div>

                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => handleStartEdit(pos)}
                        className="inline-flex items-center gap-1.5 px-3.5 py-2 min-h-[40px] rounded-full text-xs font-medium bg-white dark:bg-[#252B37] text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-[#2E3545] transition-colors whitespace-nowrap"
                      >
                        <Edit3 className="w-3.5 h-3.5" />
                        <span>Edit</span>
                      </button>

                      {isLiveBle ? (
                        <button
                          type="button"
                          onClick={() => onDisconnectBle(pos)}
                          className="inline-flex items-center gap-1.5 px-3.5 py-2 min-h-[40px] rounded-full text-xs font-semibold bg-rose-500/15 text-rose-600 dark:text-rose-400 hover:bg-rose-500/25 transition-colors whitespace-nowrap"
                        >
                          <Unlink className="w-3.5 h-3.5" />
                          <span>Unlink</span>
                        </button>
                      ) : (
                        <button
                          type="button"
                          disabled={bleConnecting}
                          onClick={() => onPairWheelBle(pos)}
                          className="cielo-btn-primary inline-flex items-center gap-1.5 px-4 py-2 min-h-[40px] rounded-full text-xs font-semibold transition-colors active:scale-95 whitespace-nowrap disabled:opacity-50"
                        >
                          <Bluetooth className="w-3.5 h-3.5" />
                          <span>Pair BLE</span>
                        </button>
                      )}
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </section>

      {/* Split Bottom Cards: Rotation Relearn + BLE Packet Decoder */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
        <section className="lg:col-span-5 rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-5">
          <div>
            <h2 className="text-base font-bold text-slate-950 dark:text-white flex items-center gap-2">
              <RefreshCw className="w-4 h-4 cielo-accent-text" />
              <span>Tire Rotation Relearn</span>
            </h2>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Tap two wheels to swap sensor IDs immediately, or choose a standard rotation pattern.
            </p>
          </div>

          <div className="grid grid-cols-2 gap-3">
            {activePositions.map((pos) => {
              const label = getWheelLabel(pos, config.vehicleType);
              const isOrigin = swapOrigin === pos;
              return (
                <button
                  key={pos}
                  type="button"
                  onClick={() => handleWheelTapForSwap(pos)}
                  className={`p-4 min-h-[72px] rounded-[20px] text-left transition-all active:scale-95 ${
                    isOrigin
                      ? 'cielo-btn-primary'
                      : 'bg-[#F5F7FA] dark:bg-[#1B1F28] hover:bg-[#EAEFF6] dark:hover:bg-[#232936]'
                  }`}
                >
                  <div className="flex items-center justify-between">
                    <span
                      className={`text-xs font-bold ${
                        isOrigin ? 'text-white' : 'text-slate-900 dark:text-white'
                      }`}
                    >
                      {label.full}
                    </span>
                    <ArrowLeftRight
                      className={`w-3.5 h-3.5 ${isOrigin ? 'text-white/80' : 'text-slate-400'}`}
                    />
                  </div>
                  <div
                    className={`mt-1.5 font-mono text-[11px] truncate ${
                      isOrigin ? 'text-blue-100' : 'text-slate-500 dark:text-slate-400'
                    }`}
                  >
                    {tires[pos].sensorId}
                  </div>
                </button>
              );
            })}
          </div>

          {config.vehicleType !== 'motorcycle' && (
            <div className="pt-2 space-y-2.5">
              <div className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                Rotation Presets
              </div>
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => handlePresetRotate('front_to_rear', 'Front-to-Rear')}
                  className="px-3 py-2.5 min-h-[44px] rounded-[16px] text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-200 hover:bg-blue-500/15 hover:text-blue-600 dark:hover:text-blue-400 transition-colors"
                >
                  Front-to-Rear
                </button>
                <button
                  type="button"
                  onClick={() => handlePresetRotate('cross_front', 'Rearward Cross')}
                  className="px-3 py-2.5 min-h-[44px] rounded-[16px] text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-200 hover:bg-blue-500/15 hover:text-blue-600 dark:hover:text-blue-400 transition-colors"
                >
                  Rearward Cross
                </button>
                <button
                  type="button"
                  onClick={() => handlePresetRotate('cross_rear', 'Forward Cross')}
                  className="px-3 py-2.5 min-h-[44px] rounded-[16px] text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-200 hover:bg-blue-500/15 hover:text-blue-600 dark:hover:text-blue-400 transition-colors"
                >
                  Forward Cross
                </button>
                <button
                  type="button"
                  onClick={() => handlePresetRotate('x_pattern', 'X-Pattern')}
                  className="px-3 py-2.5 min-h-[44px] rounded-[16px] text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-200 hover:bg-blue-500/15 hover:text-blue-600 dark:hover:text-blue-400 transition-colors"
                >
                  X-Pattern
                </button>
              </div>
            </div>
          )}

          {rotationFeedback && (
            <p className="text-xs font-semibold text-emerald-600 dark:text-emerald-400">
              {rotationFeedback}
            </p>
          )}
        </section>

        <section className="lg:col-span-7 rounded-[30px] bg-white dark:bg-[#131720] border border-slate-200/70 dark:border-white/[0.07] p-5 sm:p-6 space-y-5">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h2 className="text-base font-bold text-slate-950 dark:text-white flex items-center gap-2">
                <Terminal className="w-4 h-4 cielo-accent-text" />
                <span>BLE Frame Decoder</span>
              </h2>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                Decode and inject standard 18-byte BLE TPMS manufacturer payloads.
              </p>
            </div>

            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => handleLoadSampleFrame('normal')}
                className="px-3 py-1.5 rounded-full text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-300 hover:bg-blue-500/15 hover:text-blue-600 dark:hover:text-blue-400 transition-colors"
              >
                Nominal
              </button>
              <button
                type="button"
                onClick={() => handleLoadSampleFrame('leak')}
                className="px-3 py-1.5 rounded-full text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-300 hover:bg-rose-500/15 hover:text-rose-500 transition-colors"
              >
                Leak
              </button>
              <button
                type="button"
                onClick={() => handleLoadSampleFrame('overheat')}
                className="px-3 py-1.5 rounded-full text-xs font-semibold bg-[#F5F7FA] dark:bg-[#1B1F28] text-slate-700 dark:text-slate-300 hover:bg-amber-500/15 hover:text-amber-500 transition-colors"
              >
                Overheat
              </button>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-[150px_1fr] gap-3">
            <label className="block">
              <span className="text-xs text-slate-500 dark:text-slate-400">Target Wheel</span>
              <select
                value={packetTargetWheel}
                onChange={(e) => setPacketTargetWheel(e.target.value as WheelPosition)}
                className="mt-1 w-full px-3.5 py-2.5 min-h-[46px] rounded-[18px] bg-[#F5F7FA] dark:bg-[#1B1F28] text-xs font-semibold text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500"
              >
                {activePositions.map((pos) => (
                  <option key={pos} value={pos}>
                    {getWheelLabel(pos, config.vehicleType).full}
                  </option>
                ))}
              </select>
            </label>

            <label className="block">
              <span className="text-xs text-slate-500 dark:text-slate-400">
                Raw BLE Payload (Hex Bytes)
              </span>
              <input
                type="text"
                value={hexInput}
                onChange={(e) => {
                  setHexInput(e.target.value);
                  setInjectSuccess(null);
                }}
                spellCheck={false}
                className="mt-1 w-full px-3.5 py-2.5 min-h-[46px] rounded-[18px] bg-[#F5F7FA] dark:bg-[#1B1F28] font-mono text-xs text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
            </label>
          </div>

          {decodedPreview ? (
            <div className="rounded-[22px] bg-[#F5F7FA] dark:bg-[#1B1F28] p-4 sm:p-5 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs font-mono text-slate-500 dark:text-slate-400">
                <span>{decodedPreview.protocol}</span>
                <span>MAC {decodedPreview.sensorId}</span>
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 font-mono tabular-nums">
                <div>
                  <div className="text-[11px] text-slate-500 dark:text-slate-400">Pressure</div>
                  <div className="text-sm font-bold text-slate-950 dark:text-white">
                    {formatPressureValue(decodedPreview.pressurePsi, config.pressureUnit)}{' '}
                    {config.pressureUnit}
                  </div>
                </div>
                <div>
                  <div className="text-[11px] text-slate-500 dark:text-slate-400">Temperature</div>
                  <div className="text-sm font-bold text-slate-950 dark:text-white">
                    {formatTemperature(decodedPreview.temperatureC, config.temperatureUnit)}
                  </div>
                </div>
                <div>
                  <div className="text-[11px] text-slate-500 dark:text-slate-400">Battery</div>
                  <div className="text-sm font-bold text-slate-950 dark:text-white">
                    {decodedPreview.batteryPercent}% ({decodedPreview.batteryVoltage}V)
                  </div>
                </div>
                <div>
                  <div className="text-[11px] text-slate-500 dark:text-slate-400">Leak Flag</div>
                  <div
                    className={`text-sm font-bold ${
                      decodedPreview.rapidLeak
                        ? 'text-rose-600 dark:text-rose-400'
                        : 'text-emerald-600 dark:text-emerald-400'
                    }`}
                  >
                    {decodedPreview.rapidLeak ? 'ALARM' : 'Clear'}
                  </div>
                </div>
              </div>

              <div className="flex flex-wrap items-center justify-between gap-3 pt-3 border-t border-slate-200/80 dark:border-white/[0.06]">
                <span className="text-xs text-slate-500 dark:text-slate-400">
                  {injectSuccess || 'Send decoded packet to live cluster'}
                </span>
                <button
                  type="button"
                  onClick={handleInjectFrame}
                  className="cielo-btn-primary px-4 py-2.5 min-h-[42px] rounded-full text-xs font-semibold transition-colors active:scale-95 whitespace-nowrap"
                >
                  Apply to {getWheelLabel(packetTargetWheel, config.vehicleType).short}
                </button>
              </div>
            </div>
          ) : (
            <div className="rounded-[18px] bg-rose-500/10 p-3.5 text-xs text-rose-600 dark:text-rose-400">
              Enter at least 6 hex bytes (12 hex characters) to decode a BLE TPMS frame.
            </div>
          )}
        </section>
      </div>
    </div>
  );
};
