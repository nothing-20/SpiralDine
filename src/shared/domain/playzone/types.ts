export type PlayZoneGameId =
  | 'tic-tac-toe'
  | 'food-memory'
  | 'food-quiz'
  | 'food-2048'
  | 'table-challenge';

export interface IDinerPerksConfig {
  wifiEnabled: boolean;
  wifiSsid: string;
  wifiPassword: string;
  wifiSecurity: 'WPA' | 'nopass';
  instagramHandle: string;
  instagramUrl: string;
  playZoneEnabled: boolean;
  enabledGames: PlayZoneGameId[];
}

export const ALL_PLAYZONE_GAMES: PlayZoneGameId[] = [
  'tic-tac-toe',
  'food-memory',
  'food-quiz',
  'food-2048',
  'table-challenge',
];

export const DEFAULT_DINER_PERKS: IDinerPerksConfig = {
  wifiEnabled: false,
  wifiSsid: '',
  wifiPassword: '',
  wifiSecurity: 'WPA',
  instagramHandle: '',
  instagramUrl: '',
  playZoneEnabled: true,
  enabledGames: [...ALL_PLAYZONE_GAMES],
};

/**
 * Normalizes an Instagram handle or URL into a safe https URL and display @handle.
 */
export function normalizeInstagramInput(rawInput?: string): { handle: string; url: string } {
  const raw = (rawInput || '').trim();
  if (!raw) return { handle: '', url: '' };

  if (/^https?:\/\//i.test(raw)) {
    try {
      const parsed = new URL(raw);
      if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
        return { handle: '', url: '' };
      }
      const segments = parsed.pathname.split('/').filter(Boolean);
      const handleSegment = (segments[0] || '').replace(/^@/, '');
      const cleanHandle = handleSegment.replace(/[^A-Za-z0-9._]/g, '');
      if (!cleanHandle) return { handle: '', url: '' };
      return {
        handle: `@${cleanHandle}`,
        url: `https://www.instagram.com/${cleanHandle}/`,
      };
    } catch {
      return { handle: '', url: '' };
    }
  }

  const cleanHandle = raw.replace(/^@/, '').replace(/[^A-Za-z0-9._]/g, '');
  if (!cleanHandle) return { handle: '', url: '' };
  return {
    handle: `@${cleanHandle}`,
    url: `https://www.instagram.com/${cleanHandle}/`,
  };
}

/**
 * Resolves diner perks (Wi-Fi, Instagram, Play Zone) from a tenant or restaurant document.
 */
export function resolveDinerPerks(data?: Record<string, any> | null): IDinerPerksConfig {
  if (!data || typeof data !== 'object') {
    return { ...DEFAULT_DINER_PERKS };
  }

  const rawPerks = (data.dinerPerks && typeof data.dinerPerks === 'object' ? data.dinerPerks : {}) as Record<string, any>;
  const settings = (data.settings && typeof data.settings === 'object' ? data.settings : {}) as Record<string, any>;

  const wifiSsid = String(rawPerks.wifiSsid ?? data.wifiSsid ?? '').trim();
  const wifiPassword = String(rawPerks.wifiPassword ?? data.wifiPassword ?? '');
  const wifiSecurity: 'WPA' | 'nopass' =
    (rawPerks.wifiSecurity ?? data.wifiSecurity) === 'nopass' || !wifiPassword ? 'nopass' : 'WPA';
  const wifiEnabled = Boolean((rawPerks.wifiEnabled ?? data.wifiEnabled ?? Boolean(wifiSsid)) && wifiSsid);

  const rawIg = String(
    rawPerks.instagramUrl ||
      rawPerks.instagramHandle ||
      data.instagramUrl ||
      data.instagramHandle ||
      data.socialLinks?.instagram ||
      ''
  ).trim();
  const { handle: instagramHandle, url: instagramUrl } = normalizeInstagramInput(rawIg);

  const playZoneEnabled =
    rawPerks.playZoneEnabled !== undefined
      ? Boolean(rawPerks.playZoneEnabled)
      : settings.playZoneEnabled !== undefined
      ? Boolean(settings.playZoneEnabled)
      : true;

  const rawEnabledGames = Array.isArray(rawPerks.enabledGames) ? rawPerks.enabledGames : null;
  const enabledGames: PlayZoneGameId[] = rawEnabledGames
    ? rawEnabledGames.filter((id: unknown): id is PlayZoneGameId =>
        ALL_PLAYZONE_GAMES.includes(id as PlayZoneGameId)
      )
    : [...ALL_PLAYZONE_GAMES];

  return {
    wifiEnabled,
    wifiSsid,
    wifiPassword,
    wifiSecurity,
    instagramHandle,
    instagramUrl,
    playZoneEnabled,
    enabledGames: enabledGames.length > 0 ? enabledGames : [...ALL_PLAYZONE_GAMES],
  };
}

/**
 * Generates standard Wi-Fi QR payload (`WIFI:T:WPA;S:...;P:...;;`).
 */
export function buildWifiQrPayload(ssid: string, password: string, security: 'WPA' | 'nopass'): string {
  const escapeWifi = (val: string) => val.replace(/([\\;,:"])/g, '\\$1');
  if (security === 'nopass' || !password) {
    return `WIFI:T:nopass;S:${escapeWifi(ssid)};;`;
  }
  return `WIFI:T:WPA;S:${escapeWifi(ssid)};P:${escapeWifi(password)};;`;
}
