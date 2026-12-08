const MUTE_STORAGE_KEY = 'spiraldine_staff_sound_muted';
const MUTE_EVENT = 'spiraldine_sound_mute_changed';

class SoundNotificationService {
  private audioCtx: AudioContext | null = null;
  private isMutedState: boolean = false;
  private unlockListenersBound: boolean = false;
  private announcedKeys: Set<string> = new Set();

  constructor() {
    if (typeof window !== 'undefined') {
      try {
        this.isMutedState = localStorage.getItem(MUTE_STORAGE_KEY) === 'true';
      } catch {
        this.isMutedState = false;
      }
      this.bindUnlockListeners();
    }
  }

  private getAudioContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    if (!this.audioCtx) {
      const Ctx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (Ctx) {
        this.audioCtx = new Ctx();
      }
    }
    return this.audioCtx;
  }

  private bindUnlockListeners() {
    if (this.unlockListenersBound || typeof window === 'undefined') return;
    this.unlockListenersBound = true;

    const unlock = () => {
      const ctx = this.getAudioContext();
      if (ctx && ctx.state === 'suspended') {
        ctx.resume().catch(() => {});
      }
      if (ctx && ctx.state === 'running') {
        window.dispatchEvent(new Event(MUTE_EVENT));
      }
    };

    window.addEventListener('pointerdown', unlock, { passive: true });
    window.addEventListener('click', unlock, { passive: true });
    window.addEventListener('keydown', unlock, { passive: true });
    window.addEventListener('touchstart', unlock, { passive: true });
  }

  public async unlock(): Promise<boolean> {
    const ctx = this.getAudioContext();
    if (!ctx) return false;
    if (ctx.state === 'suspended') {
      try {
        await ctx.resume();
      } catch {
        return false;
      }
    }
    window.dispatchEvent(new Event(MUTE_EVENT));
    return ctx.state === 'running';
  }

  public isAudioRunning(): boolean {
    return this.audioCtx?.state === 'running';
  }

  public isMuted(): boolean {
    return this.isMutedState;
  }

  public setMuted(muted: boolean): boolean {
    this.isMutedState = muted;
    if (typeof window !== 'undefined') {
      try {
        localStorage.setItem(MUTE_STORAGE_KEY, String(muted));
      } catch {}
      window.dispatchEvent(new Event(MUTE_EVENT));
    }
    return this.isMutedState;
  }

  public toggleMute(): boolean {
    const next = !this.isMutedState;
    this.setMuted(next);
    if (!next) {
      this.unlock().then(() => {
        this.playChimeSequence([
          { freq: 659.25, delay: 0, duration: 0.14, gain: 0.22 },
          { freq: 880, delay: 0.1, duration: 0.2, gain: 0.25 },
        ]);
      });
    }
    return next;
  }

  public subscribeState(cb: () => void): () => void {
    if (typeof window === 'undefined') return () => {};
    window.addEventListener(MUTE_EVENT, cb);
    return () => window.removeEventListener(MUTE_EVENT, cb);
  }

  public hasAnnounced(key: string): boolean {
    return this.announcedKeys.has(key);
  }

  public markAnnounced(key: string): void {
    if (this.announcedKeys.size >= 1500) {
      const first = this.announcedKeys.values().next().value;
      if (first) this.announcedKeys.delete(first);
    }
    this.announcedKeys.add(key);
  }

  private async playChimeSequence(
    notes: Array<{ freq: number; delay: number; duration: number; gain?: number; type?: OscillatorType }>
  ): Promise<boolean> {
    if (this.isMutedState) return false;
    const ctx = this.getAudioContext();
    if (!ctx) return false;

    if (ctx.state === 'suspended') {
      try {
        await ctx.resume();
      } catch {
        return false;
      }
    }
    if (ctx.state !== 'running') return false;

    const now = ctx.currentTime;
    for (const note of notes) {
      const osc = ctx.createOscillator();
      const gainNode = ctx.createGain();
      const peakGain = note.gain ?? 0.28;

      osc.type = note.type ?? 'triangle';
      osc.frequency.setValueAtTime(note.freq, now + note.delay);

      gainNode.gain.setValueAtTime(0.0001, now + note.delay);
      gainNode.gain.exponentialRampToValueAtTime(peakGain, now + note.delay + 0.015);
      gainNode.gain.exponentialRampToValueAtTime(0.0001, now + note.delay + note.duration);

      osc.connect(gainNode);
      gainNode.connect(ctx.destination);

      osc.start(now + note.delay);
      osc.stop(now + note.delay + note.duration + 0.02);
    }
    return true;
  }

  /**
   * Bright multi-tone kitchen chime for newly placed customer/walk-in orders.
   */
  public playKitchenNewOrder(): Promise<boolean> {
    return this.playChimeSequence([
      { freq: 587.33, delay: 0.0, duration: 0.16, gain: 0.34, type: 'triangle' }, // D5
      { freq: 783.99, delay: 0.12, duration: 0.18, gain: 0.36, type: 'triangle' }, // G5
      { freq: 1046.5, delay: 0.24, duration: 0.32, gain: 0.38, type: 'sine' }, // C6
      { freq: 1046.5, delay: 0.44, duration: 0.34, gain: 0.32, type: 'sine' },
    ]);
  }

  /**
   * Distinct two-tone service bell for customer waiter/bill requests.
   */
  public playWaiterRequestBell(): Promise<boolean> {
    return this.playChimeSequence([
      { freq: 880.0, delay: 0.0, duration: 0.18, gain: 0.32, type: 'sine' }, // A5
      { freq: 1174.66, delay: 0.14, duration: 0.35, gain: 0.36, type: 'sine' }, // D6
    ]);
  }

  /**
   * Pickup chime when kitchen marks an order READY for table delivery.
   */
  public playOrderReadyBell(): Promise<boolean> {
    return this.playChimeSequence([
      { freq: 783.99, delay: 0.0, duration: 0.15, gain: 0.3, type: 'triangle' }, // G5
      { freq: 987.77, delay: 0.13, duration: 0.28, gain: 0.34, type: 'triangle' }, // B5
    ]);
  }
}

export const soundNotificationService = new SoundNotificationService();
