// Gemini free-tier client (generativelanguage.googleapis.com). The key goes in the x-goog-api-key
// header, never in the URL, so it can't leak into logs. Responses are forced to JSON.

export const ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/models';

/** Pull the first JSON value out of a model reply (handles ```json fences and chatter around it). */
export function extractJson(text) {
  const s = String(text ?? '').trim();
  try { return JSON.parse(s); } catch { /* fall through */ }
  const fence = s.match(/```(?:json)?\s*([\s\S]*?)```/);
  if (fence) { try { return JSON.parse(fence[1]); } catch { /* fall through */ } }
  for (const [open, close] of [['[', ']'], ['{', '}']]) {
    const a = s.indexOf(open), b = s.lastIndexOf(close);
    if (a !== -1 && b > a) { try { return JSON.parse(s.slice(a, b + 1)); } catch { /* next */ } }
  }
  throw new Error('model reply had no JSON');
}

export function replyText(json) {
  return (json?.candidates?.[0]?.content?.parts ?? []).map((p) => p.text ?? '').join('');
}

export function createGemini({ apiKey, http, models, temperature = 0.95 }) {
  if (!apiKey) return null;
  return {
    async generate(prompt, { system, temperature: t = temperature } = {}) {
      let lastErr;
      for (const model of models) {
        try {
          const res = await http.request(`${ENDPOINT}/${encodeURIComponent(model)}:generateContent`, {
            method: 'POST',
            github: false,
            headers: { 'x-goog-api-key': apiKey },
            body: {
              ...(system ? { systemInstruction: { parts: [{ text: system }] } } : {}),
              contents: [{ role: 'user', parts: [{ text: prompt }] }],
              generationConfig: { temperature: t, responseMimeType: 'application/json', maxOutputTokens: 8192 }
            }
          });
          const json = await res.json();
          return { model, data: extractJson(replyText(json)) };
        } catch (e) {
          lastErr = e;
          if (![404, 429, 500, 503].includes(e.status)) break; // 4xx other than these: bad key/prompt, don't spin
        }
      }
      throw lastErr ?? new Error('no model available');
    }
  };
}
