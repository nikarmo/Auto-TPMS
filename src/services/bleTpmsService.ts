import { DecodedTpmsPacket } from '../types/tpms';

/**
 * Standard BLE TPMS UUIDs commonly used by aftermarket Bluetooth TPMS sensors
 * (iTPMS, Jansite, Deelife, Steelmate, TomTom-compatible BLE valve sensors)
 */
export const TPMS_SERVICE_UUIDS = [
  0xfbb0, // Common BLE TPMS telemetry service
  0xffe0, // HM-10 / transparent serial BLE TPMS bridge
  0x181a, // Bluetooth SIG Environmental Sensing Service
  0x180f, // Bluetooth SIG Battery Service
  '0000fbb0-0000-1000-8000-00805f9b34fb',
  '0000ffe0-0000-1000-8000-00805f9b34fb',
];

export const TPMS_CHARACTERISTIC_UUIDS = [
  0xfbb1,
  0xffe1,
  0x2a6d, // Pressure characteristic (Environmental Sensing)
  0x2a6e, // Temperature characteristic
  0x2a19, // Battery level
];

export interface WebBluetoothSupportInfo {
  supported: boolean;
  reason?: string;
}

export function checkWebBluetoothSupport(): WebBluetoothSupportInfo {
  if (typeof navigator === 'undefined') {
    return { supported: false, reason: 'Navigator unavailable' };
  }
  if (!('bluetooth' in navigator)) {
    return {
      supported: false,
      reason:
        'Web Bluetooth requires Chrome, Edge, or Android WebView over HTTPS. Simulated Drive mode remains fully operational.',
    };
  }
  return { supported: true };
}

/**
 * Parses standard 18-byte BLE TPMS Manufacturer Data / GATT payload frames
 * Format (common BLE TPMS protocol: Sysgration / iTPMS / Jansite / TomTom):
 *   Bytes 0..1  : Manufacturer / Protocol Header (e.g. 0x00 0x01 or 0x01 0x00)
 *   Bytes 2..7  : 6-byte Sensor Address / ID (e.g. 80:EA:CA:10:4B:12)
 *   Bytes 8..11 : Pressure (int32 LE) in Pascals (Pa) or 0.001 bar (divide by 1000 for kPa)
 *   Bytes 12..15: Temperature (int32 LE) in 0.01 °C
 *   Byte  16    : Battery percentage (0–100)
 *   Byte  17    : Alarm flag (bit 0 = rapid leak / anomaly)
 *
 * Also supports compact 8-byte GATT notification frames:
 *   Bytes 0..1  : Pressure in 0.1 kPa (uint16 BE)
 *   Bytes 2..3  : Temperature in 0.1 °C (int16 BE)
 *   Byte  4     : Battery % (0-100)
 *   Byte  5     : Flags (bit 0 = rapid leak)
 */
export function parseTpmsRawBytes(
  bytes: Uint8Array,
  fallbackSensorId = 'BLE-TPMS'
): DecodedTpmsPacket | null {
  if (bytes.length < 6) {
    return null;
  }

  const rawHex = Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, '0').toUpperCase())
    .join(' ');

  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);

  // Protocol A: 18-byte Standard BLE TPMS Advertisement / Manufacturer frame
  if (bytes.length >= 18) {
    const macBytes = Array.from(bytes.slice(2, 8)).map((b) =>
      b.toString(16).padStart(2, '0').toUpperCase()
    );
    const sensorId = macBytes.join(':');
    const pressurePa = view.getInt32(8, true);
    const tempCentideg = view.getInt32(12, true);
    const batteryPercent = Math.min(100, Math.max(0, bytes[16]));
    const alarmFlag = bytes[17];

    // Convert Pa -> kPa -> PSI (gauge pressure if > 100000 Pa absolute or direct gauge Pa)
    const pressureKpa =
      pressurePa > 100_000 ? pressurePa / 1000 : Math.max(0, pressurePa / 1000);
    const pressurePsi = pressureKpa / 6.89476;
    const temperatureC = tempCentideg / 100;
    const batteryVoltage = 2.4 + (batteryPercent / 100) * 0.7;

    return {
      sensorId,
      pressurePsi: Number(pressurePsi.toFixed(1)),
      pressureKpa: Number(pressureKpa.toFixed(1)),
      temperatureC: Number(temperatureC.toFixed(1)),
      batteryPercent,
      batteryVoltage: Number(batteryVoltage.toFixed(2)),
      rapidLeak: (alarmFlag & 0x01) !== 0,
      protocol: 'BLE-TPMS 18-Byte Frame',
      rawHex,
    };
  }

  // Protocol B: Compact 6-to-12 byte GATT characteristic notification
  const pressureTenthKpa = view.getUint16(0, false);
  const tempTenthC = view.getInt16(2, false);
  const batteryPercent = Math.min(100, Math.max(0, bytes[4]));
  const flags = bytes[5];

  const pressureKpa = pressureTenthKpa / 10;
  const pressurePsi = pressureKpa / 6.89476;
  const temperatureC = tempTenthC / 10;
  const batteryVoltage = 2.4 + (batteryPercent / 100) * 0.7;

  return {
    sensorId: fallbackSensorId,
    pressurePsi: Number(pressurePsi.toFixed(1)),
    pressureKpa: Number(pressureKpa.toFixed(1)),
    temperatureC: Number(temperatureC.toFixed(1)),
    batteryPercent,
    batteryVoltage: Number(batteryVoltage.toFixed(2)),
    rapidLeak: (flags & 0x01) !== 0,
    protocol: 'BLE-TPMS Compact GATT',
    rawHex,
  };
}

export function parseHexStringToBytes(hexInput: string): Uint8Array | null {
  const cleaned = hexInput.replace(/[^0-9a-fA-F]/g, '');
  if (cleaned.length < 12 || cleaned.length % 2 !== 0) {
    return null;
  }
  const bytes = new Uint8Array(cleaned.length / 2);
  for (let i = 0; i < bytes.length; i++) {
    bytes[i] = parseInt(cleaned.slice(i * 2, i * 2 + 2), 16);
  }
  return bytes;
}

export function buildSampleTpmsHexFrame(params: {
  sensorMac: string;
  pressurePsi: number;
  temperatureC: number;
  batteryPercent: number;
  rapidLeak: boolean;
}): string {
  const buffer = new ArrayBuffer(18);
  const bytes = new Uint8Array(buffer);
  const view = new DataView(buffer);

  bytes[0] = 0x00;
  bytes[1] = 0x01;

  const macParts = params.sensorMac
    .split(':')
    .map((p) => parseInt(p, 16) || 0)
    .slice(0, 6);
  for (let i = 0; i < 6; i++) {
    bytes[2 + i] = macParts[i] ?? 0x10 + i;
  }

  const pressurePa = Math.round(params.pressurePsi * 6894.76);
  const tempCentideg = Math.round(params.temperatureC * 100);

  view.setInt32(8, pressurePa, true);
  view.setInt32(12, tempCentideg, true);
  bytes[16] = Math.min(100, Math.max(0, Math.round(params.batteryPercent)));
  bytes[17] = params.rapidLeak ? 0x01 : 0x00;

  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, '0').toUpperCase())
    .join(' ');
}

interface BleNavigator extends Navigator {
  bluetooth?: {
    requestDevice: (options: Record<string, unknown>) => Promise<BleDevice>;
  };
}

interface BleDevice {
  id: string;
  name?: string;
  gatt?: {
    connected: boolean;
    connect: () => Promise<BleGattServer>;
    disconnect: () => void;
  };
  addEventListener: (event: string, listener: () => void) => void;
}

interface BleGattServer {
  connected: boolean;
  getPrimaryServices: () => Promise<BleGattService[]>;
  getPrimaryService: (uuid: string | number) => Promise<BleGattService>;
}

interface BleGattService {
  uuid: string;
  getCharacteristics: () => Promise<BleGattCharacteristic[]>;
}

interface BleGattCharacteristic {
  uuid: string;
  properties: {
    notify?: boolean;
    indicate?: boolean;
    read?: boolean;
  };
  value?: DataView;
  startNotifications: () => Promise<BleGattCharacteristic>;
  readValue: () => Promise<DataView>;
  addEventListener: (
    event: string,
    listener: (e: { target: BleGattCharacteristic }) => void
  ) => void;
}

export interface BleConnectionResult {
  deviceId: string;
  deviceName: string;
  disconnect: () => void;
}

/**
 * Initiates a genuine Web Bluetooth pairing session with a nearby BLE TPMS sensor
 * or BLE-to-TPMS gateway receiver and subscribes to telemetry notifications.
 */
export async function pairRealBleTpmsDevice(
  onTelemetry: (packet: DecodedTpmsPacket) => void,
  onDisconnect: () => void
): Promise<BleConnectionResult> {
  const nav = navigator as BleNavigator;
  if (!nav.bluetooth) {
    throw new Error(
      'Web Bluetooth is not available in this browser context. Open in Chrome/Edge over HTTPS or use Simulated Drive mode.'
    );
  }

  const device = await nav.bluetooth.requestDevice({
    acceptAllDevices: true,
    optionalServices: TPMS_SERVICE_UUIDS,
  });

  const deviceName = device.name || `BLE TPMS ${device.id.slice(0, 6).toUpperCase()}`;

  device.addEventListener('gattserverdisconnected', () => {
    onDisconnect();
  });

  if (device.gatt) {
    const server = await device.gatt.connect();
    try {
      const services = await server.getPrimaryServices();
      for (const service of services) {
        const characteristics = await service.getCharacteristics();
        for (const char of characteristics) {
          if (char.properties.notify || char.properties.indicate) {
            await char.startNotifications();
            char.addEventListener('characteristicvaluechanged', (event) => {
              const val = event.target.value;
              if (!val) return;
              const arr = new Uint8Array(
                val.buffer,
                val.byteOffset,
                val.byteLength
              );
              const parsed = parseTpmsRawBytes(arr, device.id);
              if (parsed) {
                onTelemetry(parsed);
              }
            });
          } else if (char.properties.read) {
            try {
              const val = await char.readValue();
              const arr = new Uint8Array(
                val.buffer,
                val.byteOffset,
                val.byteLength
              );
              const parsed = parseTpmsRawBytes(arr, device.id);
              if (parsed) {
                onTelemetry(parsed);
              }
            } catch {
              // Ignore non-readable or protected descriptors
            }
          }
        }
      }
    } catch {
      // Device connected without exposing optional GATT services; keep connection handle alive
    }
  }

  return {
    deviceId: device.id,
    deviceName,
    disconnect: () => {
      if (device.gatt?.connected) {
        device.gatt.disconnect();
      }
    },
  };
}
