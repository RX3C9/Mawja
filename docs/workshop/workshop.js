// Inventor Workshop dashboard. Reads ideas.json (this folder, and the workshop-data branch), keeps the newer one.
// Vanilla JS, no network beyond those two files; every string from the data goes in via textContent.
(function () {
  'use strict';

  var DEFAULT_REPO = 'RX3C9/Mawja';
  var LOCAL_URL = './ideas.json';
  var REMOTE_URL = 'https://raw.githubusercontent.com/RX3C9/Mawja/workshop-data/ideas.json';

  var T = {
    ar: {
      'doc.title': 'ورشة المخترع · موجة',
      brand: 'موجة · ورشة المخترع',
      'nav.ideas': 'الاختراعات', 'nav.radar': 'الرادار', 'nav.runs': 'الدورات',
      'hero.eyebrow': 'كل ٦ ساعات · على منصات مجانية',
      'hero.title': 'اختراعات مش موجودة في أي تطبيق',
      'hero.lead': 'الورشة بتقرا كود موجة والبلاغات، تخترع، تدوّر على كل فكرة في GitHub وF-Droid وصفحات المنافسين وأوراق البحث، وتديها درجة. انت اللي بتقرر: وافق، ارفض، أو طوّر.',
      'ideas.h': 'الاختراعات', 'view.ranked': 'بالدرجة', 'view.timeline': 'خط زمني',
      'cat.all': 'الكل', 'cat.design': 'تصميم', 'cat.performance': 'أداء', 'cat.download': 'تحميل', 'cat.ai': 'ذكاء', 'cat.security': 'أمان',
      'status.label': 'الحالة', 'status.open': 'مفتوحة', 'status.all': 'الكل',
      'st.seed': 'بذرة', 'st.proposed': 'مقترحة', 'st.prototyped': 'ليها نموذج', 'st.approved': 'موافَق عليها', 'st.evolve': 'تتطوّر', 'st.rejected': 'مرفوضة',
      'diff.easy': 'سهلة', 'diff.medium': 'متوسطة', 'diff.hard': 'صعبة',
      'score.novelty': 'الجِدّة', 'score.usefulness': 'الفايدة', 'score.feasibility': 'التنفيذ', 'score.total': 'الدرجة',
      more: 'التفاصيل', how: 'هتتعمل إزاي', whyNew: 'ليه جديدة', priorArt: 'أقرب حاجة موجودة', critic: 'رأي الناقد', lineage: 'اتطوّرت من', shots: 'صور النموذج',
      prototype: 'النموذج الأولي', prototypeDry: 'نموذج تجريبي (من غير PR)', seen: 'اتقترحت %n مرات',
      approve: 'وافق', reject: 'ارفض', evolve: 'طوّر أكتر',
      'radar.h': 'الرادار', 'radar.comp': 'رادار المنافسين', 'radar.crash': 'رادار الأعطال',
      'radar.comp.sub': 'آخر إصدارات NewPipe وSeal وLibreTube وyt-dlp وIDM+، وإزاي نعمل أحسن.',
      'radar.crash.sub': 'أكتر حاجة بتقع عند المستخدمين من بلاغات GitHub، مع اقتراح إصلاح.',
      'radar.none.comp': 'الرادار لسه ما اشتغلش. أول دورة على GitHub Actions هتملاه.',
      'radar.none.crash': 'مفيش أعطال متكررة في البلاغات. ده خبر حلو.',
      'radar.checked': 'آخر فحص: %d', 'radar.err': 'المصدر ما ردّش في الدورة دي', reports: '%n بلاغ', open: '%n مفتوح', fix: 'اقتراح إصلاح: ',
      'runs.h': 'آخر الدورات', 'runs.none': 'لسه مفيش دورات. الورشة هتبدأ بعد تفعيل الـworkflow.',
      'run.line': '+%a اختراع · %r مرفوض · %e اتطوّر · %u مكرر · %p نموذج',
      'stat.total': 'فكرة في الذاكرة', 'stat.open': 'مستنية قرارك', 'stat.approved': 'وافقت عليها', 'stat.top': 'أعلى درجة',
      'src.local': 'من نسخة الموقع', 'src.remote': 'من فرع workshop-data', 'src.updated': 'آخر تحديث %d · %s',
      'src.fail': 'تعذّر تحميل ideas.json. افتح الصفحة من GitHub Pages أو من سيرفر محلي.',
      empty: 'مفيش اختراعات بالفلتر ده.', 'date.unknown': 'من غير تاريخ',
      'foot.how': 'الأزرار بتفتح Issue على GitHub، والورشة بتقراها في الدورة الجاية.', 'foot.home': 'موقع موجة'
    },
    en: {
      'doc.title': 'Inventor Workshop · Mawja',
      brand: 'Mawja · Inventor Workshop',
      'nav.ideas': 'Inventions', 'nav.radar': 'Radar', 'nav.runs': 'Runs',
      'hero.eyebrow': 'Every 6 hours · on free platforms',
      'hero.title': 'Inventions no app has yet',
      'hero.lead': 'The workshop reads Mawja\'s code and issues, invents, searches every idea on GitHub, F-Droid, rival release pages and research papers, and scores it. You decide: approve, reject or evolve.',
      'ideas.h': 'Inventions', 'view.ranked': 'By score', 'view.timeline': 'Timeline',
      'cat.all': 'All', 'cat.design': 'Design', 'cat.performance': 'Performance', 'cat.download': 'Download', 'cat.ai': 'AI', 'cat.security': 'Security',
      'status.label': 'Status', 'status.open': 'Open', 'status.all': 'All',
      'st.seed': 'Seed', 'st.proposed': 'Proposed', 'st.prototyped': 'Prototyped', 'st.approved': 'Approved', 'st.evolve': 'Evolving', 'st.rejected': 'Rejected',
      'diff.easy': 'Easy', 'diff.medium': 'Medium', 'diff.hard': 'Hard',
      'score.novelty': 'Novelty', 'score.usefulness': 'Usefulness', 'score.feasibility': 'Feasibility', 'score.total': 'Score',
      more: 'Details', how: 'How it works', whyNew: 'Why it is new', priorArt: 'Closest prior art', critic: 'Critic', lineage: 'Evolved from', shots: 'Prototype screenshots',
      prototype: 'Draft prototype', prototypeDry: 'Draft prototype (dry run, no PR)', seen: 'Proposed %n times',
      approve: 'Approve', reject: 'Reject', evolve: 'Evolve',
      'radar.h': 'Radar', 'radar.comp': 'Competitor radar', 'radar.crash': 'Crash radar',
      'radar.comp.sub': 'Latest releases from NewPipe, Seal, LibreTube, yt-dlp and IDM+, and how to do better.',
      'radar.crash.sub': 'What breaks most for users, from GitHub issues, with a suggested fix.',
      'radar.none.comp': 'The radar has not run yet. The first GitHub Actions run fills it.',
      'radar.none.crash': 'No repeated crashes in the issues. Good news.',
      'radar.checked': 'Last check: %d', 'radar.err': 'Source did not answer this run', reports: '%n reports', open: '%n open', fix: 'Suggested fix: ',
      'runs.h': 'Latest runs', 'runs.none': 'No runs yet. The workshop starts once the workflow is enabled.',
      'run.line': '+%a ideas · %r rejected · %e evolved · %u duplicates · %p prototypes',
      'stat.total': 'ideas in memory', 'stat.open': 'waiting for you', 'stat.approved': 'approved', 'stat.top': 'top score',
      'src.local': 'from the site copy', 'src.remote': 'from the workshop-data branch', 'src.updated': 'Updated %d · %s',
      'src.fail': 'Could not load ideas.json. Open this page from GitHub Pages or a local server.',
      empty: 'No inventions match this filter.', 'date.unknown': 'Undated',
      'foot.how': 'The buttons open a GitHub issue; the workshop reads it on its next run.', 'foot.home': 'Mawja website'
    }
  };

  var state = { data: null, source: null, cat: 'all', status: 'open', view: 'ranked' };
  var $ = function (s) { return document.querySelector(s); };

  function lang() { return document.documentElement.lang === 'en' ? 'en' : 'ar'; }
  function t(k) { return (T[lang()][k] != null ? T[lang()][k] : T.en[k]) || k; }
  function num(n) { return new Intl.NumberFormat(lang() === 'ar' ? 'ar-EG' : 'en').format(n); }
  function fmtDate(iso, withTime) {
    var d = new Date(iso);
    if (!iso || isNaN(d)) return t('date.unknown');
    var o = withTime ? { dateStyle: 'medium', timeStyle: 'short' } : { dateStyle: 'long' };
    return new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-EG' : 'en-GB', o).format(d);
  }
  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }
  function safeUrl(u) { return typeof u === 'string' && /^https:\/\//i.test(u) ? u : null; }
  function link(href, text) { var a = el('a', null, text); a.href = href; a.rel = 'noopener'; a.target = '_blank'; return a; }
  function pick(o, base) { return lang() === 'ar' ? (o[base + 'Ar'] || o[base]) : (o[base] || o[base + 'Ar']); }
  function other(o, base) { return lang() === 'ar' ? (o[base] && o[base + 'Ar'] ? o[base] : '') : (o[base + 'Ar'] && o[base] ? o[base + 'Ar'] : ''); }
  function clamp(n) { n = Number(n); return isFinite(n) ? Math.max(0, Math.min(100, Math.round(n))) : 0; }
  function repo() { var r = state.data && state.data.target; return /^[\w.-]+\/[\w.-]+$/.test(r || '') ? r : DEFAULT_REPO; }

  /** https://github.com/<repo>/issues/new?title=[workshop:<action>] <id> — <title>&body=… (the engine's DECISION_RE reads the title). */
  function issueUrl(action, idea) {
    var title = '[workshop:' + action + '] ' + idea.id + ' — ' + (idea.title || idea.titleAr || '');
    var body = '\n\n---\nInventor Workshop · ' + idea.id + ' · score ' + clamp(idea.scores && idea.scores.total) +
      '\nWrite your note above the line (optional): what to keep, change or avoid. The workshop reads it on its next run.';
    return 'https://github.com/' + repo() + '/issues/new?title=' + encodeURIComponent(title) + '&body=' + encodeURIComponent(body);
  }

  // ---------- data ----------
  function fetchJson(url) {
    return fetch(url, { cache: 'no-store' }).then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (j) { if (!j || !Array.isArray(j.ideas)) throw new Error('shape'); return j; });
  }
  function stamp(d) { var x = Date.parse(d && d.updatedAt); return isNaN(x) ? 0 : x; }

  function load() {
    Promise.allSettled([fetchJson(LOCAL_URL), fetchJson(REMOTE_URL)]).then(function (res) {
      var local = res[0].status === 'fulfilled' ? res[0].value : null;
      var remote = res[1].status === 'fulfilled' ? res[1].value : null;
      if (!local && !remote) { state.data = null; renderAll(); return; }
      if (remote && (!local || stamp(remote) > stamp(local))) { state.data = remote; state.source = 'remote'; }
      else { state.data = local; state.source = 'local'; }
      renderAll();
    });
  }

  // ---------- render ----------
  function filtered() {
    var ideas = (state.data && state.data.ideas) || [];
    return ideas.filter(function (i) {
      if (state.cat !== 'all' && i.category !== state.cat) return false;
      if (state.status === 'all') return true;
      if (state.status === 'open') return i.status !== 'rejected';
      return i.status === state.status;
    });
  }
  function byScore(a, b) { return clamp(b.scores && b.scores.total) - clamp(a.scores && a.scores.total) || String(b.createdAt).localeCompare(String(a.createdAt)); }

  function ring(v) {
    var r = el('div', 'ring');
    r.style.setProperty('--v', clamp(v));
    r.style.setProperty('--ring', v >= 85 ? 'var(--gold)' : v >= 65 ? 'var(--teal)' : 'var(--coral)');
    r.setAttribute('role', 'img');
    r.setAttribute('aria-label', t('score.total') + ' ' + clamp(v));
    r.appendChild(el('b', null, num(clamp(v))));
    return r;
  }
  function bar(label, v, cls) {
    var row = el('div', 'bar-row');
    row.appendChild(el('span', null, label));
    var tr = el('div', 'track'); var f = el('div', 'fill ' + cls); f.style.width = clamp(v) + '%'; tr.appendChild(f);
    row.appendChild(tr);
    row.appendChild(el('span', 'num', num(clamp(v))));
    return row;
  }
  function section(parent, title, content) {
    if (!content) return;
    parent.appendChild(el('h4', null, title));
    if (typeof content === 'string') parent.appendChild(el('p', null, content)); else parent.appendChild(content);
  }

  function card(i) {
    var s = i.scores || {};
    var c = el('article', 'idea glass tilt status-' + (i.status || 'proposed'));
    c.id = 'idea-' + i.id;
    var top = el('div', 'idea-top lift');
    var titles = el('div', 'titles');
    titles.appendChild(el('h3', null, pick(i, 'title')));
    var alt = other(i, 'title'); if (alt) titles.appendChild(el('div', 'alt', alt));
    top.appendChild(titles);
    top.appendChild(ring(s.total));
    c.appendChild(top);

    var meta = el('div', 'meta');
    meta.appendChild(el('span', 'tag teal', t('cat.' + i.category)));
    meta.appendChild(el('span', 'tag ' + ({ approved: 'teal', rejected: 'coral', evolve: 'gold', prototyped: 'gold' }[i.status] || ''), t('st.' + (i.status || 'proposed'))));
    if (i.difficulty) meta.appendChild(el('span', 'tag', t('diff.' + i.difficulty)));
    if (i.seenCount > 1) meta.appendChild(el('span', 'tag', t('seen').replace('%n', num(i.seenCount))));
    c.appendChild(meta);

    c.appendChild(el('p', 'pitch', pick(i, 'pitch')));
    var bars = el('div', 'bars');
    bars.appendChild(bar(t('score.novelty'), s.novelty, 'n'));
    bars.appendChild(bar(t('score.usefulness'), s.usefulness, 'u'));
    bars.appendChild(bar(t('score.feasibility'), s.feasibility, 'f'));
    c.appendChild(bars);

    var d = el('details');
    d.appendChild(el('summary', null, t('more')));
    section(d, t('how'), i.how);
    section(d, t('whyNew'), i.whyNew);
    if (i.evolvedFrom && i.evolvedFrom.length) section(d, t('lineage'), i.evolvedFrom.join(' ← '));
    var near = (i.novelty && i.novelty.nearest) || [];
    if (near.length) {
      var ul = el('ul');
      near.slice(0, 4).forEach(function (n) {
        var li = el('li');
        var sim = n.score != null ? n.score : n.similarity;
        var label = (n.source ? n.source + ': ' : '') + (n.name || n.title || String(n.text || '').slice(0, 90)) + (sim != null ? ' (' + Math.round(sim * 100) + '%)' : '');
        var u = safeUrl(n.url);
        li.appendChild(u ? link(u, label) : document.createTextNode(label));
        ul.appendChild(li);
      });
      section(d, t('priorArt'), ul);
    }
    var reasons = (i.critic && i.critic.reasons) || [];
    if (reasons.length) {
      var ul2 = el('ul'); reasons.forEach(function (r) { ul2.appendChild(el('li', null, r)); });
      section(d, t('critic'), ul2);
    }
    if (i.decisionNote) section(d, '#' + (i.decisionIssue || ''), i.decisionNote);
    var shots = ((i.prototype && i.prototype.screenshots) || []).map(safeUrl).filter(Boolean);
    if (shots.length) {
      var sh = el('div', 'shots');
      shots.slice(0, 6).forEach(function (u) { var im = el('img'); im.src = u; im.alt = pick(i, 'title'); im.loading = 'lazy'; sh.appendChild(im); });
      section(d, t('shots'), sh);
    }
    if (i.prototype) {
      var pu = safeUrl(i.prototype.url);
      section(d, t('prototype'), pu ? link(pu, pu.replace('https://github.com/', '')) : t('prototypeDry'));
    }
    if (d.children.length > 1) c.appendChild(d);

    var act = el('div', 'actions');
    [['approve', 'primary'], ['evolve', 'gold'], ['reject', '']].forEach(function (a) {
      var b = link(issueUrl(a[0], i), t(a[0]));
      b.className = 'btn sm ' + a[1];
      b.setAttribute('aria-label', t(a[0]) + ': ' + pick(i, 'title'));
      act.appendChild(b);
    });
    c.appendChild(act);
    return c;
  }

  function renderIdeas() {
    var box = $('#ideas-list');
    box.textContent = '';
    box.className = 'ideas' + (state.view === 'timeline' ? ' timeline' : '');
    if (!state.data) { box.appendChild(el('p', 'empty', t('src.fail'))); return; }
    var list = filtered();
    if (!list.length) { box.appendChild(el('p', 'empty', t('empty'))); return; }
    if (state.view === 'ranked') { list.sort(byScore).forEach(function (i) { box.appendChild(card(i)); }); return; }
    var groups = {};
    list.forEach(function (i) { var k = String(i.createdAt || '').slice(0, 10) || '0'; (groups[k] = groups[k] || []).push(i); });
    Object.keys(groups).sort().reverse().forEach(function (k) {
      var g = el('section', 'tl-group');
      g.appendChild(el('h3', 'tl-date', k === '0' ? t('date.unknown') : fmtDate(k + 'T12:00:00Z')));
      var items = el('div', 'tl-items');
      groups[k].sort(byScore).forEach(function (i) { items.appendChild(card(i)); });
      g.appendChild(items);
      box.appendChild(g);
    });
  }

  function renderStats() {
    var box = $('#stats'); box.textContent = '';
    var src = $('#source'); src.textContent = '';
    if (!state.data) { src.textContent = t('src.fail'); return; }
    var ideas = state.data.ideas;
    var top = ideas.reduce(function (m, i) { return Math.max(m, clamp(i.scores && i.scores.total)); }, 0);
    [[ideas.length, 'stat.total'], [ideas.filter(function (i) { return ['seed', 'proposed', 'prototyped', 'evolve'].indexOf(i.status) >= 0; }).length, 'stat.open'],
      [ideas.filter(function (i) { return i.status === 'approved'; }).length, 'stat.approved'], [top, 'stat.top']].forEach(function (s) {
      var b = el('div', 'stat glass d1'); b.appendChild(el('b', null, num(s[0]))); b.appendChild(el('span', null, t(s[1]))); box.appendChild(b);
    });
    src.textContent = t('src.updated').replace('%d', fmtDate(state.data.updatedAt, true)).replace('%s', t(state.source === 'remote' ? 'src.remote' : 'src.local'));
  }

  function renderRadar() {
    var radar = (state.data && state.data.radar) || {};
    var comp = $('#competitors'), cr = $('#crashes');
    comp.textContent = ''; cr.textContent = '';
    $('#radar-time').textContent = radar.checkedAt ? t('radar.checked').replace('%d', fmtDate(radar.checkedAt, true)) : '';
    var cards = (radar.competitors || []);
    if (!cards.length) comp.appendChild(el('p', 'empty', t('radar.none.comp')));
    cards.forEach(function (c) {
      var it = el('div', 'r-item');
      var h = el('div', 'r-head');
      var u = safeUrl(c.url);
      h.appendChild(u ? link(u, c.name) : el('b', null, c.name));
      if (c.version) h.appendChild(el('span', 'tag', c.version));
      if (c.date) h.appendChild(el('span', 'small muted', fmtDate(c.date)));
      it.appendChild(h);
      if (c.error) it.appendChild(el('p', 'small muted', t('radar.err')));
      if (c.highlights && c.highlights.length) {
        var ul = el('ul'); c.highlights.slice(0, 4).forEach(function (x) { ul.appendChild(el('li', null, x)); }); it.appendChild(ul);
      }
      var better = lang() === 'ar' ? (c.betterAr || c.better) : (c.better || c.betterAr);
      if (better) it.appendChild(el('p', 'better', '↳ ' + better));
      comp.appendChild(it);
    });
    var crashes = (radar.crashes || []);
    if (!crashes.length) cr.appendChild(el('p', 'empty', t('radar.none.crash')));
    crashes.forEach(function (c) {
      var it = el('div', 'r-item');
      var h = el('div', 'r-head');
      h.appendChild(el('code', null, c.signature));
      h.appendChild(el('span', 'tag coral', t('reports').replace('%n', num(c.count || 0))));
      if (c.open) h.appendChild(el('span', 'tag', t('open').replace('%n', num(c.open))));
      it.appendChild(h);
      if (c.issues && c.issues.length) {
        var ul = el('ul');
        c.issues.forEach(function (x) { var li = el('li'); var u = safeUrl(x.url); var label = '#' + x.number + ' ' + (x.title || ''); li.appendChild(u ? link(u, label) : document.createTextNode(label)); ul.appendChild(li); });
        it.appendChild(ul);
      }
      if (c.fix) it.appendChild(el('p', 'fix', t('fix') + c.fix));
      cr.appendChild(it);
    });
  }

  function renderRuns() {
    var box = $('#runs-list'); box.textContent = '';
    var runs = ((state.data && state.data.runs) || []).slice(-8).reverse();
    if (!runs.length) { box.appendChild(el('li', null, t('runs.none'))); return; }
    runs.forEach(function (r) {
      var li = el('li');
      var tm = el('time', null, fmtDate(r.at, true)); tm.dateTime = r.at || ''; li.appendChild(tm);
      li.appendChild(el('span', null, t('run.line').replace('%a', num(r.added || 0)).replace('%r', num(r.rejected || 0)).replace('%e', num(r.evolved || 0)).replace('%u', num(r.duplicates || 0)).replace('%p', num((r.prototypes || []).length))));
      if (r.model) li.appendChild(el('span', 'tag', r.model));
      if (r.dryRun) li.appendChild(el('span', 'tag gold', 'dry-run'));
      if (r.notes && r.notes.length) li.appendChild(el('span', 'small', r.notes.join(' · ')));
      box.appendChild(li);
    });
  }

  function renderAll() { renderStats(); renderIdeas(); renderRadar(); renderRuns(); }

  // ---------- controls ----------
  function pressGroup(sel, attr, value) {
    document.querySelectorAll(sel).forEach(function (b) { b.setAttribute('aria-pressed', String(b.getAttribute(attr) === value)); });
  }
  document.querySelectorAll('[data-cat]').forEach(function (b) {
    b.addEventListener('click', function () { state.cat = b.getAttribute('data-cat'); pressGroup('[data-cat]', 'data-cat', state.cat); renderIdeas(); });
  });
  document.querySelectorAll('[data-view]').forEach(function (b) {
    b.addEventListener('click', function () { state.view = b.getAttribute('data-view'); pressGroup('[data-view]', 'data-view', state.view); renderIdeas(); });
  });
  $('#status-filter').addEventListener('change', function (e) { state.status = e.target.value; renderIdeas(); });

  window.Nile.initLang(T);
  window.Nile.onLang(renderAll);
  window.Nile.initTilt(document, 4);
  load();
})();
