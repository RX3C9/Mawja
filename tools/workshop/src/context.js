// Reads what the workshop should know about the target repo: a code summary, recent changes and open issues.
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

function git(root, args) {
  try { return execFileSync('git', ['-C', root, ...args], { encoding: 'utf8', maxBuffer: 32 << 20, stdio: ['ignore', 'pipe', 'ignore'] }); } catch { return ''; }
}

/** File counts per top-level module and language: a cheap, honest "what is this codebase". */
export function summarizeFiles(paths) {
  const mods = new Map();
  for (const p of paths) {
    if (!p) continue;
    const mod = p.includes('/') ? p.split('/')[0] : '(root)';
    const ext = (p.match(/\.([a-z0-9]+)$/i)?.[1] ?? 'other').toLowerCase();
    const m = mods.get(mod) ?? { files: 0, exts: new Map() };
    m.files++;
    m.exts.set(ext, (m.exts.get(ext) ?? 0) + 1);
    mods.set(mod, m);
  }
  return [...mods.entries()]
    .sort((a, b) => b[1].files - a[1].files)
    .slice(0, 14)
    .map(([mod, m]) => `${mod}: ${m.files} files (${[...m.exts.entries()].sort((a, b) => b[1] - a[1]).slice(0, 4).map(([e, n]) => `${e} ${n}`).join(', ')})`)
    .join('\n');
}

/** Feature-ish names from Kotlin screens/view models, so the model knows what already exists. */
export function featureNames(paths, n = 60) {
  const names = new Set();
  for (const p of paths) {
    const m = p.match(/\/([A-Z][A-Za-z0-9]+?)(Screen|ViewModel|Manager|Engine|Service)\.kt$/);
    if (m) names.add(m[1]);
  }
  return [...names].slice(0, n).join(', ');
}

export function readContext(root, { issues = [] } = {}) {
  const files = git(root, ['ls-files']).split('\n').filter(Boolean);
  const log = git(root, ['log', '-40', '--no-merges', '--format=- %s']).trim();
  let changelog = '';
  for (const f of ['CHANGELOG.md', 'release-notes.md']) {
    const p = join(root, f);
    if (existsSync(p)) { changelog = readFileSync(p, 'utf8').slice(0, 1800); break; }
  }
  const summary = `${summarizeFiles(files)}\nExisting features (from class names): ${featureNames(files)}`;
  const changes = [log, changelog && `Changelog excerpt:\n${changelog}`].filter(Boolean).join('\n').slice(0, 4500);
  const issueText = issues.slice(0, 25).map((i) => `- #${i.number} ${i.title}`).join('\n');
  return { summary: summary.slice(0, 3500), changes, issues: issueText, fileCount: files.length };
}
