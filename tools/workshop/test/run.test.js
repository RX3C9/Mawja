import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanIdea, safePrototypeFiles, parseArgs, loadConfig } from '../src/run.js';
import { parseDecision } from '../src/github.js';
import { groupCrashes, crashSignature, summarizeCompetitor } from '../src/radar.js';
import { extractJson } from '../src/gemini.js';
import { redact } from '../src/http.js';

test('cleanIdea fixes category/difficulty and adds a slug', () => {
  const i = cleanIdea({ title: '  Hum   to rewind ', pitch: 'p'.repeat(30), category: 'AI ', difficulty: 'insane', ratings: { novelty: '90' } });
  assert.equal(i.title, 'Hum to rewind');
  assert.equal(i.category, 'ai');
  assert.equal(i.difficulty, 'medium');
  assert.equal(i.ratings.novelty, 90);
  assert.equal(i.slug, 'hum-to-rewind');
  assert.equal(cleanIdea({ title: 'x', category: 'weird' }).category, 'ai');
});

test('prototype files are jailed to prototypes/workshop/<slug>/ and never Flow-named', () => {
  const f = safePrototypeFiles([
    { path: '../../app/src/Evil.kt', content: 'a' },
    { path: 'FlowThing.kt', content: 'b' },
    { path: 'src/Hum.kt', content: 'c' },
    { path: '.env', content: 'd' },
    { path: 'x.kt', content: 5 }
  ], 'hum');
  assert.deepEqual(f.map((x) => x.path), ['prototypes/workshop/hum/Evil.kt', 'prototypes/workshop/hum/Hum.kt']);
  assert.deepEqual(safePrototypeFiles(null, 'x'), []);
});

test('issue decisions are parsed from the dashboard title format', () => {
  assert.deepEqual(parseDecision({ number: 4, title: '[workshop:approve] w-1a2b3c4d5e6f — Hum to rewind', body: 'go\n---\nfooter' }), { action: 'approve', id: 'w-1a2b3c4d5e6f', issue: 4, note: 'go' });
  assert.equal(parseDecision({ title: '[Workshop:EVOLVE] seed-phone-theatre' }).action, 'evolve');
  assert.equal(parseDecision({ title: 'App crashes' }), null);
});

test('crash radar groups by exception + first app frame', () => {
  const trace = 'java.lang.IllegalStateException: boom\n  at app.mawja.player.PlayerScreen.render(PlayerScreen.kt:10)';
  const issues = [
    { number: 1, title: 'Crash on play', body: trace, state: 'open', labels: [{ name: 'bug' }] },
    { number: 2, title: 'App closes when playing', body: trace, state: 'open', labels: [] },
    { number: 3, title: 'Feature: dark mode', body: 'please', state: 'open', labels: [{ name: 'enhancement' }] },
    { number: 4, title: 'ANR when downloading', body: '', state: 'closed', labels: [] }
  ];
  const g = groupCrashes(issues);
  assert.equal(g[0].signature, 'IllegalStateException @ PlayerScreen.render');
  assert.equal(g[0].count, 2);
  assert.equal(g.length, 2);
  assert.equal(crashSignature({ title: 'ANR on start' }), 'ANR');
});

test('competitor summary drops boilerplate lines', () => {
  const s = summarizeCompetitor('Seal', [{ name: 'Seal v2', text: "What's Changed", date: 'd', url: 'u' }, { name: 'Seal v2', text: 'Added cookies import' }]);
  assert.deepEqual(s.highlights, ['Added cookies import']);
  assert.equal(s.version, 'v2');
});

test('extractJson handles fences and chatter', () => {
  assert.deepEqual(extractJson('```json\n[{"a":1}]\n```'), [{ a: 1 }]);
  assert.deepEqual(extractJson('Sure! {"a":2} hope that helps'), { a: 2 });
  assert.throws(() => extractJson('no json'));
});

test('redact hides key-like query values', () => {
  assert.equal(redact('https://x/y?key=SECRET&q=1'), 'https://x/y?key=***&q=1');
});

test('one-line retarget: --repo / WORKSHOP_REPO override the config', () => {
  assert.equal(loadConfig({}, {}).repo, 'RX3C9/Mawja');
  assert.equal(loadConfig({ WORKSHOP_REPO: 'RX3C9/Kashif' }, {}).repo, 'RX3C9/Kashif');
  assert.equal(loadConfig({}, parseArgs(['--repo', 'a/b'])).repo, 'a/b');
  assert.ok(parseArgs(['--dry-run', '--offline']).offline);
});

test('mergeSeeds adds only new seed ideas and keeps live records', async () => {
  const { mergeSeeds } = await import('../src/run.js');
  const { emptyMemory, upsertIdea } = await import('../src/memory.js');
  const live = emptyMemory();
  upsertIdea(live, { id: 'seed-a', seed: true, status: 'approved', title: 'Draw the scene', pitch: 'Draw what you remember and find that moment in any video you watched.' });
  const seeds = emptyMemory();
  seeds.ideas = [
    { id: 'seed-a', seed: true, status: 'seed', title: 'Draw the scene', pitch: 'Draw what you remember and find that moment in any video you watched.' },
    { id: 'seed-b', seed: true, status: 'seed', title: 'Phone theatre', pitch: 'Three phones in a room become one surround system for the same video.' },
    { id: 'w-x', status: 'proposed', title: 'Not a seed', pitch: 'Should never be copied over from the repository copy of memory.' }
  ];
  seeds.radar.checkedAt = 'yesterday';
  assert.equal(mergeSeeds(live, seeds, 'now'), 1);
  assert.equal(live.ideas.find((i) => i.id === 'seed-a').status, 'approved');
  assert.ok(live.ideas.some((i) => i.id === 'seed-b'));
  assert.equal(live.radar.checkedAt, 'yesterday');
});
