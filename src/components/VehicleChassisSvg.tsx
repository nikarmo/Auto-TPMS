import React from 'react';
import {
  TireAlertSeverity,
  TireAlertStatus,
  TireTelemetry,
  VehicleConfig,
  WheelPosition,
} from '../types/tpms';
import { formatPressureValue } from '../utils/units';

interface VehicleChassisSvgProps {
  config: VehicleConfig;
  tires: Record<WheelPosition, TireTelemetry>;
  statuses: Record<WheelPosition, TireAlertStatus>;
  selectedWheel: WheelPosition;
  onSelectWheel: (pos: WheelPosition) => void;
  compact?: boolean;
}

function getSeverityStroke(severity: TireAlertSeverity): {
  stroke: string;
  fill: string;
  glow: string;
} {
  switch (severity) {
    case 'critical':
      return {
        stroke: '#F43F5E',
        fill: 'rgba(244, 63, 94, 0.25)',
        glow: 'rgba(244, 63, 94, 0.4)',
      };
    case 'warning':
      return {
        stroke: '#F59E0B',
        fill: 'rgba(245, 158, 11, 0.22)',
        glow: 'rgba(245, 158, 11, 0.34)',
      };
    case 'offline':
      return {
        stroke: '#64748B',
        fill: 'rgba(100, 116, 139, 0.16)',
        glow: 'transparent',
      };
    case 'nominal':
    default:
      return {
        stroke: '#34D399',
        fill: 'rgba(52, 211, 153, 0.18)',
        glow: 'rgba(52, 211, 153, 0.28)',
      };
  }
}

export const VehicleChassisSvg: React.FC<VehicleChassisSvgProps> = ({
  config,
  tires,
  statuses,
  selectedWheel,
  onSelectWheel,
  compact = false,
}) => {
  const isMotorcycle = config.vehicleType === 'motorcycle';
  const isTruck = config.vehicleType === 'truck';
  const isSuv = config.vehicleType === 'suv';

  const renderWheelRect = (
    pos: WheelPosition,
    x: number,
    y: number,
    w: number,
    h: number
  ) => {
    const status = statuses[pos];
    const tire = tires[pos];
    const palette = getSeverityStroke(status.severity);
    const isSelected = selectedWheel === pos;

    return (
      <g
        key={pos}
        onClick={() => onSelectWheel(pos)}
        className="cursor-pointer transition-opacity hover:opacity-95"
        role="button"
        tabIndex={0}
        aria-label={`Select ${pos} tire, ${formatPressureValue(tire.pressurePsi, config.pressureUnit)} ${config.pressureUnit}, ${status.label}`}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            onSelectWheel(pos);
          }
        }}
      >
        {/* Ambient wheel aura */}
        {status.severity !== 'offline' && (
          <rect
            x={x - 6}
            y={y - 6}
            width={w + 12}
            height={h + 12}
            rx={13}
            fill={palette.glow}
            opacity={isSelected ? 0.95 : 0.45}
          />
        )}

        {/* Rounded tire capsule */}
        <rect
          x={x}
          y={y}
          width={w}
          height={h}
          rx={10}
          fill={palette.fill}
          stroke={isSelected ? '#3B82F6' : palette.stroke}
          strokeWidth={isSelected ? 3 : 2.2}
        />

        {/* Tread grooves */}
        <line
          x1={x + w * 0.36}
          y1={y + 9}
          x2={x + w * 0.36}
          y2={y + h - 9}
          stroke={palette.stroke}
          strokeOpacity={0.45}
          strokeWidth={1.3}
          strokeDasharray="4 4"
        />
        <line
          x1={x + w * 0.64}
          y1={y + 9}
          x2={x + w * 0.64}
          y2={y + h - 9}
          stroke={palette.stroke}
          strokeOpacity={0.45}
          strokeWidth={1.3}
          strokeDasharray="4 4"
        />
      </g>
    );
  };

  return (
    <div className="relative flex flex-col items-center justify-center select-none">
      <svg
        viewBox="0 0 260 400"
        className={compact ? 'w-44 h-64 sm:w-52 sm:h-76' : 'w-48 h-72 sm:w-56 sm:h-[340px]'}
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
      >
        <defs>
          <radialGradient id="chassisAura" cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor="#3B82F6" stopOpacity="0.16" />
            <stop offset="100%" stopColor="#3B82F6" stopOpacity="0" />
          </radialGradient>
        </defs>

        {/* Soft ambient automotive stage glow */}
        <ellipse cx="130" cy="200" rx="108" ry="165" fill="url(#chassisAura)" />

        {isMotorcycle ? (
          <>
            <path
              d="M116 95 C116 74, 144 74, 144 95 L150 165 C154 200, 148 245, 142 290 L118 290 C112 245, 106 200, 110 165 Z"
              className="fill-slate-200/80 dark:fill-[#1D222E] stroke-slate-400 dark:stroke-slate-600"
              strokeWidth="1.6"
            />
            <path
              d="M78 124 Q130 108 182 124"
              className="stroke-slate-500 dark:stroke-slate-500"
              strokeWidth="4"
              strokeLinecap="round"
            />
            <rect
              x="114"
              y="188"
              width="32"
              height="68"
              rx="14"
              className="fill-slate-300/70 dark:fill-[#262C3A] stroke-slate-400 dark:stroke-slate-600"
              strokeWidth="1.2"
            />
            {renderWheelRect('FL', 117, 42, 26, 72)}
            {renderWheelRect('RL', 115, 282, 30, 76)}
          </>
        ) : (
          <>
            {/* Axles */}
            <line
              x1="46"
              y1="106"
              x2="214"
              y2="106"
              className="stroke-slate-300 dark:stroke-white/10"
              strokeWidth="2"
            />
            <line
              x1="46"
              y1="292"
              x2="214"
              y2="292"
              className="stroke-slate-300 dark:stroke-white/10"
              strokeWidth="2"
            />

            {/* Sculpted Vehicle Body */}
            {isTruck ? (
              <path
                d="M74 44 C82 26, 178 26, 186 44 L194 74 L194 344 C194 358, 182 368, 166 368 L94 368 C78 368, 66 358, 66 344 L66 74 Z"
                className="fill-slate-200/90 dark:fill-[#1B202B] stroke-slate-400/80 dark:stroke-slate-600/80"
                strokeWidth="1.6"
              />
            ) : isSuv ? (
              <path
                d="M78 44 C88 24, 172 24, 182 44 L193 84 L193 336 C193 355, 179 366, 160 366 L100 366 C81 366, 67 355, 67 336 L67 84 Z"
                className="fill-slate-200/90 dark:fill-[#1B202B] stroke-slate-400/80 dark:stroke-slate-600/80"
                strokeWidth="1.6"
              />
            ) : (
              <path
                d="M84 42 C96 22, 164 22, 176 42 L190 88 L190 326 C190 349, 172 366, 150 366 L110 366 C88 366, 70 349, 70 326 L70 88 Z"
                className="fill-slate-200/90 dark:fill-[#1B202B] stroke-slate-400/80 dark:stroke-slate-600/80"
                strokeWidth="1.6"
              />
            )}

            {/* Side Mirrors */}
            <path
              d="M66 116 L54 123 L56 131 L67 127"
              className="fill-slate-300 dark:fill-[#262C3A] stroke-slate-400 dark:stroke-slate-600"
              strokeWidth="1.2"
            />
            <path
              d="M194 116 L206 123 L204 131 L193 127"
              className="fill-slate-300 dark:fill-[#262C3A] stroke-slate-400 dark:stroke-slate-600"
              strokeWidth="1.2"
            />

            {/* Glass Canopy */}
            <path
              d="M82 118 Q130 102 178 118 L171 154 Q130 144 89 154 Z"
              className="fill-blue-500/15 dark:fill-blue-400/15 stroke-slate-400/70 dark:stroke-slate-600"
              strokeWidth="1.2"
            />

            {isTruck ? (
              <>
                <rect
                  x="86"
                  y="158"
                  width="88"
                  height="74"
                  rx="12"
                  className="fill-slate-300/50 dark:fill-[#242A38] stroke-slate-400/60 dark:stroke-slate-600/80"
                  strokeWidth="1.2"
                />
                <rect
                  x="80"
                  y="246"
                  width="100"
                  height="104"
                  rx="10"
                  className="fill-slate-300/35 dark:fill-[#141821] stroke-slate-400/60 dark:stroke-slate-700"
                  strokeWidth="1.2"
                />
              </>
            ) : (
              <>
                <rect
                  x="88"
                  y="160"
                  width="84"
                  height="112"
                  rx="18"
                  className="fill-slate-300/50 dark:fill-[#242A38] stroke-slate-400/60 dark:stroke-slate-600/80"
                  strokeWidth="1.2"
                />
                <path
                  d="M90 278 Q130 286 170 278 L175 308 Q130 318 85 308 Z"
                  className="fill-blue-500/15 dark:fill-blue-400/15 stroke-slate-400/70 dark:stroke-slate-600"
                  strokeWidth="1.2"
                />
              </>
            )}

            {/* LED Headlights */}
            <path
              d="M82 40 L100 36"
              stroke="#60A5FA"
              strokeWidth="3"
              strokeLinecap="round"
              opacity="0.9"
            />
            <path
              d="M178 40 L160 36"
              stroke="#60A5FA"
              strokeWidth="3"
              strokeLinecap="round"
              opacity="0.9"
            />

            {/* LED Tail lights */}
            <path
              d="M84 359 L106 361"
              stroke="#F43F5E"
              strokeWidth="2.8"
              strokeLinecap="round"
              opacity="0.8"
            />
            <path
              d="M176 359 L154 361"
              stroke="#F43F5E"
              strokeWidth="2.8"
              strokeLinecap="round"
              opacity="0.8"
            />

            {/* Wheels */}
            {renderWheelRect('FL', 30, 72, 28, 68)}
            {renderWheelRect('FR', 202, 72, 28, 68)}
            {renderWheelRect('RL', 30, 258, 28, 68)}
            {renderWheelRect('RR', 202, 258, 28, 68)}

            {config.includeSpare && (
              <g
                onClick={() => onSelectWheel('SPARE')}
                className="cursor-pointer"
                role="button"
                tabIndex={0}
                aria-label="Select Spare Tire"
              >
                <circle
                  cx="130"
                  cy="374"
                  r="17"
                  fill={getSeverityStroke(statuses.SPARE.severity).fill}
                  stroke={
                    selectedWheel === 'SPARE'
                      ? '#3B82F6'
                      : getSeverityStroke(statuses.SPARE.severity).stroke
                  }
                  strokeWidth={selectedWheel === 'SPARE' ? 2.8 : 2.2}
                />
                <circle
                  cx="130"
                  cy="374"
                  r="7"
                  className="stroke-slate-400 dark:stroke-slate-500"
                  strokeWidth="1.2"
                />
              </g>
            )}
          </>
        )}
      </svg>
    </div>
  );
};
