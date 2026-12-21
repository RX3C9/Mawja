import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { emptyMemory, upsertIdea, findDuplicate, applyDecisions, saveMemory, loadMemory, lessons } from '../src/memory.js';

const hum = { title: 'Hum to rewind', pitch: 'Hum a few notes of a song you heard in a video and jump to that exact second in your history.' };

test('exact duplicate (same words, other order/case) merges into one record', () => {
  const m = emptyMemory();
  assert.ok(upsertIdea(m, hum).added);
  const again = upsertIdea(m, { title: 'hum TO rewind!', pitch: 'Hum a few notes of a song you heard in a video and jump to that exact second in your history' });
  assert.equal(again.added, false);
  assert.equal(again.duplicate.kind, 'exact');
  assert.equal(m.ideas.length, 1);
  assert.equal(m.ideas[0].seenCount, 2);
});

test('near duplicate is caught by similarity, a different idea is not', () => {
  const m = emptyMemory();
  upsertIdea(m, hum);
  assert.ok(findDuplicate(m, { title: 'Hum and rewind', pitch: 'Hum some notes of a song from a video and jump to the exact second in your watch history.' }));
  assert.equal(findDuplicate(m, { title: 'Phone theatre', pitch: 'Three phones in one room become a single surround sound system for the same video.' }), null);
});

test('Arabic-only seed matches its Arabic rephrasing', () => {
  const m = emptyMemory();
  upsertIdea(m, { title: 'Family mesh', titleAr: 'شبكة العيلة', pitch: 'x', pitchAr: 'لو أخوك حمّل نفس الفيديو، موبايلك ياخده منه على الواي فاي في ثواني بدل النت' });
  assert.ok(findDuplicate(m, { title: 'Family mesh', titleAr: 'شبكة العائلة', pitch: 'x', pitchAr: 'لو اخوك حمل نفس الفيديو موبايلك ياخده منه علي الواي فاي في ثواني بدل النت' }));
});

test('decisions from issues update status once and are reflected in lessons', () => {
  const m = emptyMemory();
  const { idea } = upsertIdea(m, hum);
  const ch = applyDecisions(m, [{ id: idea.id, action: 'approve', issue: 7, note: 'love it' }, { id: 'w-nope', action: 'reject', issue: 8 }]);
  assert.deepEqual(ch, [idea.id]);
  assert.equal(m.ideas[0].status, 'approved');
  assert.deepEqual(applyDecisions(m, [{ id: idea.id, action: 'approve', issue: 7 }]), []);
  assert.deepEqual(lessons(m).approved, ['Hum to rewind']);
});

test('save/load round-trips and keeps the newest 60 runs', () => {
  const dir = mkdtempSync(join(tmpdir(), 'ws-'));
  const p = join(dir, 'sub', 'ideas.json');
  const m = emptyMemory('me/repo');
  upsertIdea(m, hum);
  m.runs = Array.from({ length: 70 }, (_, i) => ({ i }));
  saveMemory(p, m);
  const back = loadMemory(p);
  assert.equal(back.target, 'me/repo');
  assert.equal(back.runs.length, 60);
  assert.equal(back.runs[0].i, 10);
  assert.ok(readFileSync(p, 'utf8').endsWith('\n'));
});
