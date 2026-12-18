export async function readApiJson<T = Record<string, unknown>>(res: Response): Promise<T> {
  const text = await res.text();
  try {
    return JSON.parse(text) as T;
  } catch {
    const trimmed = text.trim().toLowerCase();
    if (trimmed.startsWith('<!doctype') || trimmed.startsWith('<html')) {
      throw new Error(
        `Server returned an HTML page (HTTP ${res.status}) instead of JSON. Please wait a moment and retry.`
      );
    }
    throw new Error(text.slice(0, 180) || `Unexpected server response (HTTP ${res.status}).`);
  }
}
