/**
 * Synthesizes crisp, non-jarring automotive instrument cluster chimes using Web Audio API.
 * Mirrors Android Auto / OEM cockpit warning acoustics without relying on external audio files.
 */
class AudioAlertService {
  private ctx: AudioContext | null = null;
  private lastPlayedAt = 0;

  private ensureContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    const AudioCtx =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext?: typeof AudioContext })
        .webkitAudioContext;
    if (!AudioCtx) return null;
    if (!this.ctx) {
      this.ctx = new AudioCtx();
    }
    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  private playTone(
    ctx: AudioContext,
    frequency: number,
    startTime: number,
    duration: number,
    gainPeak: number,
    type: OscillatorType = 'triangle'
  ) {
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(frequency, startTime);

    gain.gain.setValueAtTime(0.0001, startTime);
    gain.gain.exponentialRampToValueAtTime(gainPeak, startTime + 0.015);
    gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(startTime);
    osc.stop(startTime + duration + 0.02);
  }

  public playWarningChime(force = false): void {
    const now = Date.now();
    if (!force && now - this.lastPlayedAt < 5000) return;
    const ctx = this.ensureContext();
    if (!ctx) return;

    this.lastPlayedAt = now;
    const t = ctx.currentTime;
    // Soft automotive dual-chime (A5 -> E5)
    this.playTone(ctx, 880, t, 0.18, 0.14, 'sine');
    this.playTone(ctx, 659.25, t + 0.2, 0.28, 0.12, 'sine');
  }

  public playCriticalChime(force = false): void {
    const now = Date.now();
    if (!force && now - this.lastPlayedAt < 3500) return;
    const ctx = this.ensureContext();
    if (!ctx) return;

    this.lastPlayedAt = now;
    const t = ctx.currentTime;
    // Urgent triple cockpit chime for rapid leak or blowout warning
    this.playTone(ctx, 1046.5, t, 0.12, 0.18, 'triangle');
    this.playTone(ctx, 1318.5, t + 0.14, 0.12, 0.18, 'triangle');
    this.playTone(ctx, 1046.5, t + 0.28, 0.16, 0.2, 'triangle');
  }

  public playConnectTone(): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const t = ctx.currentTime;
    this.playTone(ctx, 523.25, t, 0.11, 0.09, 'sine');
    this.playTone(ctx, 783.99, t + 0.11, 0.18, 0.1, 'sine');
  }
}

export const audioAlertService = new AudioAlertService();
