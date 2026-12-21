// The critic: deterministic red lines first (YouTube ToS, GPL, privacy, physics), then soft penalties.
// The model may also critique, but these rules always run and can't be argued away by a prompt.
import { normalize } from './text.js';

const HARD = [
  { id: 'tos-ads', why: 'Removes or blocks YouTube ads in a way that misrepresents Mawja as ad-free YouTube for money (ToS / store risk).', re: /\b(sell|paid|premium)\b.*\b(ad.?free youtube|remove youtube ads)\b/ },
  { id: 'tos-reupload', why: 'Re-uploads, redistributes or rehosts other people\'s videos (copyright / ToS).', re: /\b(re.?upload|rehost|redistribut|mirror (their|other) videos|share downloaded videos publicly)\b/ },
  { id: 'tos-drm', why: 'Circumvents DRM or paid content (illegal in most countries).', re: /\b(bypass|circumvent|crack|break)\b.*\b(drm|widevine|paywall|paid content|premium content)\b/ },
  { id: 'tos-accounts', why: 'Scrapes or automates YouTube accounts (fake views, likes, subs, bots).', re: /\b(fake|bot|automate|boost)\b.*\b(views|likes|subscribers|comments)\b/ },
  { id: 'gpl-closed', why: 'Would close the source, add a proprietary SDK or relicense GPL code (GPL-3.0).', re: /\b(closed.?source|proprietary (sdk|library|module)|relicen[cs]e|obfuscate the source|remove (the )?licen[cs]e)\b/ },
  { id: 'gpl-credit', why: 'Removes upstream copyright/credit lines that GPL-3.0 requires.', re: /\b(remove|strip|hide)\b.*\b(copyright|attribution|credit)\b/ },
  { id: 'privacy-upload', why: 'Sends personal viewing data to a Mawja server (privacy promise: on device or the user\'s own key).', re: /\b(upload|send|collect)\b.*\b(watch history|viewing history|camera (images|frames)|microphone recordings?)\b.*\b(our|mawja|central|cloud) server\b/ },
  { id: 'paid', why: 'Needs a paid service (Mawja must stay free to run).', re: /\b(paid api|paid plan|subscription to (aws|openai|gpt)|requires (a )?paid)\b/ },
  { id: 'impossible', why: 'Physically or technically impossible on a phone (e.g. infinite bandwidth, decrypting HTTPS of other apps, root-only system hooks for everyone).', re: /\b(infinite (speed|bandwidth)|zero.?latency over the internet|read other apps'? (memory|traffic)|without any (power|battery)|decrypt (all )?https)\b/ }
];

const SOFT = [
  { id: 'root', points: 25, why: 'Needs root or system privileges for most users.', re: /\b(root|system app|privileged permission|signature permission)\b/ },
  { id: 'heavy-ml', points: 15, why: 'Large on-device model; must have a light fallback for weak phones.', re: /\b(large (language )?model on.?device|llm on.?device|run (a )?7b|stable diffusion)\b/ },
  { id: 'battery', points: 10, why: 'Continuous sensors/camera drain battery; needs strict opt-in and limits.', re: /\b(always.?on camera|continuous(ly)? (camera|microphone|gps)|background camera)\b/ },
  { id: 'multi-device', points: 8, why: 'Requires several devices to demo; harder to test in CI.', re: /\b(three phones|3 phones|multiple phones|several devices)\b/ }
];

/**
 * Review one idea. Returns { verdict: 'pass'|'reject', reasons:[], penalty, flags:[] }.
 * modelCritique (optional) = { verdict, reasons } from Gemini; a model 'reject' is honoured,
 * a model 'pass' never overrides a hard rule.
 */
export function critique(idea, modelCritique) {
  const text = normalize([idea.title, idea.titleAr, idea.pitch, idea.pitchAr, idea.how].filter(Boolean).join(' '));
  const reasons = [];
  const flags = [];
  for (const r of HARD) if (r.re.test(text)) { reasons.push(r.why); flags.push(r.id); }
  let penalty = 0;
  for (const r of SOFT) if (r.re.test(text)) { penalty += r.points; flags.push(r.id); reasons.push(r.why); }
  if (!idea.title || !idea.pitch || String(idea.pitch).length < 25) { flags.push('vague'); reasons.push('Too vague to build: needs a title and a concrete pitch.'); }
  const hard = flags.some((f) => HARD.some((h) => h.id === f)) || flags.includes('vague');
  if (modelCritique && String(modelCritique.verdict).toLowerCase() === 'reject') {
    flags.push('model-reject');
    for (const r of [].concat(modelCritique.reasons ?? [])) reasons.push(`Model critic: ${r}`);
  }
  const verdict = hard || flags.includes('model-reject') ? 'reject' : 'pass';
  return { verdict, reasons, penalty: Math.min(penalty, 40), flags };
}

export const RULE_IDS = Object.freeze({ hard: HARD.map((h) => h.id), soft: SOFT.map((s) => s.id) });
