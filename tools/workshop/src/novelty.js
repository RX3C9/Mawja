// Novelty checker: looks for prior art on GitHub, F-Droid, arXiv and competitor release notes,
// then decides novel / evolve / reject. Parsers are pure (unit-tested); fetching is injectable.
import { keywords, tokens, trigrams, jaccard, normalize } from './text.js';

export const EXISTS_AT = 0.42; // prior-art score at/above which the idea "exists in some form"

export function searchTerms(idea, n = 4) {
  return keywords([idea.title, idea.title, idea.pitch].filter(Boolean).join(' '), n);
}

/** GitHub search query string (repositories). */
export function githubQuery(idea) {
  return `${searchTerms(idea).join(' ')} in:name,description,readme`;
}

// ---------- parsers (pure) ----------

export function parseGithubRepos(json) {
  return (json?.items ?? []).slice(0, 15).map((r) => ({
    source: 'github',
    name: r.full_name,
    url: r.html_url,
    text: [r.name, r.description, (r.topics ?? []).join(' ')].filter(Boolean).join(' '),
    stars: r.stargazers_count ?? 0
  }));
}

export function parseGithubIssues(json) {
  return (json?.items ?? []).slice(0, 15).map((i) => ({
    source: 'github-issue',
    name: i.repository_url ? i.repository_url.split('/repos/')[1] + '#' + i.number : `#${i.number}`,
    url: i.html_url,
    text: [i.title, String(i.body ?? '').slice(0, 400)].join(' ')
  }));
}

/** search.f-droid.org JSON: { apps: [{ name, summary, url }] } (older shape: { results: [...] }). */
export function parseFdroid(json) {
  const list = json?.apps ?? json?.results ?? [];
  return list.slice(0, 15).map((a) => ({
    source: 'f-droid',
    name: a.name ?? a.title ?? a.packageName,
    url: a.url ?? (a.packageName ? `https://f-droid.org/packages/${a.packageName}/` : 'https://f-droid.org'),
    text: [a.name, a.summary, a.description].filter(Boolean).join(' ')
  }));
}

/** arXiv Atom feed -> entries. Regex-based: no XML dependency. */
export function parseArxiv(xml) {
  const out = [];
  const re = /<entry>([\s\S]*?)<\/entry>/g;
  let m;
  while ((m = re.exec(String(xml ?? ''))) && out.length < 10) {
    const e = m[1];
    const pick = (tag) => (e.match(new RegExp(`<${tag}[^>]*>([\\s\\S]*?)</${tag}>`)) ?? [, ''])[1].replace(/\s+/g, ' ').trim();
    out.push({ source: 'arxiv', name: pick('title'), url: pick('id'), text: `${pick('title')} ${pick('summary').slice(0, 500)}` });
  }
  return out;
}

const BOILER = /(licen[cs]e|readme|checksum|sha-?256|installation instructions|discord|donate|full changelog|new contributors|what'?s changed|release highlights)/i;

/** GitHub releases JSON -> one entry per bullet line, so a single matching bullet is detectable. */
export function parseReleases(json, competitor) {
  const out = [];
  const all = (Array.isArray(json) ? json : []).filter((r) => !r.draft);
  const stable = all.filter((r) => !r.prerelease && !/nightly/i.test(`${r.tag_name} ${r.name}`));
  for (const rel of (stable.length ? stable : all).slice(0, 8)) {
    const lines = String(rel.body ?? '').split(/\r?\n/)
      .map((l) => l.replace(/!\[[^\]]*\]\([^)]*\)/g, '').replace(/^[\s*\-+#>]+/, '').trim())
      .filter((l) => l.length > 12 && /[A-Za-z\u0600-\u06FF]{3,}/.test(l) && !/^(<|\||https?:\/\/\S+$)/.test(l) && !BOILER.test(l));
    for (const l of lines.slice(0, 60)) {
      out.push({ source: 'competitor', competitor, name: `${competitor} ${rel.tag_name ?? rel.name ?? ''}`.trim(), url: rel.html_url, date: rel.published_at ?? null, text: l.replace(/\[([^\]]*)\]\([^)]*\)/g, '$1').replace(/\(#?\d+\)/g, '').slice(0, 300) });
    }
  }
  return out;
}

/** Any HTML page (store listing, changelog) -> readable text chunks. */
export function htmlToText(html) {
  return String(html ?? '')
    .replace(/<script[\s\S]*?<\/script>/gi, ' ')
    .replace(/<style[\s\S]*?<\/style>/gi, ' ')
    .replace(/<br\s*\/?>|<\/(p|li|div|h\d)>/gi, '\n')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&nbsp;/g, ' ')
    .split(/\n+|\s•\s?/).map((s) => s.replace(/^[•\s]+/, '').replace(/\s+/g, ' ').trim()).filter((s) => s.length > 12);
}

/** Store listing / changelog page. `marker` (regex source) starts reading at e.g. "What's new". */
export function parsePage(html, competitor, url, marker) {
  let h = String(html ?? '');
  if (marker) {
    const m = h.match(new RegExp(marker, 'i'));
    if (m) h = h.slice(m.index + m[0].length, m.index + m[0].length + 5000);
  }
  return htmlToText(h).slice(0, 200).map((t) => ({ source: 'competitor', competitor, name: competitor, url, text: t.slice(0, 300) }));
}

// ---------- assessment (pure) ----------

/**
 * Prior-art score for one hit: how much of the idea's distinctive vocabulary the hit covers,
 * blended with trigram similarity. 0..1.
 */
export function priorArtScore(idea, hit) {
  const kws = new Set(keywords([idea.title, idea.pitch].filter(Boolean).join(' '), 8));
  const ht = new Set(tokens(hit.text ?? ''));
  if (kws.size === 0 || ht.size === 0) return 0;
  let inside = 0;
  for (const k of kws) if (ht.has(k)) inside++;
  const containment = inside / kws.size;
  const tg = jaccard(trigrams(`${idea.title} ${idea.pitch}`), trigrams(hit.text ?? ''));
  return Math.round((0.75 * containment + 0.25 * Math.min(1, tg * 2)) * 1000) / 1000;
}

/** Decide from hits. Returns { verdict: 'novel'|'evolve'|'reject', maxSimilarity, nearest[] }. */
export function assessNovelty(idea, hits, { roundsLeft = 0 } = {}) {
  const scored = hits
    .filter((h) => normalize(h.text).length > 0)
    .map((h) => ({ ...h, score: priorArtScore(idea, h) }))
    .sort((a, b) => b.score - a.score);
  const maxSimilarity = scored[0]?.score ?? 0;
  const nearest = scored.slice(0, 3).map(({ source, name, url, score, text }) => ({ source, name, url, score, text: String(text).slice(0, 160) }));
  let verdict = 'novel';
  if (maxSimilarity >= EXISTS_AT) verdict = roundsLeft > 0 ? 'evolve' : 'reject';
  return { verdict, maxSimilarity, nearest };
}

// ---------- fetching (side effects, injectable) ----------

export async function gatherPriorArt(idea, { http, config, competitorHits = [] }) {
  const terms = searchTerms(idea);
  const q = encodeURIComponent(terms.join(' '));
  const jobs = [
    http.json(`https://api.github.com/search/repositories?per_page=15&q=${encodeURIComponent(githubQuery(idea))}`, { github: true }).then(parseGithubRepos),
    http.json(`https://api.github.com/search/issues?per_page=15&q=${encodeURIComponent(terms.join(' ') + ' is:issue')}`, { github: true }).then(parseGithubIssues),
    http.json(`${config.fdroidSearch}${q}`).then(parseFdroid),
    http.text(`https://export.arxiv.org/api/query?max_results=8&search_query=${encodeURIComponent('all:' + terms.slice(0, 3).join(' AND all:'))}`).then(parseArxiv)
  ];
  const settled = await Promise.allSettled(jobs);
  const hits = settled.flatMap((s) => (s.status === 'fulfilled' ? s.value : []));
  const errors = settled.filter((s) => s.status === 'rejected').map((s) => String(s.reason?.message ?? s.reason).slice(0, 120));
  return { hits: hits.concat(competitorHits), errors, sourcesOk: settled.length - errors.length };
}
