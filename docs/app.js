// GLCHD Mods download page: lists every mod jar from the GitHub releases.
(function () {
  const OWNER = 'glchedmc', REPO = 'mods';
  const API = 'https://api.github.com/repos/' + OWNER + '/' + REPO;
  const SRC = 'https://github.com/' + OWNER + '/' + REPO + '/tree/main/';
  const DL = (tag, name) => 'https://github.com/' + OWNER + '/' + REPO + '/releases/download/' + encodeURIComponent(tag) + '/' + encodeURIComponent(name);
  const JAR = /^(.+)-(\d+\.\d+(?:\.\d+)?(?:[-+][^+]*)?)\+mc(\d+(?:\.\d+)*)\.jar$/i;

  const icons = () => { try { window.lucide && window.lucide.createIcons(); } catch (e) { /* icons optional */ } };
  icons();
  const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const kb = (n) => (!n ? '' : n >= 1e6 ? (n / 1e6).toFixed(1) + ' MB' : Math.round(n / 1024) + ' KB');
  const cmp = (a, b) => {
    const pa = String(a).split(/[.-]/).map((x) => parseInt(x, 10) || 0), pb = String(b).split(/[.-]/).map((x) => parseInt(x, 10) || 0);
    for (let i = 0; i < Math.max(pa.length, pb.length); i++) if ((pa[i] || 0) !== (pb[i] || 0)) return (pa[i] || 0) - (pb[i] || 0);
    return 0;
  };
  async function getJSON(url) {
    const r = await fetch(url, { headers: { Accept: 'application/vnd.github+json' } });
    if (!r.ok) throw new Error(url + ' -> ' + r.status);
    return r.json();
  }

  let meta = { mods: [], releaseTag: '' };
  let assets = [];      // { name, size, url, tag, order }
  let live = false;
  let groups = [];
  let mcFilter = 'all';

  // Live assets from all releases (newest first). Falls back to mods.json + direct download URLs.
  async function loadLive() {
    const list = (await getJSON(API + '/releases?per_page=100')).filter((r) => !r.draft);
    const out = [];
    list.forEach((r, order) => (r.assets || []).forEach((a) => {
      if (/\.jar$/i.test(a.name)) out.push({ name: a.name, size: a.size, url: a.browser_download_url, tag: r.tag_name, order, date: r.published_at });
    }));
    if (!out.length) throw new Error('no assets');
    return { assets: out, latest: list[0] };
  }
  function fallbackAssets() {
    const tag = meta.releaseTag || 'latest';
    return meta.mods.flatMap((m) => (m.files || []).map((f) => ({ name: f.name, size: f.size, url: DL(tag, f.name), tag, order: 0 })));
  }

  function build() {
    const bySlug = new Map();
    for (const m of meta.mods) bySlug.set(m.slug, { ...m, jars: {} });
    for (const a of assets) {
      const mm = a.name.match(JAR);
      if (!mm) continue;
      const slug = mm[1], ver = mm[2], mc = mm[3];
      let g = bySlug.get(slug);
      if (!g) {
        // New jar not listed in mods.json yet: still show it.
        g = { slug, name: slug.replace(/[-_]+/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase()), description: '', folder: '', category: 'New', jars: {}, unlisted: true };
        bySlug.set(slug, g);
      }
      const cur = g.jars[mc];
      // Prefer the newest release, then the highest mod version.
      if (!cur || a.order < cur.order || (a.order === cur.order && cmp(ver, cur.ver) > 0)) g.jars[mc] = { ...a, ver, mc };
    }
    groups = [...bySlug.values()].map((g) => {
      const mcs = Object.keys(g.jars).sort(cmp);
      const vers = [...new Set(mcs.map((mc) => g.jars[mc].ver))].sort(cmp);
      return { ...g, mcs, version: vers[vers.length - 1] || '' };
    }).sort((a, b) => a.name.localeCompare(b.name));
  }

  function dlBtn(g, mc, pref) {
    const j = g.jars[mc];
    if (!j) return '<span class="btn none" aria-disabled="true"><span class="lbl">' + mc + '</span><span class="sz">not available</span></span>';
    return '<a class="btn' + (pref ? ' pref' : '') + '" href="' + esc(j.url) + '" title="' + esc(j.name) + '" download><span class="lbl"><i data-lucide="download"></i>Download ' + mc + '</span><span class="sz">' + esc(kb(j.size) || j.name) + '</span></a>';
  }

  function render() {
    const q = (document.getElementById('q').value || '').trim().toLowerCase();
    const grid = document.getElementById('grid');
    const shown = groups.filter((g) => {
      if (mcFilter !== 'all' && !g.jars[mcFilter]) return false;
      if (!q) return true;
      return [g.name, g.description, g.slug, g.category, g.command, g.folder].join(' ').toLowerCase().includes(q);
    });
    grid.innerHTML = shown.map((g) => {
      const extra = g.mcs.filter((mc) => mc !== '26.4' && mc !== '26.3').map((mc) => '<a class="extra" href="' + esc(g.jars[mc].url) + '">Download ' + esc(mc) + ' · ' + esc(kb(g.jars[mc].size)) + '</a>').join('');
      const anyJar = g.mcs.length > 0;
      const folder = g.folder ? '<a href="' + SRC + encodeURIComponent(g.folder) + '" target="_blank" rel="noopener"><i data-lucide="folder-git-2"></i>' + esc(g.folder) + '</a>' : '';
      const cmd = g.command ? '<code>' + esc(g.command) + '</code>' : '';
      return '<article class="card glass mod">' +
        '<div class="card-head"><span class="ico"><i data-lucide="box"></i></span><div><h3>' + esc(g.name) + '</h3><p class="cat">' + esc(g.category || '') + '</p></div>' +
        (g.version ? '<span class="vbadge">v' + esc(g.version) + '</span>' : '') + '</div>' +
        (g.description ? '<p class="desc" title="' + esc(g.description) + '">' + esc(g.description) + '</p>' : '') +
        '<div class="meta">' + folder + cmd + '</div>' +
        (anyJar ? '<div class="dls">' + dlBtn(g, '26.4', mcFilter === '26.4') + dlBtn(g, '26.3', mcFilter === '26.3') + extra + '</div>'
                : '<div class="dls"><span class="btn none" style="grid-column:1/-1" aria-disabled="true"><span class="lbl">No jar on the release yet</span></span></div>') +
        '</article>';
    }).join('');
    document.getElementById('empty').hidden = shown.length > 0;
    const jars = shown.reduce((n, g) => n + g.mcs.filter((mc) => mcFilter === 'all' || mc === mcFilter).length, 0);
    document.getElementById('count').textContent = shown.length + ' mod' + (shown.length === 1 ? '' : 's') + ' · ' + jars + ' jar' + (jars === 1 ? '' : 's') + (mcFilter !== 'all' ? ' for Minecraft ' + mcFilter : '');
    icons();
  }

  function stats() {
    const withJar = groups.filter((g) => g.mcs.length);
    const n = (mc) => groups.filter((g) => g.jars[mc]).length;
    document.getElementById('stats').innerHTML =
      '<span class="stat glass"><b>' + groups.length + '</b>mods</span>' +
      '<span class="stat glass"><b>' + assets.length + '</b>jars</span>' +
      '<span class="stat glass"><b>' + n('26.4') + '</b>for 26.4</span>' +
      '<span class="stat glass"><b>' + n('26.3') + '</b>for 26.3</span>';
  }

  document.getElementById('q').addEventListener('input', render);
  document.querySelectorAll('.pill').forEach((p) => p.addEventListener('click', () => {
    mcFilter = p.dataset.mc;
    document.querySelectorAll('.pill').forEach((x) => x.classList.toggle('on', x === p));
    render();
  }));

  (async () => {
    try { meta = await (await fetch('mods.json', { cache: 'no-cache' })).json(); } catch (e) { meta = { mods: [] }; }
    let latest = null;
    try { const r = await loadLive(); assets = r.assets; latest = r.latest; live = true; }
    catch (e) { assets = fallbackAssets(); }
    build();
    stats();
    render();
    const vt = document.getElementById('verText');
    if (live && latest) {
      const d = latest.published_at ? new Date(latest.published_at).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' }) : '';
      vt.textContent = 'Release ' + latest.tag_name + (d ? ' · updated ' + d : '');
    } else {
      vt.textContent = 'Release ' + (meta.releaseTag || '') + ' · showing saved list';
    }
  })();
})();
