import { test } from 'node:test';
import assert from 'node:assert/strict';
import { critique } from '../src/critic.js';

const ok = { title: 'Real finish time', pitch: 'Show the clock time a video will end at your playback speed instead of the remaining minutes.' };

test('a clean, concrete idea passes', () => {
  const c = critique(ok);
  assert.equal(c.verdict, 'pass');
  assert.equal(c.penalty, 0);
});

test('hard rules reject ToS, GPL, privacy and impossible ideas', () => {
  assert.equal(critique({ title: 'Mirror', pitch: 'Re-upload trending videos to our own channel so users can watch them anywhere.' }).verdict, 'reject');
  assert.equal(critique({ title: 'Lock', pitch: 'Move the downloader into a closed-source proprietary SDK to protect it from forks.' }).verdict, 'reject');
  assert.equal(critique({ title: 'DRM', pitch: 'Bypass Widevine DRM so premium content can be saved for offline playback.' }).verdict, 'reject');
  assert.equal(critique({ title: 'Boost', pitch: 'Automate likes and subscribers for creators with a farm of bot accounts.' }).verdict, 'reject');
  assert.equal(critique({ title: 'Insights', pitch: 'Upload every user watch history to the Mawja central server for analytics dashboards.' }).verdict, 'reject');
  assert.equal(critique({ title: 'Warp', pitch: 'Download with infinite bandwidth by splitting files across time zones magically.' }).verdict, 'reject');
});

test('soft rules penalise but pass', () => {
  const c = critique({ title: 'Theatre', pitch: 'Three phones in a room become one surround system; each phone needs root for low-latency audio.' });
  assert.equal(c.verdict, 'pass');
  assert.equal(c.penalty, 33);
  assert.ok(c.flags.includes('root') && c.flags.includes('multi-device'));
});

test('vague ideas and model rejections are rejected', () => {
  assert.equal(critique({ title: 'Better', pitch: 'Make it better.' }).verdict, 'reject');
  const m = critique(ok, { verdict: 'reject', reasons: ['needs a private API'] });
  assert.equal(m.verdict, 'reject');
  assert.ok(m.reasons.some((r) => r.includes('private API')));
});
