export type WheelPosition = 'FL' | 'FR' | 'RL' | 'RR' | 'SPARE';

export type PressureUnit = 'PSI' | 'BAR' | 'kPa';
export type TemperatureUnit = 'F' | 'C';
export type VehicleType = 'sedan' | 'suv' | 'truck' | 'motorcycle';
export type ThemeMode = 'dark' | 'light';
export type DynamicAccent = 'sky' | 'sage' | 'amber' | 'violet';
export type AppTab = 'monitor' | 'sensors' | 'history' | 'settings';
export type DataSourceMode = 'ble' | 'simulation';

export type TireAlertSeverity = 'nominal' | 'warning' | 'critical' | 'offline';

export interface TireAlertStatus {
  severity: TireAlertSeverity;
  code:
    | 'NOMINAL'
    | 'LOW_PRESSURE'
    | 'CRITICAL_LOW'
    | 'HIGH_PRESSURE'
    | 'HIGH_TEMP'
    | 'RAPID_LEAK'
    | 'LOW_BATTERY'
    | 'SIGNAL_LOST';
  label: string;
  detail: string;
}

export interface TireTelemetry {
  position: WheelPosition;
  sensorId: string;
  deviceName: string;
  connected: boolean;
  source: DataSourceMode;
  pressurePsi: number; // Always stored canonically in PSI
  temperatureC: number; // Always stored canonically in Celsius
  batteryPercent: number;
  batteryVoltage: number;
  rssi: number; // dBm
  pressureRatePsiPerMin: number; // negative = leaking
  rapidLeakFlag: boolean;
  lastUpdated: number; // epoch ms
  packetCount: number;
}

export interface TelemetryPoint {
  timestamp: number;
  pressuresPsi: Partial<Record<WheelPosition, number>>;
  temperaturesC: Partial<Record<WheelPosition, number>>;
}

export interface AlertLogEntry {
  id: string;
  timestamp: number;
  position: WheelPosition;
  severity: Exclude<TireAlertSeverity, 'nominal'>;
  code: TireAlertStatus['code'];
  message: string;
  pressurePsi: number;
  temperatureC: number;
  acknowledged: boolean;
}

export interface VehicleConfig {
  vehicleName: string;
  vehicleType: VehicleType;
  includeSpare: boolean;
  frontTargetPsi: number;
  rearTargetPsi: number;
  spareTargetPsi: number;
  lowPressureOffsetPsi: number; // e.g., 5 PSI below target triggers warning
  criticalLowOffsetPsi: number; // e.g., 9 PSI below target triggers critical
  highPressureOffsetPsi: number; // e.g., 8 PSI above target triggers warning
  highTempLimitC: number; // e.g., 68 C (154 F)
  rapidLeakThresholdPsiPerMin: number; // e.g., 1.5 PSI/min
  lowBatteryPercent: number; // e.g., 20%
  pressureUnit: PressureUnit;
  temperatureUnit: TemperatureUnit;
  audibleAlerts: boolean;
  autoTheme: ThemeMode;
  accentTheme: DynamicAccent;
  floatingPanelsOpen: boolean;
  androidAutoMode: boolean;
}

export interface DiscoveredBleSensor {
  id: string;
  name: string;
  macHint: string;
  rssi: number;
  pairedPosition: WheelPosition | null;
  connected: boolean;
  lastSeen: number;
  rawHexSample?: string;
}

export interface DecodedTpmsPacket {
  sensorId: string;
  pressurePsi: number;
  pressureKpa: number;
  temperatureC: number;
  batteryPercent: number;
  batteryVoltage: number;
  rapidLeak: boolean;
  protocol: string;
  rawHex: string;
}

export type SimulationScenario =
  | 'highway'
  | 'city'
  | 'cold_start'
  | 'slow_leak_rl'
  | 'rapid_puncture_fr'
  | 'brake_heat_fl'
  | 'low_battery_rr';
