import { readLocal, stringCodec, writeLocal } from "@/lib/storage";

const DEVICE_ID_KEY = "messaging.deviceId";
const deviceIdCodec = stringCodec<string>();

export interface DeviceInfo {
  deviceId: string;
  name: string;
  platform: "WEB";
}

/** One device id per browser profile, kept across logins so the session list shows one entry per browser. */
export function currentDevice(): DeviceInfo {
  let deviceId = readLocal(DEVICE_ID_KEY, deviceIdCodec);
  if (!deviceId) {
    deviceId = crypto.randomUUID();
    writeLocal(DEVICE_ID_KEY, deviceId, deviceIdCodec);
  }
  return { deviceId, name: describeBrowser(navigator.userAgent), platform: "WEB" };
}

function describeBrowser(userAgent: string): string {
  const browser = /Edg\//.test(userAgent)
    ? "Edge"
    : /Firefox\//.test(userAgent)
      ? "Firefox"
      : /Chrome\//.test(userAgent)
        ? "Chrome"
        : /Safari\//.test(userAgent)
          ? "Safari"
          : "Browser";
  const os = /Windows/.test(userAgent)
    ? "Windows"
    : /Android/.test(userAgent)
      ? "Android"
      : /iPhone|iPad/.test(userAgent)
        ? "iOS"
        : /Mac OS X/.test(userAgent)
          ? "macOS"
          : /Linux/.test(userAgent)
            ? "Linux"
            : "unknown OS";
  return `${browser} on ${os}`;
}
