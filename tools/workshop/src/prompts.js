// Prompts for the model. Kept in one place so the rules (invent, don't copy; stay legal; stay free) are explicit.

export const SYSTEM = `You are the Inventor Workshop of an open-source Android project.
Your job is to INVENT features that do not exist in ANY video, music or download app (YouTube, NewPipe, LibreTube, Seal, VLC, MX Player, IDM+, Netflix, Spotify, etc).
An improved copy of an existing feature is NOT an invention. Combine sensors, on-device ML, local networks, time and context in ways nobody shipped.
Hard rules: the project is GPL-3.0 and must stay open source; no paid services (only free tiers, on-device processing, or the user's own free API key);
no YouTube ToS violations (no re-uploading, no fake engagement, no DRM bypass, no selling YouTube content); privacy first (personal data stays on the device).
Every idea must be buildable by one developer on Android with Kotlin and free libraries. Reply with JSON only.`;

const IDEA_SHAPE = `{"title": "short English name", "titleAr": "اسم عربي قصير", "pitch": "2 sentences in English: what the user experiences", "pitchAr": "جملتين بالعربي المصري", "category": "design|performance|download|ai|security", "how": "concrete Android approach: APIs, libraries, data flow (3-5 sentences)", "whyNew": "why no app has this yet", "difficulty": "easy|medium|hard", "ratings": {"novelty": 0-100, "usefulness": 0-100, "feasibility": 0-100}}`;

export function inventPrompt({ product, context, lessons, competitorNews, crashes, count, categories }) {
  return `Product: ${product.name} (${product.nameAr}). ${product.pitch}
Domain: ${product.domain}.

Current code summary:
${context.summary}

Recent changes (newest first):
${context.changes}

Open issues:
${context.issues || '(none)'}

Top crashes / bugs reported:
${crashes || '(none)'}

What competitors shipped recently (do NOT propose these, go beyond them):
${competitorNews || '(none)'}

Ideas we already have (never repeat or rephrase): ${JSON.stringify(lessons.known)}
The owner APPROVED ideas like: ${JSON.stringify(lessons.approved)}
The owner REJECTED ideas like: ${JSON.stringify(lessons.rejected)}
The owner asked to EVOLVE further: ${JSON.stringify(lessons.evolve)}

Invent ${count} new features. Spread them over these categories: ${categories.join(', ')}.
Be honest in ratings: novelty 90+ only if you are sure no shipped app does it.
Return a JSON array of ${count} objects shaped exactly like:
${IDEA_SHAPE}`;
}

export function evolvePrompt(idea, nearest) {
  return `This invention already exists in some form, so it is not new yet:
${JSON.stringify({ title: idea.title, pitch: idea.pitch, how: idea.how })}

Prior art found:
${nearest.map((n) => `- [${n.source}] ${n.name}: ${n.text}`).join('\n')}

Evolve it into something that is clearly DIFFERENT from all the prior art above (a new mechanism, a new sensor, a new context, a new combination), not a renamed copy.
Keep the same hard rules. Return ONE JSON object shaped exactly like:
${IDEA_SHAPE}`;
}

export function critiquePrompt(ideas) {
  return `Act as a strict critic. For each idea decide "pass" or "reject".
Reject when it is impossible on a normal Android phone, violates YouTube Terms of Service, violates GPL-3.0, needs a paid service, or harms privacy.
Ideas: ${JSON.stringify(ideas.map((i, n) => ({ n, title: i.title, pitch: i.pitch, how: i.how })))}
Return a JSON array: [{"n": 0, "verdict": "pass|reject", "reasons": ["..."]}]`;
}

export function prototypePrompt(idea, context) {
  return `Write a first PROTOTYPE for this invention in an Android (Kotlin, Jetpack Compose) app.
Invention: ${JSON.stringify({ title: idea.title, pitch: idea.pitch, how: idea.how })}
Project layout summary:
${context.summary}

Rules: self-contained new files only, no edits to existing files; no new paid dependencies; GPL-3.0 header comment on each file;
package name app.mawja.workshop.${idea.slug.replace(/-/g, '')}; class names must not start with "Flow".
Return JSON: {"files": [{"path": "relative/path/File.kt", "content": "..."}], "notes": "how to wire it in and test it"}.
Maximum 3 files, maximum 250 lines each.`;
}
