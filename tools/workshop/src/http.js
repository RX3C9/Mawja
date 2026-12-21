// Minimal HTTP client on Node's built-in fetch. Secrets travel only in headers and are never logged.
const UA = 'mawja-workshop/1.0 (+https://github.com/RX3C9/Mawja)';

export function createHttp({ githubToken = '', timeoutMs = 20000, searchGapMs = 2300, log = () => {} } = {}) {
  let lastSearch = 0;
  async function throttle(url) {
    if (!/api\.github\.com\/search\//.test(url)) return;
    const wait = lastSearch + searchGapMs - Date.now();
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    lastSearch = Date.now();
  }
  async function request(url, { method = 'GET', body, github = /api\.github\.com/.test(url), headers = {}, accept } = {}) {
    await throttle(url);
    const h = { 'User-Agent': UA, ...headers };
    if (accept) h.Accept = accept;
    if (github) {
      h.Accept = h.Accept ?? 'application/vnd.github+json';
      h['X-GitHub-Api-Version'] = '2022-11-28';
      if (githubToken) h.Authorization = `Bearer ${githubToken}`;
    }
    if (body !== undefined) h['Content-Type'] = 'application/json';
    const res = await fetch(url, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(timeoutMs) });
    if (!res.ok) {
      const snippet = (await res.text().catch(() => '')).slice(0, 160).replace(/\s+/g, ' ');
      const err = new Error(`HTTP ${res.status} ${method} ${redact(url)} ${snippet}`);
      err.status = res.status;
      throw err;
    }
    log(`http ${method} ${res.status} ${redact(url)}`);
    return res;
  }
  return {
    request,
    async json(url, opts) { return (await request(url, opts)).json(); },
    async text(url, opts) { return (await request(url, opts)).text(); },
    hasGithubToken: Boolean(githubToken)
  };
}

/** Strip query values that look like keys/tokens before any URL reaches a log. */
export function redact(url) {
  return String(url).replace(/([?&](key|token|access_token|api_key)=)[^&]+/gi, '$1***');
}
