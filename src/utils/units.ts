import {
  PressureUnit,
  TemperatureUnit,
  TireAlertStatus,
  TireTelemetry,
  VehicleConfig,
  WheelPosition,
} from '../types/tpms';

const PSI_TO_BAR = 0.0689476;
const PSI_TO_KPA = 6.89476;

export function convertPressure(psi: number, unit: PressureUnit): number {
  switch (unit) {
    case 'BAR':
      return psi * PSI_TO_BAR;
    case 'kPa':
      return psi * PSI_TO_KPA;
    case 'PSI':
    default:
      return psi;
  }
}

export function formatPressureValue(psi: number, unit: PressureUnit): string {
  const value = convertPressure(psi, unit);
  switch (unit) {
    case 'BAR':
      return value.toFixed(2);
    case 'kPa':
      return Math.round(value).toString();
    case 'PSI':
    default:
      return value.toFixed(1);
  }
}

export function formatPressureDelta(deltaPsi: number, unit: PressureUnit): string {
  const val = convertPressure(deltaPsi, unit);
  const sign = val >= 0 ? '+' : '';
  switch (unit) {
    case 'BAR':
      return `${sign}${val.toFixed(2)} BAR`;
    case 'kPa':
      return `${sign}${Math.round(val)} kPa`;
    case 'PSI':
    default:
      return `${sign}${val.toFixed(1)} PSI`;
  }
}

export function convertTemperature(celsius: number, unit: TemperatureUnit): number {
  if (unit === 'F') {
    return (celsius * 9) / 5 + 32;
  }
  return celsius;
}

export function formatTemperature(celsius: number, unit: TemperatureUnit): string {
  const val = convertTemperature(celsius, unit);
  return `${Math.round(val)}°${unit}`;
}

export function getTargetPressurePsi(
  position: WheelPosition,
  config: VehicleConfig
): number {
  if (position === 'FL' || position === 'FR') {
    return config.frontTargetPsi;
  }
  if (position === 'SPARE') {
    return config.spareTargetPsi;
  }
  return config.rearTargetPsi;
}

export function getActiveWheelPositions(config: VehicleConfig): WheelPosition[] {
  if (config.vehicleType === 'motorcycle') {
    return ['FL', 'RL']; // Front & Rear
  }
  if (config.includeSpare) {
    return ['FL', 'FR', 'RL', 'RR', 'SPARE'];
  }
  return ['FL', 'FR', 'RL', 'RR'];
}

export function getWheelLabel(
  position: WheelPosition,
  vehicleType: VehicleConfig['vehicleType']
): { short: string; full: string } {
  if (vehicleType === 'motorcycle') {
    if (position === 'FL') return { short: 'FRONT', full: 'Front Wheel' };
    if (position === 'RL') return { short: 'REAR', full: 'Rear Wheel' };
  }
  switch (position) {
    case 'FL':
      return { short: 'FL', full: 'Front Left' };
    case 'FR':
      return { short: 'FR', full: 'Front Right' };
    case 'RL':
      return { short: 'RL', full: 'Rear Left' };
    case 'RR':
      return { short: 'RR', full: 'Rear Right' };
    case 'SPARE':
      return { short: 'SPARE', full: 'Spare Tire' };
  }
}

export function evaluateTireStatus(
  tire: TireTelemetry,
  config: VehicleConfig,
  nowMs: number = Date.now()
): TireAlertStatus {
  const staleMs = 20_000;
  if (!tire.connected || nowMs - tire.lastUpdated > staleMs) {
    return {
      severity: 'offline',
      code: 'SIGNAL_LOST',
      label: 'Signal Lost',
      detail: 'No Bluetooth telemetry received recently',
    };
  }

  const target = getTargetPressurePsi(tire.position, config);
  const criticalLow = Math.max(10, target - config.criticalLowOffsetPsi);
  const warningLow = Math.max(14, target - config.lowPressureOffsetPsi);
  const warningHigh = target + config.highPressureOffsetPsi;

  if (
    tire.rapidLeakFlag ||
    tire.pressureRatePsiPerMin <= -config.rapidLeakThresholdPsiPerMin
  ) {
    return {
      severity: 'critical',
      code: 'RAPID_LEAK',
      label: 'Rapid Leak',
      detail: `Losing ${formatPressureValue(Math.abs(tire.pressureRatePsiPerMin), config.pressureUnit)} ${config.pressureUnit}/min`,
    };
  }

  if (tire.pressurePsi <= criticalLow) {
    return {
      severity: 'critical',
      code: 'CRITICAL_LOW',
      label: 'Critical Low',
      detail: `${formatPressureDelta(tire.pressurePsi - target, config.pressureUnit)} below target`,
    };
  }

  if (tire.temperatureC >= config.highTempLimitC) {
    return {
      severity: 'critical',
      code: 'HIGH_TEMP',
      label: 'High Temp',
      detail: `Over ${formatTemperature(config.highTempLimitC, config.temperatureUnit)} threshold`,
    };
  }

  if (tire.pressurePsi <= warningLow) {
    return {
      severity: 'warning',
      code: 'LOW_PRESSURE',
      label: 'Low Pressure',
      detail: `${formatPressureDelta(tire.pressurePsi - target, config.pressureUnit)} below target`,
    };
  }

  if (tire.pressurePsi >= warningHigh) {
    return {
      severity: 'warning',
      code: 'HIGH_PRESSURE',
      label: 'High Pressure',
      detail: `${formatPressureDelta(tire.pressurePsi - target, config.pressureUnit)} above target`,
    };
  }

  if (tire.batteryPercent <= config.lowBatteryPercent) {
    return {
      severity: 'warning',
      code: 'LOW_BATTERY',
      label: 'Low Battery',
      detail: `Sensor cell at ${tire.batteryPercent}% (${tire.batteryVoltage.toFixed(2)}V)`,
    };
  }

  return {
    severity: 'nominal',
    code: 'NOMINAL',
    label: 'Nominal',
    detail: `Target ${formatPressureValue(target, config.pressureUnit)} ${config.pressureUnit}`,
  };
}

export function formatSignalQuality(rssi: number): string {
  if (rssi >= -62) return 'Strong';
  if (rssi >= -75) return 'Good';
  if (rssi >= -86) return 'Fair';
  return 'Weak';
}

export function formatTimeAgo(timestamp: number, now: number = Date.now()): string {
  const diffSec = Math.max(0, Math.floor((now - timestamp) / 1000));
  if (diffSec < 3) return 'Just now';
  if (diffSec < 60) return `${diffSec}s ago`;
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;
  return `${Math.floor(diffMin / 60)}h ago`;
}
