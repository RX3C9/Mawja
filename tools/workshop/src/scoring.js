// Scoring: novelty, usefulness, feasibility (0-100 each) -> total, with evidence-based novelty caps.

export const WEIGHTS = Object.freeze({ novelty: 0.45, usefulness: 0.3, feasibility: 0.25 });

export function clamp(n, lo = 0, hi = 100) {
  const x = Number(n);
  if (!Number.isFinite(x)) return lo;
  return Math.min(hi, Math.max(lo, Math.round(x)));
}

/**
 * Novelty after evidence: the model's own rating is capped by how close the nearest prior art is.
 * maxSimilarity 0 -> no cap; 0.5+ -> at most 25 (it exists somewhere).
 */
export function evidenceNovelty(modelNovelty, maxSimilarity = 0) {
  const sim = Math.max(0, Math.min(1, Number(maxSimilarity) || 0));
  const cap = sim >= 0.5 ? 25 : Math.round(100 - sim * 150);
  return clamp(Math.min(clamp(modelNovelty), cap));
}

/** Weighted total; any axis under 30 drags the total down so lopsided ideas don't reach prototypes. */
export function totalScore({ novelty, usefulness, feasibility }) {
  const n = clamp(novelty), u = clamp(usefulness), f = clamp(feasibility);
  let t = WEIGHTS.novelty * n + WEIGHTS.usefulness * u + WEIGHTS.feasibility * f;
  const weakest = Math.min(n, u, f);
  if (weakest < 30) t -= (30 - weakest);
  return clamp(t);
}

/** Final scores object for an idea given model ratings, prior-art similarity and critic penalty. */
export function scoreIdea(ratings, { maxSimilarity = 0, penalty = 0 } = {}) {
  const novelty = evidenceNovelty(ratings?.novelty, maxSimilarity);
  const usefulness = clamp(ratings?.usefulness);
  const feasibility = clamp((ratings?.feasibility ?? 0) - penalty);
  return { novelty, usefulness, feasibility, total: totalScore({ novelty, usefulness, feasibility }) };
}

/** Auto-proposed ideas at/above the threshold, or anything the owner approved, get one draft prototype. */
export function qualifiesForPrototype(idea, threshold = 85) {
  if (!idea || idea.prototype?.url) return false;
  if (idea.status === 'approved') return true;
  return idea.status === 'proposed' && clamp(idea?.scores?.total) >= threshold;
}

/** Sort for the dashboard / prompt: highest total first, then newest. */
export function byScore(a, b) {
  return (b.scores?.total ?? 0) - (a.scores?.total ?? 0) || String(b.createdAt).localeCompare(String(a.createdAt));
}
