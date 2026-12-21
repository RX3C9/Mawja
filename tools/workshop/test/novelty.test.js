import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseGithubRepos, parseGithubIssues, parseFdroid, parseArxiv, parseReleases, parsePage, htmlToText, assessNovelty, priorArtScore, githubQuery } from '../src/novelty.js';

const fx = (f) => readFileSync(new URL(`./fixtures/${f}`, import.meta.url), 'utf8');

test('parses GitHub repo search', () => {
  const hits = parseGithubRepos(JSON.parse(fx('github-repos.json')));
  assert.equal(hits.length, 2);
  assert.equal(hits[0].source, 'github');
  assert.match(hits[0].text, /sponsored segments/);
  assert.deepEqual(parseGithubRepos({}), []);
});

test('parses GitHub issue search and skips missing bodies', () => {
  const hits = parseGithubIssues({ items: [{ number: 3, title: 'Idea: hum search', repository_url: 'https://api.github.com/repos/a/b', html_url: 'u' }] });
  assert.equal(hits[0].name, 'a/b#3');
});

test('parses F-Droid search (both shapes)', () => {
  assert.equal(parseFdroid(JSON.parse(fx('fdroid.json')))[0].name, 'Seal');
  assert.equal(parseFdroid({ results: [{ packageName: 'x.y', summary: 's' }] })[0].url, 'https://f-droid.org/packages/x.y/');
});

test('parses arXiv Atom entries with multi-line titles', () => {
  const e = parseArxiv(fx('arxiv.xml'));
  assert.equal(e.length, 2);
  assert.equal(e[0].name, 'Sketch-Based Video Retrieval with On-Device Embeddings');
  assert.equal(e[0].url, 'http://arxiv.org/abs/2401.00001v1');
});

test('parses competitor releases into bullet lines without markdown noise', () => {
  const e = parseReleases(JSON.parse(fx('releases.json')), 'NewPipe');
  assert.ok(e.some((x) => /sleep timer that stops playback at the end of the current chapter/.test(x.text)));
  assert.ok(e.some((x) => x.text.startsWith('Improved download speed')));
  assert.ok(e.every((x) => !/\(#1234\)/.test(x.text)));
  assert.equal(e[0].competitor, 'NewPipe');
});

test('htmlToText strips scripts and tags', () => {
  const t = htmlToText('<div>What&#39;s new: faster downloads in background</div><script>evil()</script><p>Fixed many bugs on Android 15</p>');
  assert.deepEqual(t, ["What's new: faster downloads in background", 'Fixed many bugs on Android 15']);
});

test('existing feature => evolve with rounds left, reject without; new idea => novel', () => {
  const sponsor = { title: 'Skip sponsored segments', pitch: 'Automatically skip sponsored segments in YouTube videos using crowd-sourced timestamps.' };
  const hits = parseGithubRepos(JSON.parse(fx('github-repos.json')));
  assert.ok(priorArtScore(sponsor, hits[0]) >= 0.42);
  assert.equal(assessNovelty(sponsor, hits, { roundsLeft: 1 }).verdict, 'evolve');
  const r = assessNovelty(sponsor, hits, { roundsLeft: 0 });
  assert.equal(r.verdict, 'reject');
  assert.equal(r.nearest[0].name, 'someone/sponsor-skip');
  const theatre = { title: 'Phone theatre', pitch: 'Three phones in one room become a single surround sound system, each phone one channel, synced to the millisecond.' };
  const t = assessNovelty(theatre, hits.concat(parseFdroid(JSON.parse(fx('fdroid.json')))));
  assert.equal(t.verdict, 'novel');
  assert.ok(t.maxSimilarity < 0.42);
  assert.equal(assessNovelty(theatre, []).maxSimilarity, 0);
});

test('github query is built from distinctive keywords', () => {
  assert.match(githubQuery({ title: 'Swarm downloads', pitch: 'Family phones swarm the same download over local wifi' }), /swarm .* in:name,description,readme$/);
});

test('releases: prefer stable over nightly/prerelease, drop badge images', () => {
  const e = parseReleases([
    { tag_name: 'nightly', prerelease: true, body: '- Nightly build from yesterday at noon' },
    { tag_name: 'v2', body: '![Badge](https://x "y") ![D](https://z)\n- Added picture in picture for downloads' }
  ], 'X');
  assert.deepEqual(e.map((x) => x.text), ['Added picture in picture for downloads']);
});

test('store page: read from the "What’s new" marker, split bullets', () => {
  const html = '<div>Lots of marketing text here</div><h2>What’s new</h2><div>• Torrent download is now superfast<br>• Overlay video player with PiP</div>';
  const e = parsePage(html, 'IDM+', 'u', 'What.{1,8}s new');
  assert.deepEqual(e.map((x) => x.text), ['Torrent download is now superfast', 'Overlay video player with PiP']);
});
