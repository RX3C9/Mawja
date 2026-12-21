import { test } from 'node:test';
import assert from 'node:assert/strict';
import { normalize, tokens, similarity, textHash, keywords, slugify, jaccard } from '../src/text.js';

test('normalize unifies Arabic letter forms, diacritics, digits and punctuation', () => {
  assert.equal(normalize('إِيقافٌ ذكيّ بالنظرة!'), 'ايقاف ذكي بالنظره');
  assert.equal(normalize('أحمد  آمن، إسلام'), 'احمد امن اسلام');
  assert.equal(normalize('مـــوجة ٣٠'), 'موجه 30');
  assert.equal(normalize('Hello, WORLD!!'), 'hello world');
});

test('tokens drop stop words and stem simple English plurals', () => {
  assert.deepEqual(tokens('The downloads of the videos'), ['download']);
  assert.ok(!tokens('في الفيديو من موجة').length);
});

test('textHash ignores order, case, punctuation and repeated words', () => {
  assert.equal(textHash('Draw the scene, find the moment'), textHash('find the MOMENT: draw scene scene'));
  assert.notEqual(textHash('Draw the scene'), textHash('Hum the song'));
});

test('similarity: rephrasings score high, unrelated ideas low', () => {
  const a = 'Hum a melody and jump to the exact second in your watch history';
  const b = 'Hum the melody to jump to that exact second of your history';
  const c = 'Encrypted vault on Google Drive for important downloads';
  assert.ok(similarity(a, b) > 0.5, `rephrase ${similarity(a, b)}`);
  assert.ok(similarity(a, c) < 0.2, `unrelated ${similarity(a, c)}`);
  assert.equal(similarity('x y z', 'x y z'), 1);
});

test('keywords prefer repeated, longer words', () => {
  const k = keywords('swarm download swarm peers download swarm', 2);
  assert.deepEqual(k, ['swarm', 'download']);
});

test('slugify gives a url-safe English slug with a fallback', () => {
  assert.equal(slugify('Phone Theatre: 3 phones = surround!'), 'phone-theatre-3-phones-surround');
  assert.equal(slugify('مسرح الموبايلات'), 'idea');
  assert.equal(jaccard([], []), 1);
});
