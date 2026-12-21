#!/usr/bin/env node
// Inventor Workshop run: context -> invent -> dedupe -> critic -> novelty (evolve/reject) -> score -> memory
// -> draft prototype PRs (when the token can write) + competitor and crash radar.
//
//   node tools/workshop/src/run.js [--dry-run] [--offline] [--memory path] [--repo owner/name]
//
// Env: GEMINI_API_KEY (free key), GITHUB_TOKEN (Actions token), WORKSHOP_REPO, WORKSHOP_DRY_RUN=1.
// Secrets are read from env only and never printed.
import { readFileSync, writeFileSync, mkdirSync, appendFileSync } from 'node:fs';
import { dirname, join, resolve, normalize as normPath } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';
import { createHttp } from './http.js';
import { createGemini } from './gemini.js';
import { readContext } from './context.js';
import { loadMemory, saveMemory, upsertIdea, findDuplicate, lessons, applyDecisions } from './memory.js';
import { critique } from './critic.js';
import { gatherPriorArt, assessNovelty } from './novelty.js';
import { scoreIdea, qualifiesForPrototype, byScore } from './scoring.js';
import { competitorRadar, groupCrashes } from './radar.js';
import { listIssues, parseDecision, openDraftPR } from './github.js';
import { SYSTEM, inventPrompt, evolvePrompt, critiquePrompt, prototypePrompt } from './prompts.js';
import { slugify, textHash } from './text.js';

const HERE = dirname(fileURLToPath(import.meta.url));

export function parseArgs(argv) {
  const a = { dryRun: false, offline: false, memory: null, repo: null, seed: null };
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--dry-run') a.dryRun = true;
    else if (argv[i] === '--offline') a.offline = true;
    else if (argv[i] === '--memory') a.memory = argv[++i];
    else if (argv[i] === '--repo') a.repo = argv[++i];
    else if (argv[i] === '--seed') a.seed = argv[++i];
  }
  return a;
}

export function loadConfig(env = process.env, args = {}) {
  const cfg = JSON.parse(readFileSync(join(HERE, '..', 'workshop.config.json'), 'utf8'));
  cfg.repo = args.repo || env.WORKSHOP_REPO || cfg.repo;
  return cfg;
}

const CATS = ['design', 'performance', 'download', 'ai', 'security'];

/** Clean one model idea into our record shape (drops unknown fields, fixes category, adds slug). */
export function cleanIdea(raw, categories = CATS) {
  const cat = String(raw?.category ?? '').toLowerCase().trim();
  const str = (v, n) => String(v ?? '').replace(/\s+/g, ' ').trim().slice(0, n);
  const idea = {
    title: str(raw?.title, 90),
    titleAr: str(raw?.titleAr, 90),
    pitch: str(raw?.pitch, 500),
    pitchAr: str(raw?.pitchAr, 500),
    category: categories.includes(cat) ? cat : 'ai',
    how: str(raw?.how, 900),
    whyNew: str(raw?.whyNew, 400),
    difficulty: ['easy', 'medium', 'hard'].includes(raw?.difficulty) ? raw.difficulty : 'medium',
    ratings: { novelty: Number(raw?.ratings?.novelty) || 0, usefulness: Number(raw?.ratings?.usefulness) || 0, feasibility: Number(raw?.ratings?.feasibility) || 0 }
  };
  idea.slug = slugify(idea.title);
  return idea;
}

/** Bring seed ideas (seed: true) from the repo's copy into the live memory; never overwrite live records. */
export function mergeSeeds(memory, seedMemory, now) {
  let n = 0;
  for (const s of seedMemory.ideas ?? []) {
    if (!s.seed || memory.ideas.some((i) => i.id === s.id)) continue;
    if (upsertIdea(memory, { ...s }, now).added) n++;
  }
  if (!memory.radar?.checkedAt && seedMemory.radar?.checkedAt) memory.radar = seedMemory.radar;
  return n;
}

/** Prototype files may only land in prototypes/workshop/<slug>/ and never under a Flow* name. */
export function safePrototypeFiles(files, slug) {
  const base = `prototypes/workshop/${slug}/`;
  return (Array.isArray(files) ? files : []).slice(0, 3).flatMap((f) => {
    const name = String(f?.path ?? '').split('/').pop().replace(/[^A-Za-z0-9._-]/g, '');
    if (!name || name.startsWith('.') || /^Flow/i.test(name) || typeof f.content !== 'string') return [];
    const path = normPath(base + name);
    if (!path.startsWith(base)) return [];
    return [{ path, content: f.content.slice(0, 20000) }];
  });
}

function repoRoot() {
  try { return execFileSync('git', ['rev-parse', '--show-toplevel'], { encoding: 'utf8', cwd: HERE }).trim(); } catch { return resolve(HERE, '..', '..', '..'); }
}

export async function main(argv = process.argv.slice(2), env = process.env) {
  const args = parseArgs(argv);
  const cfg = loadConfig(env, args);
  const root = repoRoot();
  const memPath = resolve(root, args.memory || cfg.memoryPath);
  const token = env.GITHUB_TOKEN || '';
  let dryRun = args.dryRun || env.WORKSHOP_DRY_RUN === '1' || !token;
  const log = (...m) => console.log('[workshop]', ...m);
  const http = createHttp({ githubToken: token, searchGapMs: Number(env.WORKSHOP_SEARCH_GAP_MS ?? 2300), log: env.WORKSHOP_VERBOSE ? log : () => {} });
  const gemini = args.offline ? null : createGemini({ apiKey: env.GEMINI_API_KEY, http, models: [cfg.model, ...(cfg.fallbackModels ?? [])] });
  const now = new Date().toISOString();
  const run = { at: now, target: cfg.repo, dryRun, added: 0, rejected: 0, evolved: 0, duplicates: 0, prototypes: [], notes: [] };

  const memory = loadMemory(memPath, cfg.repo);
  memory.target = cfg.repo;
  if (args.seed) run.seeded = mergeSeeds(memory, loadMemory(resolve(root, args.seed), cfg.repo), now);
  log(`target ${cfg.repo}, memory ${memory.ideas.length} ideas, ${dryRun ? 'dry-run' : 'live'}${gemini ? '' : ', no model'}`);

  // 1. Issues: owner decisions + crash reports.
  let issues = [];
  if (!args.offline) {
    try { issues = await listIssues(http, cfg.repo); } catch (e) { run.notes.push(`issues unavailable: ${e.status ?? ''}`.trim()); }
  }
  const changed = applyDecisions(memory, issues.map(parseDecision).filter(Boolean));
  if (changed.length) log(`applied ${changed.length} decisions from issues`);

  // 2. Radar.
  let competitorHits = [];
  if (!args.offline) {
    const radar = await competitorRadar(http, cfg.competitors ?? []);
    competitorHits = radar.hits;
    memory.radar.competitors = radar.cards;
    memory.radar.crashes = groupCrashes(issues, cfg.crashLabels);
    memory.radar.checkedAt = now;
  }

  const context = readContext(root, { issues: issues.filter((i) => i.state === 'open' && !parseDecision(i)) });

  if (!gemini) {
    run.notes.push(args.offline ? 'offline run: radar and memory only' : 'GEMINI_API_KEY not set: radar only, no new inventions');
    return finish();
  }

  // 3. Competitor radar: one line per rival on how Mawja can do better.
  try {
    const cards = memory.radar.competitors.filter((c) => c.highlights?.length);
    if (cards.length) {
      const { data } = await gemini.generate(`For each competitor update, write ONE short line (English) and ONE short line (Egyptian Arabic) on how ${cfg.product.name} could do something better and different, legally and for free.
${JSON.stringify(cards.map((c) => ({ name: c.name, highlights: c.highlights })))}
Return JSON array [{"name": "...", "better": "...", "betterAr": "..."}]`, { system: SYSTEM, temperature: 0.6 });
      for (const row of [].concat(data)) {
        const card = memory.radar.competitors.find((c) => c.name === row?.name);
        if (card) { card.better = String(row.better ?? '').slice(0, 240); card.betterAr = String(row.betterAr ?? '').slice(0, 240); }
      }
    }
    for (const crash of memory.radar.crashes.slice(0, 5)) {
      if (crash.fix) continue;
      const { data } = await gemini.generate(`An Android app (Kotlin) gets this crash in several user reports: "${crash.signature}". Report titles: ${JSON.stringify(crash.issues.map((i) => i.title))}.
Code layout: ${context.summary.slice(0, 1200)}
Suggest the most likely cause and a ready-to-apply fix in 2-3 sentences. Return JSON {"fix": "..."}`, { system: SYSTEM, temperature: 0.3 });
      crash.fix = String(data?.fix ?? '').slice(0, 600);
    }
  } catch (e) { run.notes.push(`radar advice failed: ${e.status ?? e.message}`.slice(0, 120)); }

  // 4. Invent.
  let raw = [];
  try {
    const { model, data } = await gemini.generate(inventPrompt({ product: cfg.product, context, lessons: lessons(memory), competitorNews: memory.radar.competitors.flatMap((c) => c.highlights.slice(0, 2).map((h) => `${c.name}: ${h}`)).join('\n'), crashes: memory.radar.crashes.map((c) => `${c.signature} (${c.count})`).join('\n'), count: cfg.ideasPerRun, categories: cfg.categories }), { system: SYSTEM });
    raw = [].concat(data).slice(0, cfg.ideasPerRun);
    run.model = model;
  } catch (e) {
    run.notes.push(`invent failed: ${e.status ?? e.message}`.slice(0, 120));
    return finish();
  }
  let ideas = raw.map((r) => cleanIdea(r, cfg.categories)).filter((i) => i.title && i.pitch);

  // 5. Memory dedupe before spending searches.
  ideas = ideas.filter((i) => {
    const d = findDuplicate(memory, i);
    if (d) { d.match.seenCount = (d.match.seenCount ?? 1) + 1; run.duplicates++; return false; }
    return true;
  });

  // 6. Model critic (batch) + rule critic.
  let modelCrit = [];
  try { modelCrit = [].concat((await gemini.generate(critiquePrompt(ideas), { system: SYSTEM, temperature: 0.2 })).data); } catch { run.notes.push('model critic unavailable, rules only'); }

  for (let n = 0; n < ideas.length; n++) {
    let idea = ideas[n];
    let crit = critique(idea, modelCrit.find((c) => c?.n === n));
    let novelty = { verdict: 'novel', maxSimilarity: 0, nearest: [] };
    let sourcesOk = 0;
    let rounds = cfg.evolveRounds ?? 2;
    const lineage = [];
    while (crit.verdict === 'pass') {
      const pa = await gatherPriorArt(idea, { http, config: cfg, competitorHits });
      sourcesOk = pa.sourcesOk;
      novelty = assessNovelty(idea, pa.hits, { roundsLeft: rounds });
      if (novelty.verdict !== 'evolve') break;
      rounds--;
      try {
        const { data } = await gemini.generate(evolvePrompt(idea, novelty.nearest), { system: SYSTEM });
        lineage.push(idea.title);
        idea = cleanIdea(Array.isArray(data) ? data[0] : data, cfg.categories);
        run.evolved++;
        crit = critique(idea);
        if (findDuplicate(memory, idea)) { crit = { verdict: 'reject', reasons: ['Evolved into an idea we already have.'], penalty: 0, flags: ['duplicate'] }; }
      } catch { novelty.verdict = 'reject'; break; }
    }
    const rejected = crit.verdict === 'reject' || novelty.verdict === 'reject';
    const rec = {
      ...idea,
      id: `w-${textHash(`${idea.title}. ${idea.pitch}`)}`,
      status: rejected ? 'rejected' : 'proposed',
      autoRejected: rejected || undefined,
      evolvedFrom: lineage.length ? lineage : undefined,
      scores: scoreIdea(idea.ratings, { maxSimilarity: novelty.maxSimilarity, penalty: crit.penalty }),
      novelty: { maxSimilarity: novelty.maxSimilarity, nearest: novelty.nearest, sourcesChecked: sourcesOk },
      critic: { flags: crit.flags, reasons: crit.reasons.slice(0, 6) },
      model: run.model,
      createdAt: now
    };
    if (novelty.verdict === 'reject') rec.critic.reasons.unshift('Exists already in some form (prior art below) and could not be evolved into something new.');
    if (sourcesOk === 0 && !rejected) rec.critic.reasons.push('Novelty unverified: no prior-art source answered this run.');
    const res = upsertIdea(memory, rec, now);
    if (res.added) { if (rejected) run.rejected++; else run.added++; } else run.duplicates++;
  }

  // 7. Draft prototypes.
  const candidates = memory.ideas.filter((i) => qualifiesForPrototype(i, cfg.prototypeThreshold)).sort(byScore).slice(0, cfg.maxPrototypesPerRun ?? 1);
  for (const idea of candidates) {
    idea.slug = idea.slug || slugify(idea.title);
    try {
      const { data } = await gemini.generate(prototypePrompt(idea, context), { system: SYSTEM, temperature: 0.4 });
      const files = safePrototypeFiles(data?.files, idea.slug);
      if (!files.length) { run.notes.push(`prototype for ${idea.id}: no usable files`); continue; }
      files.push({ path: `prototypes/workshop/${idea.slug}/README.md`, content: `# ${idea.title} · ${idea.titleAr}\n\n${idea.pitch}\n\n${idea.pitchAr}\n\n## How\n${idea.how}\n\n## Notes\n${String(data?.notes ?? '').slice(0, 2000)}\n\nWorkshop idea \`${idea.id}\`, score ${idea.scores.total}. Draft only: nothing here is wired into the app until the owner approves.\n` });
      const body = `Inventor Workshop draft prototype for **${idea.title}** (${idea.titleAr}).\n\nScore ${idea.scores.total} (novelty ${idea.scores.novelty}, usefulness ${idea.scores.usefulness}, feasibility ${idea.scores.feasibility}).\n\n${idea.pitch}\n\nFiles live under \`prototypes/workshop/${idea.slug}/\` only. Approve, reject or evolve from the workshop dashboard.`;
      if (dryRun) {
        const out = join(env.WORKSHOP_OUT || join(HERE, '..', 'out'), idea.slug);
        mkdirSync(out, { recursive: true });
        for (const f of files) writeFileSync(join(out, f.path.split('/').pop()), f.content);
        idea.prototype = { dryRun: true, files: files.map((f) => f.path), at: now };
        run.prototypes.push(`${idea.id} (dry-run)`);
      } else {
        try {
          const pr = await openDraftPR(http, cfg.repo, { slug: idea.slug, title: idea.title, body, files });
          idea.prototype = { url: pr.url, branch: pr.branch, at: now };
          idea.status = idea.status === 'approved' ? 'approved' : 'prototyped';
          run.prototypes.push(`${idea.id} ${pr.url}`);
        } catch (e) {
          if ([401, 403, 404].includes(e.status)) { dryRun = true; run.dryRun = true; run.notes.push('token cannot write branches/PRs: switched to dry-run'); }
          else run.notes.push(`PR failed for ${idea.id}: ${e.status ?? e.message}`.slice(0, 120));
        }
      }
    } catch (e) { run.notes.push(`prototype gen failed for ${idea.id}: ${e.status ?? e.message}`.slice(0, 120)); }
  }

  return finish();

  function finish() {
    memory.updatedAt = now;
    memory.runs = [...(memory.runs ?? []), run];
    saveMemory(memPath, memory);
    const line = `workshop run: +${run.added} ideas, ${run.rejected} rejected, ${run.evolved} evolved, ${run.duplicates} duplicates, ${run.prototypes.length} prototypes${run.dryRun ? ' (dry-run)' : ''}${run.notes.length ? ' | ' + run.notes.join('; ') : ''}`;
    log(line);
    if (env.GITHUB_STEP_SUMMARY) {
      try { appendFileSync(env.GITHUB_STEP_SUMMARY, `### Inventor Workshop\n\n${line}\n\n${memory.ideas.filter((i) => i.createdAt === now).map((i) => `- **${i.title}** (${i.status}, ${i.scores?.total ?? '-'})`).join('\n')}\n`); } catch { /* summary is optional */ }
    }
    return run;
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch((e) => { console.error('[workshop] fatal:', String(e?.message ?? e).slice(0, 300)); process.exit(1); });
}
