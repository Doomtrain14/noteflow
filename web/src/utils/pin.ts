async function sha256(text: string): Promise<string> {
  const data = new TextEncoder().encode(text);
  const buf = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(buf))
    .map(b => b.toString(16).padStart(2, '0'))
    .join('');
}

// Compatible with existing NoteFlow PocketBase users.notes_pin format: "4:<sha256>" or "6:<sha256>"
export async function createPinRecord(pin: string, userId: string): Promise<string> {
  const hash = await sha256(`noteflow:${userId}:${pin}`);
  return `${pin.length}:${hash}`;
}

export async function verifyPin(pin: string, record: string, userId: string): Promise<boolean> {
  const parsed = parsePinRecord(record);
  if (!parsed || pin.length !== parsed.length) return false;
  const hash = await sha256(`noteflow:${userId}:${pin}`);
  return hash === parsed.hash;
}

export function pinLength(record: string): number | null {
  return parsePinRecord(record)?.length ?? null;
}

export function parsePinRecord(record: string): { length: number; hash: string } | null {
  const m = record.match(/^([46]):([0-9a-f]{64})$/);
  if (!m) return null;
  return { length: Number(m[1]), hash: m[2] };
}
