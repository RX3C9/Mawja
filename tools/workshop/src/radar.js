// Competitor radar (what rivals shipped) and crash radar (what breaks most for users).
import { parseReleases, parsePage } from './novelty.js';
import { normalize } from './text.js';

/** One radar card per competitor: newest version, date and the top highlights. */
export function summarizeCompetitor(name, entries, url) {
  const first = entries[0];
  return {
    name,
    version: first?.name?.replace(name, '').trim() || null,
    date: first?.date ?? null,
    url: first?.url ?? url ?? null,
    highlights: [...new Set(entries.map((e) => e.text))].filter((t) => !/^(full changelog|what'?s changed|new contributors)/i.test(t)).slice(0, 5)
  };
}

export async function competitorRadar(http, competitors) {
  const cards = [];
  const hits = [];
  for (const c of competitors) {
    try {
      let entries;
      if (c.type === 'github') entries = parseReleases(await http.json(`https://api.github.com/repos/${c.repo}/releases?per_page=5`), c.name);
      else entries = parsePage(await http.text(c.url, { github: false, headers: { 'Accept-Language': 'en' } }), c.name, c.url, c.marker).slice(0, 40);
      hits.push(...entries);
      cards.push(summarizeCompetitor(c.name, entries, c.url ?? `https://github.com/${c.repo}/releases`));
    } catch (e) {
      cards.push({ name: c.name, error: String(e.message).slice(0, 100), url: c.url ?? `https://github.com/${c.repo}/releases`, highlights: [] });
    }
  }
  return { cards, hits };
}

const EXC_RE = /\b((?:[a-z][\w]*\.)+)?([A-Z][A-Za-z0-9]*(?:Exception|Error))\b/;
const FRAME_RE = /at\s+((?:app\.mawja|com\.|org\.)[\w.$]+)\(/;

/** Crash signature: exception class + first app frame, or a normalised title when there's no trace. */
export function crashSignature(issue) {
  const text = `${issue.title ?? ''}\n${issue.body ?? ''}`;
  const exc = text.match(EXC_RE)?.[2];
  const frame = text.match(FRAME_RE)?.[1]?.split('.').slice(-2).join('.');
  if (exc) return frame ? `${exc} @ ${frame}` : exc;
  if (/\banr\b|not responding/i.test(text)) return 'ANR';
  return normalize(issue.title).split(' ').slice(0, 6).join(' ');
}

export function isCrashIssue(issue, labels = ['crash', 'bug']) {
  const ls = (issue.labels ?? []).map((l) => String(l.name ?? l).toLowerCase());
  const text = `${issue.title ?? ''}\n${issue.body ?? ''}`;
  if (EXC_RE.test(text) && FRAME_RE.test(text)) return true; // a pasted stack trace
  return ls.some((l) => labels.includes(l)) || /\b(crash|crashes|crashed|anr|exception|force close|يقفل|بيقفل|كراش|بيقع)\b/i.test(`${issue.title} ${String(issue.body ?? '').slice(0, 500)}`);
}

/** Group crash issues by signature, most reports first. */
export function groupCrashes(issues, labels) {
  const groups = new Map();
  for (const i of issues) {
    if (!isCrashIssue(i, labels)) continue;
    const sig = crashSignature(i);
    const g = groups.get(sig) ?? { signature: sig, count: 0, open: 0, issues: [] };
    g.count++;
    if (i.state !== 'closed') g.open++;
    g.issues.push({ number: i.number, title: i.title, url: i.html_url, state: i.state });
    groups.set(sig, g);
  }
  return [...groups.values()].sort((a, b) => b.open - a.open || b.count - a.count).slice(0, 10).map((g) => ({ ...g, issues: g.issues.slice(0, 5) }));
}
