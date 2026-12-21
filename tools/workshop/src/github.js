// GitHub REST helpers: issues (decisions + crash reports) and draft prototype PRs.

export const DECISION_RE = /\[workshop:(approve|reject|evolve)\]\s*(w-[a-z0-9-]+|seed-[a-z0-9-]+)/i;

/** "[workshop:approve] w-1a2b3c4d5e6f — Title" -> { action, id }. */
export function parseDecision(issue) {
  const m = String(issue?.title ?? '').match(DECISION_RE);
  if (!m) return null;
  return { action: m[1].toLowerCase(), id: m[2].toLowerCase(), issue: issue.number, note: String(issue.body ?? '').split('\n---')[0].trim() };
}

export async function listIssues(http, repo, { state = 'all', pages = 2 } = {}) {
  const out = [];
  for (let page = 1; page <= pages; page++) {
    const batch = await http.json(`https://api.github.com/repos/${repo}/issues?state=${state}&per_page=100&page=${page}&sort=updated`);
    out.push(...batch.filter((i) => !i.pull_request));
    if (batch.length < 100) break;
  }
  return out;
}

const b64 = (s) => Buffer.from(s, 'utf8').toString('base64');

/**
 * Create branch workshop/<slug> from the default branch, add the prototype files, open a draft PR.
 * Returns { url } or throws (403/404 = token can't write: caller falls back to dry-run).
 */
export async function openDraftPR(http, repo, { slug, title, body, files, base = 'main' }) {
  const api = `https://api.github.com/repos/${repo}`;
  const ref = await http.json(`${api}/git/ref/heads/${base}`);
  const branch = `workshop/${slug}`;
  try {
    await http.json(`${api}/git/refs`, { method: 'POST', body: { ref: `refs/heads/${branch}`, sha: ref.object.sha } });
  } catch (e) {
    if (e.status !== 422) throw e; // 422 = branch exists already: reuse it
  }
  for (const f of files) {
    await http.json(`${api}/contents/${f.path.split('/').map(encodeURIComponent).join('/')}`, {
      method: 'PUT',
      body: { message: `Workshop prototype: ${title} (${f.path.split('/').pop()})`, content: b64(f.content), branch, committer: { name: 'Mawja Bot', email: 'bot@mawja.app' } }
    }).catch((e) => { if (e.status !== 422) throw e; });
  }
  const pr = await http.json(`${api}/pulls`, { method: 'POST', body: { title: `[Workshop] ${title}`, head: branch, base, body, draft: true } });
  return { url: pr.html_url, number: pr.number, branch };
}
