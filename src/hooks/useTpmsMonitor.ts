import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { audioAlertService } from '../services/audioAlertService';
import {
  BleConnectionResult,
  buildSampleTpmsHexFrame,
  checkWebBluetoothSupport,
  pairRealBleTpmsDevice,
} from '../services/bleTpmsService';
import {
  AlertLogEntry,
  DecodedTpmsPacket,
  DiscoveredBleSensor,
  SimulationScenario,
  TelemetryPoint,
  TireAlertStatus,
  TireTelemetry,
  VehicleConfig,
  WheelPosition,
} from '../types/tpms';
import {
  evaluateTireStatus,
  formatPressureValue,
  formatTemperature,
  getActiveWheelPositions,
  getTargetPressurePsi,
  getWheelLabel,
} from '../utils/units';

const CONFIG_STORAGE_KEY = 'treadlink_tpms_config_v1';
const SENSORS_STORAGE_KEY = 'treadlink_tpms_sensors_v1';
const ALERTS_STORAGE_KEY = 'treadlink_tpms_alerts_v1';

export const DEFAULT_VEHICLE_CONFIG: VehicleConfig = {
  vehicleName: '2025 Daily Driver',
  vehicleType: 'suv',
  includeSpare: false,
  frontTargetPsi: 35,
  rearTargetPsi: 36,
  spareTargetPsi: 42,
  lowPressureOffsetPsi: 5,
  criticalLowOffsetPsi: 9,
  highPressureOffsetPsi: 8,
  highTempLimitC: 68,
  rapidLeakThresholdPsiPerMin: 1.5,
  lowBatteryPercent: 20,
  pressureUnit: 'PSI',
  temperatureUnit: 'F',
  audibleAlerts: true,
  autoTheme: 'dark',
  accentTheme: 'sky',
  floatingPanelsOpen: true,
  androidAutoMode: false,
};

const DEFAULT_SENSOR_BINDINGS: Record<WheelPosition, { sensorId: string; deviceName: string }> = {
  FL: { sensorId: '80:EA:CA:10:4B:11', deviceName: 'TPMS-FL-104B' },
  FR: { sensorId: '80:EA:CA:10:4B:12', deviceName: 'TPMS-FR-104B' },
  RL: { sensorId: '80:EA:CA:10:4B:13', deviceName: 'TPMS-RL-104B' },
  RR: { sensorId: '80:EA:CA:10:4B:14', deviceName: 'TPMS-RR-104B' },
  SPARE: { sensorId: '80:EA:CA:10:4B:15', deviceName: 'TPMS-SP-104B' },
};

function loadSavedConfig(): VehicleConfig {
  try {
    const raw = localStorage.getItem(CONFIG_STORAGE_KEY);
    if (!raw) return DEFAULT_VEHICLE_CONFIG;
    return { ...DEFAULT_VEHICLE_CONFIG, ...JSON.parse(raw) };
  } catch {
    return DEFAULT_VEHICLE_CONFIG;
  }
}

function loadSavedBindings(): Record<WheelPosition, { sensorId: string; deviceName: string }> {
  try {
    const raw = localStorage.getItem(SENSORS_STORAGE_KEY);
    if (!raw) return DEFAULT_SENSOR_BINDINGS;
    return { ...DEFAULT_SENSOR_BINDINGS, ...JSON.parse(raw) };
  } catch {
    return DEFAULT_SENSOR_BINDINGS;
  }
}

function loadSavedAlerts(): AlertLogEntry[] {
  try {
    const raw = localStorage.getItem(ALERTS_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.slice(0, 60) : [];
  } catch {
    return [];
  }
}

function createInitialTires(
  config: VehicleConfig,
  bindings: Record<WheelPosition, { sensorId: string; deviceName: string }>
): Record<WheelPosition, TireTelemetry> {
  const now = Date.now();
  return {
    FL: {
      position: 'FL',
      sensorId: bindings.FL.sensorId,
      deviceName: bindings.FL.deviceName,
      connected: true,
      source: 'simulation',
      pressurePsi: Number((config.frontTargetPsi + 0.4).toFixed(1)),
      temperatureC: 31.2,
      batteryPercent: 94,
      batteryVoltage: 3.06,
      rssi: -61,
      pressureRatePsiPerMin: 0,
      rapidLeakFlag: false,
      lastUpdated: now,
      packetCount: 18,
    },
    FR: {
      position: 'FR',
      sensorId: bindings.FR.sensorId,
      deviceName: bindings.FR.deviceName,
      connected: true,
      source: 'simulation',
      pressurePsi: Number((config.frontTargetPsi + 0.2).toFixed(1)),
      temperatureC: 30.8,
      batteryPercent: 91,
      batteryVoltage: 3.04,
      rssi: -64,
      pressureRatePsiPerMin: 0,
      rapidLeakFlag: false,
      lastUpdated: now,
      packetCount: 18,
    },
    RL: {
      position: 'RL',
      sensorId: bindings.RL.sensorId,
      deviceName: bindings.RL.deviceName,
      connected: true,
      source: 'simulation',
      pressurePsi: Number((config.rearTargetPsi - 0.1).toFixed(1)),
      temperatureC: 29.4,
      batteryPercent: 88,
      batteryVoltage: 3.01,
      rssi: -71,
      pressureRatePsiPerMin: 0,
      rapidLeakFlag: false,
      lastUpdated: now,
      packetCount: 18,
    },
    RR: {
      position: 'RR',
      sensorId: bindings.RR.sensorId,
      deviceName: bindings.RR.deviceName,
      connected: true,
      source: 'simulation',
      pressurePsi: Number((config.rearTargetPsi + 0.1).toFixed(1)),
      temperatureC: 29.7,
      batteryPercent: 86,
      batteryVoltage: 3.0,
      rssi: -73,
      pressureRatePsiPerMin: 0,
      rapidLeakFlag: false,
      lastUpdated: now,
      packetCount: 18,
    },
    SPARE: {
      position: 'SPARE',
      sensorId: bindings.SPARE.sensorId,
      deviceName: bindings.SPARE.deviceName,
      connected: true,
      source: 'simulation',
      pressurePsi: Number((config.spareTargetPsi - 0.3).toFixed(1)),
      temperatureC: 23.5,
      batteryPercent: 98,
      batteryVoltage: 3.09,
      rssi: -78,
      pressureRatePsiPerMin: 0,
      rapidLeakFlag: false,
      lastUpdated: now,
      packetCount: 12,
    },
  };
}

function createInitialHistory(
  tires: Record<WheelPosition, TireTelemetry>
): TelemetryPoint[] {
  const now = Date.now();
  const points: TelemetryPoint[] = [];
  for (let i = 24; i >= 0; i--) {
    const t = now - i * 4000;
    const warmUpFactor = (24 - i) / 24;
    points.push({
      timestamp: t,
      pressuresPsi: {
        FL: Number((tires.FL.pressurePsi - (1 - warmUpFactor) * 0.9).toFixed(1)),
        FR: Number((tires.FR.pressurePsi - (1 - warmUpFactor) * 0.8).toFixed(1)),
        RL: Number((tires.RL.pressurePsi - (1 - warmUpFactor) * 0.7).toFixed(1)),
        RR: Number((tires.RR.pressurePsi - (1 - warmUpFactor) * 0.7).toFixed(1)),
        SPARE: tires.SPARE.pressurePsi,
      },
      temperaturesC: {
        FL: Number((tires.FL.temperatureC - (1 - warmUpFactor) * 5.2).toFixed(1)),
        FR: Number((tires.FR.temperatureC - (1 - warmUpFactor) * 4.8).toFixed(1)),
        RL: Number((tires.RL.temperatureC - (1 - warmUpFactor) * 4.1).toFixed(1)),
        RR: Number((tires.RR.temperatureC - (1 - warmUpFactor) * 4.3).toFixed(1)),
        SPARE: tires.SPARE.temperatureC,
      },
    });
  }
  return points;
}

export function useTpmsMonitor() {
  const [config, setConfig] = useState<VehicleConfig>(() => loadSavedConfig());
  const [bindings, setBindings] = useState(() => loadSavedBindings());
  const [tires, setTires] = useState<Record<WheelPosition, TireTelemetry>>(() =>
    createInitialTires(loadSavedConfig(), loadSavedBindings())
  );
  const [history, setHistory] = useState<TelemetryPoint[]>(() =>
    createInitialHistory(createInitialTires(loadSavedConfig(), loadSavedBindings()))
  );
  const [alerts, setAlerts] = useState<AlertLogEntry[]>(() => loadSavedAlerts());

  const [simulationRunning, setSimulationRunning] = useState(true);
  const [scenario, setScenario] = useState<SimulationScenario>('highway');
  const [speedMph, setSpeedMph] = useState(64);
  const [tripStartMs] = useState(() => Date.now());
  const [nowTick, setNowTick] = useState(() => Date.now());

  const [bleError, setBleError] = useState<string | null>(null);
  const [bleConnecting, setBleConnecting] = useState(false);
  const [discoveredSensors, setDiscoveredSensors] = useState<DiscoveredBleSensor[]>(() => {
    const initialBindings = loadSavedBindings();
    const initialConfig = loadSavedConfig();
    const now = Date.now();
    return (['FL', 'FR', 'RL', 'RR', 'SPARE'] as WheelPosition[]).map((pos, idx) => ({
      id: initialBindings[pos].sensorId,
      name: initialBindings[pos].deviceName,
      macHint: initialBindings[pos].sensorId,
      rssi: -61 - idx * 4,
      pairedPosition: pos,
      connected: true,
      lastSeen: now,
      rawHexSample: buildSampleTpmsHexFrame({
        sensorMac: initialBindings[pos].sensorId,
        pressurePsi: getTargetPressurePsi(pos, initialConfig),
        temperatureC: 30 - idx,
        batteryPercent: 94 - idx * 2,
        rapidLeak: false,
      }),
    }));
  });

  const bleConnectionsRef = useRef<Partial<Record<WheelPosition, BleConnectionResult>>>({});
  const lastAlertCodeByWheelRef = useRef<Partial<Record<WheelPosition, TireAlertStatus['code']>>>({});
  const [silencedAlertSignature, setSilencedAlertSignature] = useState<string | null>(null);

  const webBluetoothSupport = useMemo(() => checkWebBluetoothSupport(), []);

  // Sync theme class & Cielo dynamic color accent on documentElement
  useEffect(() => {
    const root = document.documentElement;
    if (config.autoTheme === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
    root.setAttribute('data-accent', config.accentTheme || 'sky');
  }, [config.autoTheme, config.accentTheme]);

  // Persist config, sensor bindings, and alert history
  useEffect(() => {
    try {
      localStorage.setItem(CONFIG_STORAGE_KEY, JSON.stringify(config));
    } catch {
      // ignore storage quota errors
    }
  }, [config]);

  useEffect(() => {
    try {
      localStorage.setItem(SENSORS_STORAGE_KEY, JSON.stringify(bindings));
    } catch {
      // ignore
    }
  }, [bindings]);

  useEffect(() => {
    try {
      localStorage.setItem(ALERTS_STORAGE_KEY, JSON.stringify(alerts.slice(0, 60)));
    } catch {
      // ignore
    }
  }, [alerts]);

  const updateConfig = useCallback((patch: Partial<VehicleConfig>) => {
    setConfig((prev) => ({ ...prev, ...patch }));
  }, []);

  const resetConfig = useCallback(() => {
    setConfig(DEFAULT_VEHICLE_CONFIG);
  }, []);

  // Apply an incoming BLE or decoded packet to a specific wheel position
  const applyDecodedPacketToWheel = useCallback(
    (position: WheelPosition, packet: DecodedTpmsPacket, source: 'ble' | 'simulation' = 'ble') => {
      const now = Date.now();
      setTires((prev) => {
        const current = prev[position];
        const dtMin = Math.max(0.05, (now - current.lastUpdated) / 60_000);
        const rawRate = (packet.pressurePsi - current.pressurePsi) / dtMin;
        const smoothedRate =
          current.packetCount > 0 ? current.pressureRatePsiPerMin * 0.5 + rawRate * 0.5 : 0;

        const updated: TireTelemetry = {
          ...current,
          sensorId: packet.sensorId || current.sensorId,
          connected: true,
          source,
          pressurePsi: packet.pressurePsi,
          temperatureC: packet.temperatureC,
          batteryPercent: packet.batteryPercent,
          batteryVoltage: packet.batteryVoltage,
          rapidLeakFlag: packet.rapidLeak,
          pressureRatePsiPerMin: Number(smoothedRate.toFixed(2)),
          lastUpdated: now,
          packetCount: current.packetCount + 1,
        };
        return { ...prev, [position]: updated };
      });

      setDiscoveredSensors((prev) => {
        const exists = prev.some((s) => s.pairedPosition === position);
        if (!exists) {
          return [
            {
              id: packet.sensorId,
              name: `BLE-${position}`,
              macHint: packet.sensorId,
              rssi: -62,
              pairedPosition: position,
              connected: true,
              lastSeen: now,
              rawHexSample: packet.rawHex,
            },
            ...prev,
          ];
        }
        return prev.map((s) =>
          s.pairedPosition === position
            ? {
                ...s,
                id: packet.sensorId || s.id,
                macHint: packet.sensorId || s.macHint,
                connected: true,
                lastSeen: now,
                rawHexSample: packet.rawHex,
              }
            : s
        );
      });
    },
    []
  );

  // Trigger genuine Web Bluetooth scan and pair to wheel slot
  const connectRealBleSensor = useCallback(
    async (targetPosition: WheelPosition) => {
      setBleError(null);
      setBleConnecting(true);
      try {
        // Disconnect prior live handle for this wheel if present
        bleConnectionsRef.current[targetPosition]?.disconnect();

        const connection = await pairRealBleTpmsDevice(
          (packet) => {
            applyDecodedPacketToWheel(targetPosition, packet, 'ble');
          },
          () => {
            setTires((prev) => ({
              ...prev,
              [targetPosition]: {
                ...prev[targetPosition],
                connected: false,
              },
            }));
          }
        );

        bleConnectionsRef.current[targetPosition] = connection;
        audioAlertService.playConnectTone();

        setBindings((prev) => ({
          ...prev,
          [targetPosition]: {
            sensorId: connection.deviceId,
            deviceName: connection.deviceName,
          },
        }));

        setTires((prev) => ({
          ...prev,
          [targetPosition]: {
            ...prev[targetPosition],
            sensorId: connection.deviceId,
            deviceName: connection.deviceName,
            connected: true,
            source: 'ble',
            lastUpdated: Date.now(),
          },
        }));

        setDiscoveredSensors((prev) => {
          const withoutDup = prev.filter((s) => s.pairedPosition !== targetPosition);
          return [
            {
              id: connection.deviceId,
              name: connection.deviceName,
              macHint: connection.deviceId,
              rssi: -58,
              pairedPosition: targetPosition,
              connected: true,
              lastSeen: Date.now(),
            },
            ...withoutDup,
          ];
        });
      } catch (err) {
        const message =
          err instanceof Error
            ? err.message
            : 'Bluetooth pairing cancelled or unavailable.';
        // Don't treat user pressing Cancel in Chrome chooser as an error banner if silent
        if (!message.toLowerCase().includes('cancel')) {
          setBleError(message);
        }
      } finally {
        setBleConnecting(false);
      }
    },
    [applyDecodedPacketToWheel]
  );

  const disconnectBleWheel = useCallback((position: WheelPosition) => {
    bleConnectionsRef.current[position]?.disconnect();
    delete bleConnectionsRef.current[position];
    setTires((prev) => ({
      ...prev,
      [position]: {
        ...prev[position],
        source: 'simulation',
        connected: false,
      },
    }));
  }, []);

  // Reassign / manually edit a wheel's Sensor ID
  const updateWheelSensorId = useCallback(
    (position: WheelPosition, sensorId: string, deviceName?: string) => {
      const cleanId = sensorId.trim().toUpperCase();
      if (!cleanId) return;
      setBindings((prev) => ({
        ...prev,
        [position]: {
          sensorId: cleanId,
          deviceName: deviceName?.trim() || prev[position].deviceName,
        },
      }));
      setTires((prev) => ({
        ...prev,
        [position]: {
          ...prev[position],
          sensorId: cleanId,
          deviceName: deviceName?.trim() || prev[position].deviceName,
          connected: true,
          lastUpdated: Date.now(),
        },
      }));
      setDiscoveredSensors((prev) =>
        prev.map((s) =>
          s.pairedPosition === position
            ? {
                ...s,
                id: cleanId,
                macHint: cleanId,
                name: deviceName?.trim() || s.name,
              }
            : s
        )
      );
    },
    []
  );

  // Swap two wheels (for Tire Rotation!)
  const swapWheelSensors = useCallback((posA: WheelPosition, posB: WheelPosition) => {
    if (posA === posB) return;
    setBindings((prev) => ({
      ...prev,
      [posA]: prev[posB],
      [posB]: prev[posA],
    }));
    setTires((prev) => {
      const a = prev[posA];
      const b = prev[posB];
      return {
        ...prev,
        [posA]: { ...b, position: posA },
        [posB]: { ...a, position: posB },
      };
    });
    setDiscoveredSensors((prev) =>
      prev.map((s) => {
        if (s.pairedPosition === posA) return { ...s, pairedPosition: posB };
        if (s.pairedPosition === posB) return { ...s, pairedPosition: posA };
        return s;
      })
    );
  }, []);

  // Apply standard rotation preset
  const applyRotationPreset = useCallback(
    (preset: 'front_to_rear' | 'cross_front' | 'cross_rear' | 'x_pattern') => {
      setBindings((prev) => {
        if (preset === 'front_to_rear') {
          return { ...prev, FL: prev.RL, FR: prev.RR, RL: prev.FL, RR: prev.FR };
        }
        if (preset === 'cross_front') {
          // FWD / AWD rearward cross: fronts go straight back, rears cross to front
          return { ...prev, RL: prev.FL, RR: prev.FR, FL: prev.RR, FR: prev.RL };
        }
        if (preset === 'cross_rear') {
          // RWD forward cross: rears go straight forward, fronts cross to rear
          return { ...prev, FL: prev.RL, FR: prev.RR, RL: prev.FR, RR: prev.FL };
        }
        // X-pattern
        return { ...prev, FL: prev.RR, RR: prev.FL, FR: prev.RL, RL: prev.FR };
      });

      setTires((prev) => {
        if (preset === 'front_to_rear') {
          return {
            ...prev,
            FL: { ...prev.RL, position: 'FL' },
            FR: { ...prev.RR, position: 'FR' },
            RL: { ...prev.FL, position: 'RL' },
            RR: { ...prev.FR, position: 'RR' },
          };
        }
        if (preset === 'cross_front') {
          return {
            ...prev,
            RL: { ...prev.FL, position: 'RL' },
            RR: { ...prev.FR, position: 'RR' },
            FL: { ...prev.RR, position: 'FL' },
            FR: { ...prev.RL, position: 'FR' },
          };
        }
        if (preset === 'cross_rear') {
          return {
            ...prev,
            FL: { ...prev.RL, position: 'FL' },
            FR: { ...prev.RR, position: 'FR' },
            RL: { ...prev.FR, position: 'RL' },
            RR: { ...prev.FL, position: 'RR' },
          };
        }
        return {
          ...prev,
          FL: { ...prev.RR, position: 'FL' },
          RR: { ...prev.FL, position: 'RR' },
          FR: { ...prev.RL, position: 'FR' },
          RL: { ...prev.FR, position: 'RL' },
        };
      });
    },
    []
  );

  // Restore all simulated tires to healthy target pressures
  const restoreNominalPressures = useCallback(() => {
    setScenario('highway');
    setSilencedAlertSignature(null);
    const now = Date.now();
    setTires((prev) => {
      const next = { ...prev };
      (['FL', 'FR', 'RL', 'RR', 'SPARE'] as WheelPosition[]).forEach((pos) => {
        if (next[pos].source === 'ble') return;
        const target = getTargetPressurePsi(pos, config);
        next[pos] = {
          ...next[pos],
          connected: true,
          pressurePsi: Number((target + (pos === 'FL' ? 0.3 : 0.1)).toFixed(1)),
          temperatureC: pos === 'SPARE' ? 23.5 : 31.0,
          batteryPercent: 92,
          batteryVoltage: 3.05,
          pressureRatePsiPerMin: 0,
          rapidLeakFlag: false,
          lastUpdated: now,
        };
      });
      return next;
    });
  }, [config]);

  // Apply scenario immediately so user feels responsive feedback
  const selectScenario = useCallback(
    (nextScenario: SimulationScenario) => {
      setScenario(nextScenario);
      setSilencedAlertSignature(null);
      setSimulationRunning(true);
      const now = Date.now();

      setTires((prev) => {
        const next = { ...prev };
        (['FL', 'FR', 'RL', 'RR', 'SPARE'] as WheelPosition[]).forEach((pos) => {
          if (next[pos].source === 'ble') return;
          const target = getTargetPressurePsi(pos, config);
          next[pos] = {
            ...next[pos],
            connected: true,
            pressureRatePsiPerMin: 0,
            rapidLeakFlag: false,
            lastUpdated: now,
          };

          if (nextScenario === 'highway') {
            next[pos].pressurePsi = Number((target + 0.5).toFixed(1));
            next[pos].temperatureC = pos === 'SPARE' ? 24 : 33.5;
            next[pos].batteryPercent = Math.max(84, next[pos].batteryPercent);
            next[pos].batteryVoltage = 3.04;
          } else if (nextScenario === 'city') {
            next[pos].pressurePsi = Number((target + 0.1).toFixed(1));
            next[pos].temperatureC = pos === 'SPARE' ? 23 : 28.5;
          } else if (nextScenario === 'cold_start') {
            next[pos].pressurePsi = Number((target - 2.4).toFixed(1));
            next[pos].temperatureC = 6.5;
          } else if (nextScenario === 'slow_leak_rl') {
            next[pos].pressurePsi =
              pos === 'RL' ? Number((target - 5.6).toFixed(1)) : Number((target + 0.2).toFixed(1));
            next[pos].pressureRatePsiPerMin = pos === 'RL' ? -0.6 : 0;
            next[pos].temperatureC = pos === 'RL' ? 39.2 : 30.5;
          } else if (nextScenario === 'rapid_puncture_fr') {
            next[pos].pressurePsi =
              pos === 'FR' ? Number((target - 8.4).toFixed(1)) : Number((target + 0.3).toFixed(1));
            next[pos].pressureRatePsiPerMin = pos === 'FR' ? -3.4 : 0;
            next[pos].rapidLeakFlag = pos === 'FR';
            next[pos].temperatureC = pos === 'FR' ? 46.8 : 31.2;
          } else if (nextScenario === 'brake_heat_fl') {
            next[pos].pressurePsi =
              pos === 'FL' ? Number((target + 6.4).toFixed(1)) : Number((target + 0.4).toFixed(1));
            next[pos].temperatureC = pos === 'FL' ? 72.4 : 34.0;
          } else if (nextScenario === 'low_battery_rr') {
            next[pos].pressurePsi = Number((target + 0.1).toFixed(1));
            next[pos].batteryPercent = pos === 'RR' ? 14 : 90;
            next[pos].batteryVoltage = pos === 'RR' ? 2.48 : 3.03;
          }
        });
        return next;
      });
    },
    [config]
  );

  // Real-time thermodynamic simulation tick
  useEffect(() => {
    const interval = setInterval(() => {
      const now = Date.now();
      setNowTick(now);

      if (!simulationRunning) return;

      // Update vehicle speed subtly by scenario
      setSpeedMph((prevSpeed) => {
        const targetSpeed =
          scenario === 'highway'
            ? 68
            : scenario === 'city'
              ? 32
              : scenario === 'cold_start'
                ? 18
                : scenario === 'rapid_puncture_fr'
                  ? 42
                  : 58;
        const jitter = (Math.random() - 0.5) * 2.2;
        return Math.max(0, Math.round(prevSpeed + (targetSpeed - prevSpeed) * 0.25 + jitter));
      });

      setTires((prev) => {
        const next = { ...prev };
        (['FL', 'FR', 'RL', 'RR', 'SPARE'] as WheelPosition[]).forEach((pos) => {
          const tire = prev[pos];
          // Never overwrite wheels actively receiving live physical BLE hardware telemetry
          if (tire.source === 'ble') return;

          const target = getTargetPressurePsi(pos, config);
          let pressure = tire.pressurePsi;
          let tempC = tire.temperatureC;
          let rate = 0;
          let rapidLeak = false;
          let batt = tire.batteryPercent;
          let volt = tire.batteryVoltage;

          const microNoiseP = (Math.random() - 0.5) * 0.12;
          const microNoiseT = (Math.random() - 0.5) * 0.35;

          if (scenario === 'highway') {
            const desiredTemp = pos === 'SPARE' ? 24 : pos === 'FL' || pos === 'FR' ? 35.5 : 32.5;
            tempC += (desiredTemp - tempC) * 0.08 + microNoiseT;
            const desiredP = target + (tempC - 22) * 0.06;
            pressure += (desiredP - pressure) * 0.12 + microNoiseP;
          } else if (scenario === 'city') {
            const desiredTemp = pos === 'SPARE' ? 23 : 29.0;
            tempC += (desiredTemp - tempC) * 0.08 + microNoiseT;
            pressure += (target - pressure) * 0.12 + microNoiseP;
          } else if (scenario === 'cold_start') {
            const desiredTemp = pos === 'SPARE' ? 6 : 10.5;
            tempC += (desiredTemp - tempC) * 0.06 + microNoiseT;
            const desiredP = target - 2.6 + (tempC - 6) * 0.08;
            pressure += (desiredP - pressure) * 0.1 + microNoiseP;
          } else if (scenario === 'slow_leak_rl') {
            if (pos === 'RL') {
              pressure = Math.max(18.0, pressure - 0.06 + microNoiseP * 0.4);
              tempC = Math.min(54, tempC + 0.12 + microNoiseT);
              rate = -0.75;
            } else {
              pressure += (target - pressure) * 0.08 + microNoiseP;
              tempC += (31.5 - tempC) * 0.08 + microNoiseT;
            }
          } else if (scenario === 'rapid_puncture_fr') {
            if (pos === 'FR') {
              pressure = Math.max(12.0, pressure - 0.24 + microNoiseP * 0.3);
              tempC = Math.min(62, tempC + 0.28 + microNoiseT);
              rate = -3.6;
              rapidLeak = true;
            } else {
              pressure += (target - pressure) * 0.08 + microNoiseP;
              tempC += (32.0 - tempC) * 0.08 + microNoiseT;
            }
          } else if (scenario === 'brake_heat_fl') {
            if (pos === 'FL') {
              tempC = Math.min(82, tempC + 0.35 + microNoiseT);
              const desiredP = target + (tempC - 22) * 0.14;
              pressure += (desiredP - pressure) * 0.15 + microNoiseP;
            } else {
              pressure += (target + 0.4 - pressure) * 0.08 + microNoiseP;
              tempC += (35.0 - tempC) * 0.08 + microNoiseT;
            }
          } else if (scenario === 'low_battery_rr') {
            if (pos === 'RR') {
              batt = 14;
              volt = 2.48;
            }
            pressure += (target - pressure) * 0.08 + microNoiseP;
            tempC += (30.5 - tempC) * 0.08 + microNoiseT;
          }

          const rssiJitter = Math.round((Math.random() - 0.5) * 4);
          const baseRssi = pos === 'FL' || pos === 'FR' ? -62 : -72;

          next[pos] = {
            ...tire,
            connected: true,
            pressurePsi: Number(Math.max(0, pressure).toFixed(1)),
            temperatureC: Number(tempC.toFixed(1)),
            batteryPercent: batt,
            batteryVoltage: volt,
            rssi: Math.min(-42, Math.max(-92, baseRssi + rssiJitter)),
            pressureRatePsiPerMin: Number(rate.toFixed(2)),
            rapidLeakFlag: rapidLeak,
            lastUpdated: now,
            packetCount: tire.packetCount + 1,
          };
        });
        return next;
      });
    }, 1500);

    return () => clearInterval(interval);
  }, [simulationRunning, scenario, config]);

  // Append time-series history point whenever tires update
  useEffect(() => {
    setHistory((prev) => {
      const last = prev[prev.length - 1];
      const now = Date.now();
      if (last && now - last.timestamp < 1400) return prev;
      const point: TelemetryPoint = {
        timestamp: now,
        pressuresPsi: {
          FL: tires.FL.pressurePsi,
          FR: tires.FR.pressurePsi,
          RL: tires.RL.pressurePsi,
          RR: tires.RR.pressurePsi,
          SPARE: tires.SPARE.pressurePsi,
        },
        temperaturesC: {
          FL: tires.FL.temperatureC,
          FR: tires.FR.temperatureC,
          RL: tires.RL.temperatureC,
          RR: tires.RR.temperatureC,
          SPARE: tires.SPARE.temperatureC,
        },
      };
      return [...prev.slice(-79), point];
    });
  }, [tires]);

  // Evaluate statuses for all active wheels
  const activePositions = useMemo(() => getActiveWheelPositions(config), [config]);

  const tireStatuses = useMemo(() => {
    const map = {} as Record<WheelPosition, TireAlertStatus>;
    (['FL', 'FR', 'RL', 'RR', 'SPARE'] as WheelPosition[]).forEach((pos) => {
      map[pos] = evaluateTireStatus(tires[pos], config, nowTick);
    });
    return map;
  }, [tires, config, nowTick]);

  // Active severe/warning list for banner & audible alarms
  const activeFaults = useMemo(() => {
    return activePositions
      .map((pos) => ({
        position: pos,
        tire: tires[pos],
        status: tireStatuses[pos],
      }))
      .filter((item) => item.status.severity !== 'nominal')
      .sort((a, b) => {
        const order = { critical: 0, offline: 1, warning: 2, nominal: 3 };
        return order[a.status.severity] - order[b.status.severity];
      });
  }, [activePositions, tires, tireStatuses]);

  const currentAlertSignature = useMemo(
    () => activeFaults.map((f) => `${f.position}:${f.status.code}`).join('|'),
    [activeFaults]
  );

  // Record newly triggered alerts into the log + trigger audio chimes
  useEffect(() => {
    const newEntries: AlertLogEntry[] = [];
    let shouldPlayCritical = false;
    let shouldPlayWarning = false;

    for (const pos of activePositions) {
      const status = tireStatuses[pos];
      const prevCode = lastAlertCodeByWheelRef.current[pos];

      if (status.severity !== 'nominal' && prevCode !== status.code) {
        const wheelLabel = getWheelLabel(pos, config.vehicleType).full;
        newEntries.push({
          id: `${Date.now()}-${pos}-${status.code}`,
          timestamp: Date.now(),
          position: pos,
          severity: status.severity,
          code: status.code,
          message: `${wheelLabel}: ${status.label} — ${formatPressureValue(tires[pos].pressurePsi, config.pressureUnit)} ${config.pressureUnit}, ${formatTemperature(tires[pos].temperatureC, config.temperatureUnit)}`,
          pressurePsi: tires[pos].pressurePsi,
          temperatureC: tires[pos].temperatureC,
          acknowledged: false,
        });
        if (status.severity === 'critical') shouldPlayCritical = true;
        else shouldPlayWarning = true;
      }
      lastAlertCodeByWheelRef.current[pos] = status.code;
    }

    if (newEntries.length > 0) {
      setAlerts((prev) => [...newEntries, ...prev].slice(0, 60));
      setSilencedAlertSignature(null);
    }

    if (
      config.audibleAlerts &&
      currentAlertSignature &&
      silencedAlertSignature !== currentAlertSignature
    ) {
      if (shouldPlayCritical) {
        audioAlertService.playCriticalChime();
      } else if (shouldPlayWarning) {
        audioAlertService.playWarningChime();
      }
    }
  }, [
    activePositions,
    tireStatuses,
    tires,
    config,
    currentAlertSignature,
    silencedAlertSignature,
  ]);

  const acknowledgeActiveAlerts = useCallback(() => {
    setSilencedAlertSignature(currentAlertSignature);
    setAlerts((prev) => prev.map((a) => ({ ...a, acknowledged: true })));
  }, [currentAlertSignature]);

  const clearAlertHistory = useCallback(() => {
    setAlerts([]);
  }, []);

  // Export CSV telemetry log
  const exportTelemetryCsv = useCallback(() => {
    const headers = [
      'Timestamp',
      ...activePositions.flatMap((pos) => [
        `${pos}_Pressure_${config.pressureUnit}`,
        `${pos}_Temp_${config.temperatureUnit}`,
      ]),
    ];

    const rows = history.map((pt) => {
      const timeStr = new Date(pt.timestamp).toISOString();
      const cells = activePositions.flatMap((pos) => [
        pt.pressuresPsi[pos] !== undefined
          ? formatPressureValue(pt.pressuresPsi[pos]!, config.pressureUnit)
          : '',
        pt.temperaturesC[pos] !== undefined
          ? formatTemperature(pt.temperaturesC[pos]!, config.temperatureUnit).replace(
              /°[FC]/,
              ''
            )
          : '',
      ]);
      return [timeStr, ...cells].join(',');
    });

    const csvContent = [headers.join(','), ...rows].join('\n');
    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `treadlink-tpms-${new Date().toISOString().slice(0, 10)}.csv`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  }, [activePositions, config.pressureUnit, config.temperatureUnit, history]);

  const connectedBleCount = useMemo(
    () =>
      activePositions.filter((pos) => tires[pos].source === 'ble' && tires[pos].connected)
        .length,
    [activePositions, tires]
  );

  return {
    config,
    updateConfig,
    resetConfig,
    tires,
    tireStatuses,
    activePositions,
    activeFaults,
    isBannerSilenced:
      Boolean(currentAlertSignature) && silencedAlertSignature === currentAlertSignature,
    acknowledgeActiveAlerts,
    history,
    alerts,
    clearAlertHistory,
    exportTelemetryCsv,
    simulationRunning,
    setSimulationRunning,
    scenario,
    selectScenario,
    restoreNominalPressures,
    speedMph,
    tripStartMs,
    nowTick,
    webBluetoothSupport,
    bleConnecting,
    bleError,
    setBleError,
    connectedBleCount,
    discoveredSensors,
    connectRealBleSensor,
    disconnectBleWheel,
    updateWheelSensorId,
    swapWheelSensors,
    applyRotationPreset,
    applyDecodedPacketToWheel,
  };
}
