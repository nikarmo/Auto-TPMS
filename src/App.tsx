import { useState } from 'react';
import {
  Activity,
  BellOff,
  Bluetooth,
  BluetoothConnected,
  Gauge,
  Layers,
  Moon,
  Radio,
  SlidersHorizontal,
  Sun,
  Volume2,
  X,
} from 'lucide-react';
import { HistoryView } from './components/HistoryView';
import { MonitorView } from './components/MonitorView';
import { SensorsView } from './components/SensorsView';
import { SettingsView } from './components/SettingsView';
import { useTpmsMonitor } from './hooks/useTpmsMonitor';
import { AppTab, DynamicAccent } from './types/tpms';

const NAV_ITEMS: { id: AppTab; label: string; icon: typeof Gauge }[] = [
  { id: 'monitor', label: 'Monitor', icon: Gauge },
  { id: 'sensors', label: 'Sensors', icon: Radio },
  { id: 'history', label: 'History', icon: Activity },
  { id: 'settings', label: 'Settings', icon: SlidersHorizontal },
];

const ACCENT_SWATCHES: { id: DynamicAccent; label: string; dot: string }[] = [
  { id: 'sky', label: 'Sky', dot: '#3B82F6' },
  { id: 'sage', label: 'Sage', dot: '#22C55E' },
  { id: 'amber', label: 'Dusk', dot: '#F59E0B' },
  { id: 'violet', label: 'Iris', dot: '#8B5CF6' },
];

export default function App() {
  const [activeTab, setActiveTab] = useState<AppTab>('monitor');
  const [quickSettingsOpen, setQuickSettingsOpen] = useState(false);
  const tpms = useTpmsMonitor();

  const handleConnectClick = () => {
    if (tpms.webBluetoothSupport.supported) {
      tpms.connectRealBleSensor('FL');
    } else {
      setActiveTab('sensors');
    }
  };

  const timeFormatted = new Date(tpms.nowTick).toLocaleTimeString([], {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });

  return (
    <div className="min-h-screen bg-[#EEF2F7] dark:bg-[#07090D] text-slate-900 dark:text-slate-100 transition-colors flex flex-col">
      {/* Clean 3-Zone Top Bar */}
      <header className="sticky top-0 z-30 bg-[#EEF2F7]/85 dark:bg-[#07090D]/85 backdrop-blur-2xl border-b border-slate-200/70 dark:border-white/[0.06]">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between gap-8">
          {/* Zone 1: Brand Wordmark */}
          <button
            type="button"
            onClick={() => setActiveTab('monitor')}
            className="text-lg font-bold tracking-tight text-slate-950 dark:text-white whitespace-nowrap shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 rounded-lg"
          >
            TreadLink
          </button>

          {/* Zone 2: Single-Line Nav Links */}
          <nav
            aria-label="Top Navigation"
            className="hidden sm:flex items-center gap-7 text-sm font-medium"
          >
            {NAV_ITEMS.map((item) => {
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveTab(item.id)}
                  className={`py-1.5 transition-colors whitespace-nowrap shrink-0 border-b-2 ${
                    active
                      ? 'cielo-accent-text border-current font-semibold'
                      : 'text-slate-500 dark:text-slate-400 border-transparent hover:text-slate-900 dark:hover:text-slate-200'
                  }`}
                >
                  {item.label}
                </button>
              );
            })}
          </nav>

          {/* Zone 3: Single Primary Action */}
          <div className="flex items-center shrink-0">
            <button
              type="button"
              disabled={tpms.bleConnecting}
              onClick={handleConnectClick}
              className="cielo-btn-primary inline-flex items-center gap-2 px-4 py-2.5 min-h-[42px] rounded-full text-xs font-semibold transition-all active:scale-95 whitespace-nowrap shrink-0 disabled:opacity-60"
            >
              <Bluetooth className="w-4 h-4 shrink-0" aria-hidden="true" />
              <span>
                {tpms.bleConnecting
                  ? 'Scanning...'
                  : tpms.connectedBleCount > 0
                    ? `BLE Linked (${tpms.connectedBleCount})`
                    : 'Connect BLE'}
              </span>
            </button>
          </div>
        </div>
      </header>

      {/* Main Cielo Head-Unit Layout: Floating Translucent Dock Capsule + Edge-to-Edge Canvas */}
      <div className="relative flex-1 w-full max-w-[1440px] mx-auto px-3 sm:px-6 lg:px-8 pt-4 pb-24 md:pb-8 flex gap-4 lg:gap-5">
        {/* Android Auto "Cielo" Floating Vertical Pill Rail */}
        <aside
          aria-label="Cielo Dock"
          className="hidden md:flex flex-col justify-between items-center w-[84px] shrink-0 sticky top-20 h-[calc(100vh-6.5rem)] py-4 px-2.5 rounded-[34px] bg-white/80 dark:bg-[#131720]/80 backdrop-blur-2xl border border-slate-200/80 dark:border-white/[0.08] shadow-lg shadow-black/[0.04] dark:shadow-black/40 select-none z-30"
        >
          {/* Interactive Cielo Status Cluster -> Opens Quick Settings Popover */}
          <button
            type="button"
            onClick={() => setQuickSettingsOpen((open) => !open)}
            aria-expanded={quickSettingsOpen}
            title="Open Cielo Quick Settings"
            className={`w-full py-2.5 px-1.5 rounded-[22px] flex flex-col items-center gap-1 transition-all active:scale-95 ${
              quickSettingsOpen
                ? 'cielo-tint-bg'
                : 'hover:bg-slate-100 dark:hover:bg-white/[0.06]'
            }`}
          >
            <span className="font-mono text-base font-bold tracking-tight tabular-nums text-slate-950 dark:text-white leading-none">
              {timeFormatted}
            </span>
            <div className="flex items-center gap-1 text-[10px] font-mono text-slate-600 dark:text-slate-400">
              {tpms.connectedBleCount > 0 ? (
                <BluetoothConnected className="w-3 h-3 cielo-accent-text" />
              ) : (
                <Bluetooth className="w-3 h-3 text-slate-400" />
              )}
              <span>{tpms.connectedBleCount > 0 ? tpms.connectedBleCount : 'SIM'}</span>
            </div>
            <span className="text-[10px] font-mono tabular-nums text-slate-500 dark:text-slate-400">
              {tpms.speedMph} mph
            </span>
          </button>

          {/* Expressive Rounded App Switcher */}
          <nav aria-label="Cielo Apps" className="flex flex-col items-center gap-2.5 w-full">
            {NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const active = activeTab === item.id;
              const hasBadge = item.id === 'monitor' && tpms.activeFaults.length > 0;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveTab(item.id)}
                  aria-current={active ? 'page' : undefined}
                  title={item.label}
                  className={`relative w-14 h-14 rounded-[22px] flex flex-col items-center justify-center gap-0.5 transition-all duration-150 active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 ${
                    active
                      ? 'cielo-btn-primary shadow-md'
                      : 'text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-white/[0.07]'
                  }`}
                >
                  <Icon className="w-5 h-5" aria-hidden="true" />
                  <span className="text-[10px] font-semibold leading-none tracking-tight">
                    {item.label}
                  </span>
                  {hasBadge && (
                    <span className="absolute -top-1 -right-1 min-w-[20px] h-5 px-1 rounded-full bg-rose-500 text-white font-mono text-[10px] font-bold flex items-center justify-center shadow-sm">
                      {tpms.activeFaults.length}
                    </span>
                  )}
                </button>
              );
            })}
          </nav>

          {/* Bottom Quick Theme & Floating Layer Toggles */}
          <div className="flex flex-col items-center gap-2">
            <button
              type="button"
              onClick={() =>
                tpms.updateConfig({
                  autoTheme: tpms.config.autoTheme === 'dark' ? 'light' : 'dark',
                })
              }
              aria-label="Toggle Light and Dark theme"
              title={tpms.config.autoTheme === 'dark' ? 'Switch to Cielo Light' : 'Switch to Cielo Dark'}
              className="w-12 h-12 rounded-full flex items-center justify-center bg-slate-100 dark:bg-white/[0.07] text-slate-700 dark:text-slate-200 hover:bg-slate-200/80 dark:hover:bg-white/[0.12] transition-colors active:scale-95"
            >
              {tpms.config.autoTheme === 'dark' ? (
                <Sun className="w-5 h-5 text-amber-400" />
              ) : (
                <Moon className="w-5 h-5 text-slate-700" />
              )}
            </button>

            <button
              type="button"
              onClick={() => setQuickSettingsOpen((open) => !open)}
              aria-label="Quick Settings"
              title="Quick Settings"
              className={`w-12 h-12 rounded-full flex items-center justify-center transition-colors active:scale-95 ${
                quickSettingsOpen
                  ? 'cielo-btn-primary'
                  : 'bg-slate-100 dark:bg-white/[0.07] text-slate-700 dark:text-slate-200 hover:bg-slate-200/80 dark:hover:bg-white/[0.12]'
              }`}
            >
              <SlidersHorizontal className="w-4 h-4" />
            </button>
          </div>
        </aside>

        {/* Cielo Floating Quick Settings Popover (anchored right next to the Cielo Dock!) */}
        {quickSettingsOpen && (
          <div
            role="dialog"
            aria-label="Cielo Quick Settings"
            className="hidden md:block fixed left-[112px] lg:left-[124px] top-20 z-50 w-[310px] rounded-[30px] bg-white/92 dark:bg-[#161B26]/92 backdrop-blur-2xl border border-slate-200/90 dark:border-white/[0.1] shadow-2xl shadow-black/20 p-5 space-y-5"
          >
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-sm font-bold text-slate-950 dark:text-white">
                  Quick Settings
                </h2>
                <p className="text-[11px] text-slate-500 dark:text-slate-400">
                  Cielo display & cabin controls
                </p>
              </div>
              <button
                type="button"
                onClick={() => setQuickSettingsOpen(false)}
                aria-label="Close Quick Settings"
                className="w-9 h-9 rounded-full flex items-center justify-center bg-slate-100 dark:bg-white/[0.08] text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-white/[0.14] transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {/* Light / Dark Segmented Expressive Switch */}
            <div className="space-y-2">
              <div className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">
                Appearance
              </div>
              <div className="grid grid-cols-2 gap-2 p-1 rounded-full bg-slate-100 dark:bg-white/[0.06]">
                <button
                  type="button"
                  onClick={() => tpms.updateConfig({ autoTheme: 'light' })}
                  className={`flex items-center justify-center gap-1.5 py-2.5 rounded-full text-xs font-semibold transition-all ${
                    tpms.config.autoTheme === 'light'
                      ? 'cielo-btn-primary shadow-sm'
                      : 'text-slate-600 dark:text-slate-300'
                  }`}
                >
                  <Sun className="w-3.5 h-3.5" />
                  <span>Light</span>
                </button>
                <button
                  type="button"
                  onClick={() => tpms.updateConfig({ autoTheme: 'dark' })}
                  className={`flex items-center justify-center gap-1.5 py-2.5 rounded-full text-xs font-semibold transition-all ${
                    tpms.config.autoTheme === 'dark'
                      ? 'cielo-btn-primary shadow-sm'
                      : 'text-slate-600 dark:text-slate-300'
                  }`}
                >
                  <Moon className="w-3.5 h-3.5" />
                  <span>Dark</span>
                </button>
              </div>
            </div>

            {/* Material 3 Expressive Dynamic Color Palette */}
            <div className="space-y-2">
              <div className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">
                Dynamic Color
              </div>
              <div className="grid grid-cols-4 gap-2">
                {ACCENT_SWATCHES.map((swatch) => {
                  const active = tpms.config.accentTheme === swatch.id;
                  return (
                    <button
                      key={swatch.id}
                      type="button"
                      onClick={() => tpms.updateConfig({ accentTheme: swatch.id })}
                      className={`py-2.5 px-1 rounded-[18px] flex flex-col items-center gap-1.5 text-[11px] font-semibold transition-all active:scale-95 ${
                        active
                          ? 'cielo-tint-bg cielo-accent-ring'
                          : 'bg-slate-100/90 dark:bg-white/[0.05] text-slate-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-white/[0.1]'
                      }`}
                    >
                      <span
                        className="w-4 h-4 rounded-full shadow-xs"
                        style={{ backgroundColor: swatch.dot }}
                      />
                      <span>{swatch.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Cabin Quick Toggles */}
            <div className="grid grid-cols-2 gap-2.5">
              <button
                type="button"
                onClick={() =>
                  tpms.updateConfig({ audibleAlerts: !tpms.config.audibleAlerts })
                }
                className={`p-3 rounded-[20px] flex flex-col items-start gap-2 text-left transition-all active:scale-95 ${
                  !tpms.config.audibleAlerts
                    ? 'cielo-btn-primary'
                    : 'bg-slate-100 dark:bg-white/[0.06] text-slate-800 dark:text-slate-200'
                }`}
              >
                {tpms.config.audibleAlerts ? (
                  <Volume2 className="w-4 h-4" />
                ) : (
                  <BellOff className="w-4 h-4" />
                )}
                <div className="text-xs font-semibold leading-tight">
                  {tpms.config.audibleAlerts ? 'Chimes On' : 'DND Muted'}
                </div>
              </button>

              <button
                type="button"
                onClick={() =>
                  tpms.updateConfig({
                    floatingPanelsOpen: !tpms.config.floatingPanelsOpen,
                  })
                }
                className={`p-3 rounded-[20px] flex flex-col items-start gap-2 text-left transition-all active:scale-95 ${
                  tpms.config.floatingPanelsOpen
                    ? 'cielo-btn-primary'
                    : 'bg-slate-100 dark:bg-white/[0.06] text-slate-800 dark:text-slate-200'
                }`}
              >
                <Layers className="w-4 h-4" />
                <div className="text-xs font-semibold leading-tight">
                  {tpms.config.floatingPanelsOpen ? 'Floating Card' : 'Edge-to-Edge'}
                </div>
              </button>
            </div>
          </div>
        )}

        {/* Main Content Canvas */}
        <main className="flex-1 min-w-0">
          {activeTab === 'monitor' && (
            <MonitorView
              config={tpms.config}
              updateConfig={tpms.updateConfig}
              tires={tpms.tires}
              statuses={tpms.tireStatuses}
              activePositions={tpms.activePositions}
              activeFaults={tpms.activeFaults}
              isBannerSilenced={tpms.isBannerSilenced}
              onAcknowledgeAlerts={tpms.acknowledgeActiveAlerts}
              history={tpms.history}
              simulationRunning={tpms.simulationRunning}
              setSimulationRunning={tpms.setSimulationRunning}
              scenario={tpms.scenario}
              onSelectScenario={tpms.selectScenario}
              onRestoreNominal={tpms.restoreNominalPressures}
              speedMph={tpms.speedMph}
              nowTick={tpms.nowTick}
              connectedBleCount={tpms.connectedBleCount}
              onPairWheelBle={tpms.connectRealBleSensor}
              bleConnecting={tpms.bleConnecting}
            />
          )}

          {activeTab === 'sensors' && (
            <SensorsView
              config={tpms.config}
              tires={tpms.tires}
              activePositions={tpms.activePositions}
              webBluetoothSupport={tpms.webBluetoothSupport}
              bleConnecting={tpms.bleConnecting}
              bleError={tpms.bleError}
              onDismissBleError={() => tpms.setBleError(null)}
              onPairWheelBle={tpms.connectRealBleSensor}
              onDisconnectBle={tpms.disconnectBleWheel}
              onUpdateSensorId={tpms.updateWheelSensorId}
              onSwapWheels={tpms.swapWheelSensors}
              onApplyRotationPreset={tpms.applyRotationPreset}
              onInjectDecodedPacket={(pos, pkt) =>
                tpms.applyDecodedPacketToWheel(pos, pkt, 'simulation')
              }
              nowTick={tpms.nowTick}
            />
          )}

          {activeTab === 'history' && (
            <HistoryView
              config={tpms.config}
              history={tpms.history}
              alerts={tpms.alerts}
              activePositions={tpms.activePositions}
              tripStartMs={tpms.tripStartMs}
              nowTick={tpms.nowTick}
              onExportCsv={tpms.exportTelemetryCsv}
              onClearAlerts={tpms.clearAlertHistory}
            />
          )}

          {activeTab === 'settings' && (
            <SettingsView
              config={tpms.config}
              updateConfig={tpms.updateConfig}
              onResetConfig={tpms.resetConfig}
            />
          )}
        </main>
      </div>

      {/* Mobile Floating Cielo Bottom Navigation */}
      <nav
        aria-label="Mobile Navigation"
        className="md:hidden fixed bottom-0 left-0 right-0 z-40 h-16 px-3 bg-white/90 dark:bg-[#11151E]/90 backdrop-blur-2xl border-t border-slate-200/80 dark:border-white/[0.08] grid grid-cols-4 items-center"
      >
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const active = activeTab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => setActiveTab(item.id)}
              className={`h-12 mx-1 rounded-full flex flex-col items-center justify-center gap-0.5 transition-colors ${
                active
                  ? 'cielo-tint-bg font-semibold'
                  : 'text-slate-500 dark:text-slate-400'
              }`}
            >
              <Icon className="w-5 h-5" aria-hidden="true" />
              <span className="text-[11px] leading-none">{item.label}</span>
            </button>
          );
        })}
      </nav>
    </div>
  );
}
