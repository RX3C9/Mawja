// Embedding-free text tools: normalisation (Arabic + Latin), stable hashing and set similarity.
// Everything here is pure and deterministic so it can be unit-tested and run on any free runner.
import { createHash } from 'node:crypto';

const AR_DIACRITICS = /[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]/g;
const TATWEEL = /\u0640/g;

const STOP = new Set([
  // English
  'a', 'an', 'the', 'and', 'or', 'of', 'to', 'in', 'on', 'for', 'with', 'by', 'at', 'from', 'is', 'are',
  'be', 'it', 'its', 'this', 'that', 'you', 'your', 'can', 'into', 'as', 'so', 'when', 'what', 'any',
  'app', 'apps', 'feature', 'user', 'users', 'mode', 'new', 'one', 'all', 'just', 'like', 'will', 'then',
  'video', 'videos',
  // Arabic (normalised forms)
  'في', 'من', 'على', 'الى', 'عن', 'مع', 'او', 'و', 'ان', 'اللي', 'ده', 'دي', 'كل', 'بس', 'مش', 'لو',
  'هو', 'هي', 'انت', 'ما', 'لا', 'حاجه', 'فيديو', 'موجه'
]);

/** Lower-case, strip Arabic diacritics/tatweel, unify letter variants, drop punctuation, squeeze spaces. */
export function normalize(text) {
  return String(text ?? '')
    .normalize('NFKC')
    .toLowerCase()
    .replace(AR_DIACRITICS, '')
    .replace(TATWEEL, '')
    .replace(/[إأآٱ]/g, 'ا')
    .replace(/ى/g, 'ي')
    .replace(/ة/g, 'ه')
    .replace(/ؤ/g, 'و')
    .replace(/ئ/g, 'ي')
    .replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)))
    .replace(/[^\p{L}\p{N}\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

/** Content tokens: normalised words minus stop words and 1-letter noise; light English stemming. */
export function tokens(text) {
  return normalize(text)
    .split(' ')
    .filter((w) => w.length > 1 && !STOP.has(w))
    .map(stem)
    .filter((w) => w.length > 1 && !STOP.has(w));
}

function stem(w) {
  if (/^[\u0600-\u06FF]+$/.test(w)) return w.length > 4 ? w.replace(/^(وال|بال|فال|كال|ال)/, '') : w;
  if (!/^[a-z]+$/.test(w) || w.length < 5) return w;
  return w.replace(/(ing|ed|es|s)$/, '');
}

/** Character trigrams over the normalised text (spaces kept as boundaries); robust to word order and typos. */
export function trigrams(text) {
  const s = ` ${normalize(text)} `;
  const out = new Set();
  for (let i = 0; i + 3 <= s.length; i++) out.add(s.slice(i, i + 3));
  return out;
}

export function jaccard(a, b) {
  const A = a instanceof Set ? a : new Set(a);
  const B = b instanceof Set ? b : new Set(b);
  if (A.size === 0 && B.size === 0) return 1;
  let inter = 0;
  for (const x of A) if (B.has(x)) inter++;
  return inter / (A.size + B.size - inter);
}

/** Overlap coefficient: how much of the smaller set sits inside the larger one. */
export function overlap(a, b) {
  const A = a instanceof Set ? a : new Set(a);
  const B = b instanceof Set ? b : new Set(b);
  const m = Math.min(A.size, B.size);
  if (m === 0) return 0;
  let inter = 0;
  for (const x of A) if (B.has(x)) inter++;
  return inter / m;
}

/** 0..1 similarity blending word-set and trigram-set Jaccard; no embeddings, no network. */
export function similarity(a, b) {
  const tw = jaccard(new Set(tokens(a)), new Set(tokens(b)));
  const tg = jaccard(trigrams(a), trigrams(b));
  return Math.round((0.5 * tw + 0.5 * tg) * 1000) / 1000;
}

/** Stable short id from normalised content: identical ideas written differently collapse to one hash. */
export function textHash(text) {
  const canon = [...new Set(tokens(text))].sort().join(' ');
  return createHash('sha256').update(canon).digest('hex').slice(0, 12);
}

/** Top-n distinctive keywords (frequency, longer words first on ties) for search queries. */
export function keywords(text, n = 4) {
  const freq = new Map();
  for (const t of tokens(text)) freq.set(t, (freq.get(t) ?? 0) + 1);
  return [...freq.entries()]
    .sort((x, y) => y[1] - x[1] || y[0].length - x[0].length || (x[0] < y[0] ? -1 : 1))
    .slice(0, n)
    .map(([w]) => w);
}

export function slugify(text, max = 40) {
  const s = normalize(text).replace(/[^a-z0-9 ]/g, '').trim().replace(/\s+/g, '-');
  return (s || 'idea').slice(0, max).replace(/-+$/, '');
}
