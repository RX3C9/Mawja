// The workshop's memory: docs/workshop/ideas.json. One canonical record per idea, deduped by
// normalised-text hash (exact) and trigram/word similarity (near). No embeddings, no database.
import { readFileSync, writeFileSync, existsSync, mkdirSync } from 'node:fs';
import { dirname } from 'node:path';
import { similarity, textHash } from './text.js';
import { byScore } from './scoring.js';

export const SCHEMA_VERSION = 1;
export const NEAR_DUPLICATE = 0.55;

export function emptyMemory(target = 'RX3C9/Mawja') {
  return { version: SCHEMA_VERSION, target, updatedAt: null, ideas: [], radar: { competitors: [], crashes: [], checkedAt: null }, runs: [] };
}

export function loadMemory(path, target) {
  if (!existsSync(path)) return emptyMemory(target);
  const m = JSON.parse(readFileSync(path, 'utf8'));
  return { ...emptyMemory(target), ...m, radar: { ...emptyMemory().radar, ...(m.radar ?? {}) } };
}

export function saveMemory(path, memory) {
  mkdirSync(dirname(path), { recursive: true });
  memory.ideas.sort(byScore);
  memory.runs = (memory.runs ?? []).slice(-60);
  writeFileSync(path, JSON.stringify(memory, null, 2) + '\n');
}

export function ideaText(idea) {
  return [idea.title, idea.pitch].filter(Boolean).join('. ');
}

/** Combined English + Arabic text, so an Arabic-only seed still matches an English proposal of the same idea. */
function fullText(idea) {
  return [idea.title, idea.titleAr, idea.pitch, idea.pitchAr].filter(Boolean).join('. ');
}

export function hashIdea(idea) {
  return textHash(ideaText(idea));
}

/**
 * Find an existing idea that is the same as `idea`.
 * Returns { match, similarity, kind: 'exact'|'near' } or null.
 */
export function findDuplicate(memory, idea, threshold = NEAR_DUPLICATE) {
  const h = hashIdea(idea);
  let best = null;
  for (const old of memory.ideas) {
    if (old.hash === h) return { match: old, similarity: 1, kind: 'exact' };
    const s = Math.max(similarity(ideaText(idea), ideaText(old)), similarity(fullText(idea), fullText(old)), similarity(idea.title ?? '', old.title ?? ''));
    if (!best || s > best.similarity) best = { match: old, similarity: s, kind: 'near' };
  }
  return best && best.similarity >= threshold ? best : null;
}

/** Add or merge. Duplicates bump `seenCount` on the original instead of creating a second record. */
export function upsertIdea(memory, idea, now = new Date().toISOString()) {
  const dup = findDuplicate(memory, idea);
  if (dup) {
    dup.match.seenCount = (dup.match.seenCount ?? 1) + 1;
    dup.match.lastSeenAt = now;
    return { added: false, idea: dup.match, duplicate: dup };
  }
  const rec = {
    id: idea.id ?? `w-${hashIdea(idea)}`,
    hash: hashIdea(idea),
    createdAt: idea.createdAt ?? now,
    seenCount: 1,
    status: idea.status ?? 'proposed',
    ...idea
  };
  rec.hash = hashIdea(rec);
  memory.ideas.push(rec);
  return { added: true, idea: rec };
}

/** Lessons for the next prompt: what Omar approved / rejected / asked to evolve. */
export function lessons(memory, n = 12) {
  const pick = (st) => memory.ideas.filter((i) => i.status === st).slice(0, n).map((i) => i.title);
  return { approved: pick('approved'), rejected: pick('rejected'), evolve: pick('evolve'), known: memory.ideas.map((i) => i.title).slice(0, 120) };
}

/**
 * Apply decisions read from GitHub issues. Each decision = { id, action: approve|reject|evolve, issue, note }.
 * Returns the ids that changed.
 */
export function applyDecisions(memory, decisions) {
  const changed = [];
  const map = { approve: 'approved', reject: 'rejected', evolve: 'evolve' };
  for (const d of decisions) {
    const idea = memory.ideas.find((i) => i.id === d.id);
    if (!idea || !map[d.action]) continue;
    if (idea.status === map[d.action] && idea.decisionIssue === d.issue) continue;
    idea.status = map[d.action];
    idea.decisionIssue = d.issue;
    if (d.note) idea.decisionNote = String(d.note).slice(0, 600);
    changed.push(idea.id);
  }
  return changed;
}
