// End-to-end run with every network call mocked: proves the pipeline wiring without secrets or network.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { main } from '../src/run.js';

const fx = (f) => readFileSync(new URL(`./fixtures/${f}`, import.meta.url), 'utf8');
const json = (b, status = 200) => new Response(typeof b === 'string' ? b : JSON.stringify(b), { status, headers: { 'content-type': 'application/json' } });
const gem = (data) => json({ candidates: [{ content: { parts: [{ text: JSON.stringify(data) }] } }] });

const IDEAS = [
  { title: 'Phone theatre', titleAr: 'مسرح الموبايلات', pitch: 'Three phones in one room become a single surround sound system for the same video, each phone one channel.', pitchAr: 'تلات موبايلات = نظام صوت محيطي.', category: 'performance', how: 'Clock sync over local wifi with NSD and an audio offset per device.', whyNew: 'No player does multi-phone surround.', difficulty: 'hard', ratings: { novelty: 96, usefulness: 90, feasibility: 88 } },
  { title: 'Skip sponsored segments', pitch: 'Automatically skip sponsored segments in YouTube videos using crowd-sourced timestamps.', category: 'ai', ratings: { novelty: 90, usefulness: 80, feasibility: 90 } },
  { title: 'Mirror', pitch: 'Re-upload trending videos to our own channel so users can watch them anywhere.', category: 'download', ratings: { novelty: 90, usefulness: 50, feasibility: 90 } }
];

test('full run (mocked): invents, rejects prior art + ToS, writes memory, dry-run prototype', async (t) => {
  const dir = mkdtempSync(join(tmpdir(), 'ws-run-'));
  const mem = join(dir, 'ideas.json');
  const seen = [];
  t.mock.method(globalThis, 'fetch', async (url, opts = {}) => {
    const u = String(url);
    seen.push({ u, headers: opts.headers ?? {} });
    if (u.includes('generativelanguage')) {
      const prompt = JSON.parse(opts.body).contents[0].parts[0].text;
      if (/Invent \d+ new features/.test(prompt)) return gem(IDEAS);
      if (prompt.includes('strict critic')) return gem([{ n: 0, verdict: 'pass' }, { n: 1, verdict: 'pass' }, { n: 2, verdict: 'reject', reasons: ['ToS'] }]);
      if (prompt.includes('already exists in some form')) return gem({ title: 'Sponsor skip by voice', pitch: 'Skip sponsored segments in YouTube videos automatically using crowd-sourced timestamps and voice.', category: 'ai', ratings: { novelty: 60, usefulness: 60, feasibility: 60 } });
      if (prompt.includes('PROTOTYPE')) return gem({ files: [{ path: 'PhoneTheatre.kt', content: '// GPL-3.0\npackage app.mawja.workshop.phonetheatre\n' }], notes: 'wire into player' });
      if (prompt.includes('competitor update')) return gem([{ name: 'NewPipe', better: 'do chapters smarter', betterAr: 'فصول أذكى' }]);
      return gem({ fix: 'check null' });
    }
    if (u.includes('/issues?')) return json([]);
    if (u.includes('/releases')) return json(JSON.parse(fx('releases.json')));
    if (u.includes('/search/repositories')) return json(JSON.parse(fx('github-repos.json')));
    if (u.includes('/search/issues')) return json({ items: [] });
    if (u.includes('f-droid')) return json(JSON.parse(fx('fdroid.json')));
    if (u.includes('arxiv')) return new Response(fx('arxiv.xml'), { status: 200 });
    return new Response('<p>Nothing new here today at all</p>', { status: 200 });
  });
  const run = await main(['--memory', mem], { GEMINI_API_KEY: 'test-key-never-logged', WORKSHOP_SEARCH_GAP_MS: '0', WORKSHOP_OUT: join(dir, 'out') });
  assert.equal(run.dryRun, true, 'no GITHUB_TOKEN => dry-run');
  const m = JSON.parse(readFileSync(mem, 'utf8'));
  const theatre = m.ideas.find((i) => i.title === 'Phone theatre');
  assert.ok(theatre, 'novel idea stored');
  assert.ok(theatre.scores.total >= 85, `score ${theatre.scores.total}`);
  assert.equal(theatre.prototype.dryRun, true);
  assert.ok(existsSync(join(dir, 'out', 'phone-theatre', 'PhoneTheatre.kt')));
  assert.equal(m.ideas.find((i) => i.title === 'Mirror').status, 'rejected');
  assert.ok(m.ideas.filter((i) => /sponsor/i.test(i.title)).every((i) => i.status === 'rejected'), 'prior art rejected after evolve failed');
  assert.ok(run.evolved >= 1);
  assert.equal(m.radar.competitors.find((c) => c.name === 'NewPipe').better, 'do chapters smarter');
  const gemCalls = seen.filter((s) => s.u.includes('generativelanguage'));
  assert.ok(gemCalls.length > 0 && gemCalls.every((s) => !s.u.includes('test-key') && s.headers['x-goog-api-key'] === 'test-key-never-logged'), 'key only in header');
});

test('no key => radar only, memory still written; offline => no network at all', async (t) => {
  const dir = mkdtempSync(join(tmpdir(), 'ws-off-'));
  const mem = join(dir, 'ideas.json');
  const f = t.mock.method(globalThis, 'fetch', async () => { throw new Error('network used'); });
  const run = await main(['--offline', '--memory', mem], {});
  assert.equal(f.mock.callCount(), 0);
  assert.match(run.notes.join(' '), /offline/);
  assert.ok(existsSync(mem));
});
