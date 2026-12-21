import { test } from 'node:test';
import assert from 'node:assert/strict';
import { clamp, evidenceNovelty, totalScore, scoreIdea, qualifiesForPrototype, byScore } from '../src/scoring.js';

test('clamp keeps 0..100 integers and survives junk', () => {
  assert.equal(clamp(120), 100);
  assert.equal(clamp(-5), 0);
  assert.equal(clamp('77.6'), 78);
  assert.equal(clamp(undefined), 0);
  assert.equal(clamp(NaN), 0);
});

test('evidence caps the model novelty when prior art is close', () => {
  assert.equal(evidenceNovelty(95, 0), 95);
  assert.equal(evidenceNovelty(95, 0.2), 70);
  assert.equal(evidenceNovelty(95, 0.6), 25);
  assert.equal(evidenceNovelty(40, 0.1), 40);
});

test('total is weighted and punishes a weak axis', () => {
  assert.equal(totalScore({ novelty: 100, usefulness: 100, feasibility: 100 }), 100);
  assert.equal(totalScore({ novelty: 80, usefulness: 80, feasibility: 80 }), 80);
  const lopsided = totalScore({ novelty: 100, usefulness: 100, feasibility: 10 });
  assert.ok(lopsided < 80, `lopsided ${lopsided}`);
});

test('scoreIdea applies the critic penalty to feasibility', () => {
  const s = scoreIdea({ novelty: 90, usefulness: 90, feasibility: 90 }, { maxSimilarity: 0, penalty: 25 });
  assert.equal(s.feasibility, 65);
  assert.equal(s.total, Math.round(0.45 * 90 + 0.3 * 90 + 0.25 * 65));
});

test('prototype gate: proposed >= threshold, or approved, never twice', () => {
  assert.ok(qualifiesForPrototype({ status: 'proposed', scores: { total: 86 } }));
  assert.ok(!qualifiesForPrototype({ status: 'proposed', scores: { total: 84 } }));
  assert.ok(!qualifiesForPrototype({ status: 'seed', scores: { total: 95 } }));
  assert.ok(!qualifiesForPrototype({ status: 'rejected', scores: { total: 99 } }));
  assert.ok(qualifiesForPrototype({ status: 'approved', scores: { total: 50 } }));
  assert.ok(!qualifiesForPrototype({ status: 'approved', prototype: { url: 'https://x' } }));
});

test('byScore sorts best first then newest', () => {
  const list = [{ scores: { total: 50 }, createdAt: '2026-01-02' }, { scores: { total: 90 }, createdAt: '2026-01-01' }, { scores: { total: 50 }, createdAt: '2026-01-03' }];
  assert.deepEqual(list.sort(byScore).map((i) => i.createdAt), ['2026-01-01', '2026-01-03', '2026-01-02']);
});
