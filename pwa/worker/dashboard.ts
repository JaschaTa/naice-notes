// The /admin page, rendered on the server: a port of design-mockups/admin-02-lean.html filled with
// live data. Every value goes through esc(); the chart's numbers travel as JSON in a non-executable
// script tag. The only script and style carry the request's CSP nonce (see index.ts).
import type { Account, Data, FnError } from './data.ts'
import { LOGOUT_URL } from './auth.ts'

const DB_LIMIT_BYTES = 500 * 1024 * 1024  // Supabase free plan
const TZ = 'Europe/Berlin'

export const esc = (s: unknown) => String(s).replace(/[&<>"']/g, (c) =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]!))

const dayFmt = new Intl.DateTimeFormat('en-GB', { timeZone: TZ, day: 'numeric', month: 'short' })
const timeFmt = new Intl.DateTimeFormat('en-GB', { timeZone: TZ, hour: '2-digit', minute: '2-digit' })
const monthFmt = new Intl.DateTimeFormat('en-GB', { timeZone: TZ, month: 'long' })
const ymd = new Intl.DateTimeFormat('en-CA', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit' })
const berlinDay = (d: Date) => Date.parse(ymd.format(d) + 'T00:00:00Z') / 86400000

export function lastActiveText(d: Date | null, now: Date): string {
  if (!d) return 'Never'
  const days = berlinDay(now) - berlinDay(d)
  return days <= 0 ? 'Today' : days === 1 ? 'Yesterday' : days < 7 ? `${days} days ago` : dayFmt.format(d)
}

export function errorTimeText(d: Date, now: Date): string {
  const mins = Math.round((now.getTime() - d.getTime()) / 60000)
  if (mins < 60) return `${Math.max(1, mins)} min ago`
  if (mins < 24 * 60) return `${Math.round(mins / 60)} h ago`
  return `${dayFmt.format(d)}, ${timeFmt.format(d)}`
}

// Under $1 with three decimals, so a month of fractions of a cent doesn't read as $0.01.
export const usd = (v: number) => '$' + (v > 0 && v < 1 ? v.toFixed(3) : v.toFixed(2))
const mb = (bytes: number) => `${Math.max(1, Math.round(bytes / 1024 / 1024))} MB`

function status(level: 'good' | 'warn' | 'crit', text: string): string {
  const icon = level === 'good' ? '✓' : level === 'warn' ? '!' : '✕'
  return `<span class="status ${level}"><i>${icon}</i>${esc(text)}</span>`
}

// valueHtml and footHtml are inserted as HTML: escape anything data-derived before passing it.
function tile(label: string, valueHtml: string, footHtml: string): string {
  return `<div class="card tile c3"><div class="label">${esc(label)}</div><div class="value">${valueHtml}</div><div class="foot">${footHtml}</div></div>`
}

// The fill is the used share; yellow from 70%, red from 90%. amt is plain text, bold part first.
function meter(name: string, used: number, max: number, amt: [bold: string, rest: string], why: string,
               words: [warn: string, crit: string] = ['Getting close', 'Near limit']): string {
  const p = max > 0 ? used / max : 0
  const cls = p >= 0.9 ? 'crit' : p >= 0.7 ? 'warn' : ''
  const st = p >= 0.9 ? status('crit', words[1]) : p >= 0.7 ? status('warn', words[0]) : ''
  return `<div class="meter"><div class="top-row"><span class="name">${esc(name)}</span><span class="amt"><b>${esc(amt[0])}</b> ${esc(amt[1])}</span></div>
    <div class="track" role="meter" aria-valuemin="0" aria-valuemax="${max}" aria-valuenow="${used}" aria-label="${esc(name)}"><div class="fill ${cls}" style="width:${Math.min(100, Math.max(1, p * 100)).toFixed(1)}%"></div></div>
    <div class="why">${st}<span>${esc(why)}</span></div></div>`
}

const unavailable = (what: string) => `<p class="muted">${esc(what)} unavailable right now.</p>`

function accountsTable(accounts: Account[], now: Date): string {
  const rows = accounts.map((a, i) => `<tr${i >= 8 ? ' class="extra"' : ''}><td>${esc(a.email)}</td><td>${esc(dayFmt.format(a.joined))}</td><td>${esc(lastActiveText(a.lastActive, now))}</td><td class="n">${a.notes}</td></tr>`).join('')
  return `<div class="tbl-wrap"><table><thead><tr><th>Account</th><th>Joined</th><th>Last active</th><th class="n">Notes</th></tr></thead><tbody>${rows}</tbody></table></div>
    ${accounts.length > 8 ? `<button class="more" id="more" data-all="Show all ${accounts.length}">Show all ${accounts.length}</button>` : ''}`
}

function errorsList(errors: FnError[], now: Date): string {
  if (!errors.length) return `<p class="muted">No errors in the last 30 days.</p>`
  return `<ul class="errs">${errors.map((e) => `<li><span class="muted">${esc(errorTimeText(e.at, now))}</span><span><code>${esc(e.fn)}</code></span><span class="e-msg">${esc(e.code ?? '—')}</span><span class="muted">${e.status}</span></li>`).join('')}</ul>`
}

export function renderDashboard(data: Data, email: string, nonce: string, now = new Date()): string {
  const { db, credit } = data
  const o = db?.overview

  const tiles = [
    o ? tile('Accounts', String(o.accounts), `<span class="delta">+${o.new7d}</span> this week`) : tile('Accounts', '—', 'Database unavailable'),
    o ? tile('Active this week', String(o.active7d), `${o.accounts ? Math.round(100 * o.active7d / o.accounts) : 0}% of accounts had the app open`) : tile('Active this week', '—', ''),
    credit?.usageMonth != null
      ? tile(`AI spend in ${monthFmt.format(now)}`, esc(usd(credit.usageMonth)), 'Voice notes and recipe scans')
      : tile('AI spend this month', '—', 'OpenRouter unavailable'),
    o ? tile('Errors this week', String(o.errors7d), o.errors24h ? status('warn', `${o.errors24h} in the last 24 h`) : status('good', 'Nothing failing now'))
      : tile('Errors this week', '—', ''),
  ].join('')

  const meters = [
    credit?.bought != null && credit.balance != null
      ? meter('OpenRouter balance', credit.bought - credit.balance, credit.bought, [usd(credit.balance), `left of ${usd(credit.bought)}`],
              'Voice notes and recipe scans stop at $0.', ['Getting low', 'Almost empty']) : '',
    o ? meter('Database', o.dbBytes, DB_LIMIT_BYTES, [mb(o.dbBytes), `of ${mb(DB_LIMIT_BYTES)}`], 'Supabase. Sync goes read-only.') : '',
  ].join('')

  const chartData = JSON.stringify(o?.notesPerDay ?? []).replace(/</g, '\\u003c')

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
<meta name="robots" content="noindex, nofollow" />
<title>Naice Notes admin</title>
<link rel="icon" href="/favicon.png" />
<style nonce="${nonce}">${CSS}</style>
</head>
<body>
<div class="wrap">
<header>
  <div class="brand"><img src="/icon-192.png" alt="" /> Naice Notes <span class="tag">Admin</span></div>
  <span class="muted updated">Loaded ${esc(timeFmt.format(now))}</span>
  <button class="icon-btn" id="refresh" title="Refresh" aria-label="Refresh"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M20 12a8 8 0 1 1-2.34-5.66"/><path d="M20 4v5h-5"/></svg></button>
  <button class="icon-btn" id="theme" title="Theme: follows device" aria-label="Theme"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="8"/><path d="M12 4a8 8 0 0 1 0 16z" fill="currentColor"/></svg></button>
</header>

<div class="grid">
  ${tiles}

  <div class="card c8" id="notesCard">
    <div class="card-h"><div><h2>Notes added per day</h2><div class="sub">Last 30 days, all accounts, without the example notes</div></div>
      ${o ? '<div class="right"><button class="view-toggle" id="viewToggle">Table</button></div>' : ''}</div>
    ${o ? `<div class="chart-view"><div class="chart" id="notesChart"></div></div><div class="table-view"><div class="tbl-wrap"><table><thead><tr><th>Day</th><th class="n">Notes added</th></tr></thead><tbody>${
      [...o.notesPerDay].reverse().map((d) => `<tr><td>${esc(d.day)}</td><td class="n">${d.n}</td></tr>`).join('')}</tbody></table></div></div>` : unavailable('Notes')}
  </div>
  <div class="card c4">
    <div class="card-h"><div><h2>Limits</h2><div class="sub">What stops the app when it runs out</div></div></div>
    ${meters || unavailable('Limits')}
  </div>

  <div class="card c12">
    <div class="card-h"><div><h2>Accounts</h2><div class="sub">Most recently active first</div></div></div>
    ${db ? accountsTable(db.accounts, now) : unavailable('Accounts')}
    <p class="note">Counts and dates only. Note text and list names never reach this page.</p>
  </div>

  <div class="card c12">
    <div class="card-h"><div><h2>Recent errors</h2><div class="sub">Function, error code and status, never the request</div></div></div>
    ${db ? errorsList(db.errors, now) : unavailable('Errors')}
  </div>
</div>

<footer>Signed in as ${esc(email)} · <a href="${LOGOUT_URL}">Sign out</a></footer>
</div>
<div id="tip" role="status" aria-live="polite"></div>
<script type="application/json" id="notesData">${chartData}</script>
<script nonce="${nonce}">${SCRIPT}</script>
</body>
</html>`
}

const CSS = `
:root{color-scheme:light;--page:#f4f3f6;--card:#fff;--card-high:#ebe9ee;--ink:#1b1b1f;--ink2:#64636d;--grid:#e7e7e7;--axis:#c2c2c2;--line:rgba(11,11,11,.09);--wash:rgba(11,11,11,.04);--accent:#f0806a;--accent-ink:#d4503a;--s1:#257de0;--track:#cce3fd;--good:#0aac23;--warn:#fbb315;--crit:#dc3c3d;--up:#006c10;font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif;-webkit-font-smoothing:antialiased}
:root[data-theme=dark]{color-scheme:dark;--page:#131316;--card:#1c1c20;--card-high:#2a2a2e;--ink:#e4e2e6;--ink2:#a3a1ad;--grid:#2c2c31;--axis:#4a4a50;--line:rgba(255,255,255,.08);--wash:rgba(255,255,255,.045);--accent-ink:#f0806a;--s1:#338ced;--track:#22344c;--up:#53c556}
@media (prefers-color-scheme:dark){:root:not([data-theme=light]){color-scheme:dark;--page:#131316;--card:#1c1c20;--card-high:#2a2a2e;--ink:#e4e2e6;--ink2:#a3a1ad;--grid:#2c2c31;--axis:#4a4a50;--line:rgba(255,255,255,.08);--wash:rgba(255,255,255,.045);--accent-ink:#f0806a;--s1:#338ced;--track:#22344c;--up:#53c556}}
*{box-sizing:border-box}body{margin:0;background:var(--page);color:var(--ink);font-size:14px;line-height:1.45}button{font:inherit;color:inherit}a{color:var(--accent-ink)}.muted{color:var(--ink2)}
.wrap{max-width:1040px;margin:0 auto;padding:0 20px}
header{display:flex;align-items:center;gap:10px;padding:18px 0 6px}.brand{display:flex;align-items:center;gap:10px;font-weight:650;font-size:16px}.brand img{width:30px;height:30px;border-radius:8px}
.tag{font-size:11px;font-weight:650;letter-spacing:.04em;text-transform:uppercase;color:var(--page);background:var(--ink);border-radius:6px;padding:2px 6px}header .updated{margin-left:auto;font-size:13px}
.icon-btn{width:34px;height:34px;border-radius:10px;border:0;background:transparent;cursor:pointer;display:grid;place-items:center;color:var(--ink2)}.icon-btn:hover{background:var(--wash);color:var(--ink)}.icon-btn svg{width:18px;height:18px}
.grid{display:grid;grid-template-columns:repeat(12,minmax(0,1fr));gap:14px;margin-top:14px}.c3{grid-column:span 3}.c4{grid-column:span 4}.c8{grid-column:span 8}.c12{grid-column:span 12}
.card{background:var(--card);border-radius:16px;box-shadow:0 0 0 1px var(--line);padding:16px 18px;min-width:0}.card-h{display:flex;align-items:flex-start;gap:10px;margin-bottom:12px}.card-h h2{margin:0;font-size:15px;font-weight:650}.card-h .sub{color:var(--ink2);font-size:13px;margin-top:1px}.card-h .right{margin-left:auto}
.view-toggle{border:0;background:var(--card-high);color:var(--ink2);border-radius:8px;padding:4px 9px;font-size:12px;font-weight:600;cursor:pointer}.view-toggle:hover{color:var(--ink)}
.table-view{display:none}.card.as-table .table-view{display:block}.card.as-table .chart-view{display:none}
.tile .label{color:var(--ink2);font-size:13px;font-weight:550}.tile .value{font-size:32px;font-weight:650;letter-spacing:-.01em;line-height:1.15;margin:4px 0 2px}.tile .foot{font-size:12.5px;color:var(--ink2)}.delta{font-weight:650;color:var(--up);font-variant-numeric:tabular-nums}
.status{display:inline-flex;align-items:center;gap:5px;font-weight:600;font-size:12.5px;color:var(--ink)}.status i{width:15px;height:15px;border-radius:50%;display:grid;place-items:center;font-style:normal;font-size:10px;font-weight:800;color:#fff}.status.good i{background:var(--good)}.status.warn i{background:var(--warn);color:#0b0b0b;border-radius:3px}.status.crit i{background:var(--crit);border-radius:3px}
.chart svg{display:block;width:100%;overflow:visible}.chart svg:focus{outline:none}.chart svg:focus-visible{outline:2px solid var(--accent);outline-offset:4px;border-radius:6px}.axis-text{font-size:11px;fill:var(--ink2);font-variant-numeric:tabular-nums}
.meter+.meter{margin-top:18px}.meter .top-row{display:flex;align-items:baseline;gap:8px;margin-bottom:6px}.meter .name{font-weight:600}.meter .amt{margin-left:auto;font-variant-numeric:tabular-nums;color:var(--ink2);font-size:13px;white-space:nowrap}.meter .amt b{color:var(--ink)}
.meter .track{height:8px;border-radius:999px;background:var(--track);overflow:hidden}.meter .fill{height:100%;border-radius:999px;background:var(--s1)}.meter .fill.warn{background:var(--warn)}.meter .fill.crit{background:var(--crit)}.meter .why{font-size:12px;color:var(--ink2);margin-top:5px;display:flex;gap:8px;align-items:center;flex-wrap:wrap}
.tbl-wrap{overflow-x:auto;margin:0 -18px;padding:0 18px}table{border-collapse:collapse;width:100%;font-size:13px}th{text-align:left;font-weight:600;color:var(--ink2);font-size:12px;padding:8px 10px;border-bottom:1px solid var(--line);white-space:nowrap}td{padding:9px 10px;border-bottom:1px solid var(--line);white-space:nowrap}tr:last-child td{border-bottom:0}th.n,td.n{text-align:right;font-variant-numeric:tabular-nums}tbody tr:hover td{background:var(--wash)}
tr.extra{display:none}.show-all tr.extra{display:table-row}.more{margin-top:10px;border:0;background:none;color:var(--accent-ink);font-weight:600;cursor:pointer;padding:4px 0}.note{font-size:12.5px;color:var(--ink2);margin:10px 0 0}
.errs{list-style:none;margin:0;padding:0}.errs li{display:grid;grid-template-columns:120px 110px 1fr auto;gap:12px;padding:9px 0;border-bottom:1px solid var(--line);align-items:center;font-size:13px}.errs li:last-child{border-bottom:0}code{font-size:12px;background:var(--card-high);padding:1px 6px;border-radius:5px}
#tip{position:fixed;z-index:50;pointer-events:none;background:var(--card);color:var(--ink);border-radius:10px;box-shadow:0 0 0 1px var(--line),0 8px 24px rgba(0,0,0,.14);padding:8px 10px;font-size:12.5px;opacity:0;transition:opacity .08s}#tip.on{opacity:1}#tip .t-head{color:var(--ink2);font-size:12px;margin-bottom:2px}#tip strong{font-variant-numeric:tabular-nums;font-weight:650}
footer{padding:18px 0 40px;color:var(--ink2);font-size:12.5px}
@media (max-width:860px){.c3{grid-column:span 6}.c4,.c8{grid-column:span 12}}
@media (max-width:560px){.wrap{padding:0 14px}.grid{gap:10px}.card{padding:14px}.tbl-wrap{margin:0 -14px;padding:0 14px}.tile .value{font-size:26px}header .updated{display:none}header #refresh{margin-left:auto}.errs li{grid-template-columns:1fr auto;gap:2px 10px}.errs li .e-msg{grid-column:1/-1}}
`

// Column chart (one series; the column band is the hover target, arrow keys move focus), the
// table toggle, "show all" accounts, refresh and the theme switch.
const SCRIPT = `
(() => {
const $ = (s) => document.querySelector(s);
const MON = ['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
const fmt = (iso) => { const [, m, d] = iso.split('-').map(Number); return d + ' ' + MON[m - 1]; };
const rows = JSON.parse($('#notesData').textContent || '[]');
const notes = rows.map((r) => r.n), labels = rows.map((r) => fmt(r.day));

function chart(host) {
  if (!host || !notes.length) return;
  const W = Math.max(260, host.clientWidth), H = 220, m = { t: 16, r: 8, b: 24, l: 30 };
  const n = notes.length, iw = W - m.l - m.r, ih = H - m.t - m.b, band = iw / n, bw = Math.min(24, band * .62);
  const max = Math.max(4, ...notes), raw = max / 4, p = 10 ** Math.floor(Math.log10(raw)), f = raw / p;
  const step = (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p, top = Math.ceil(max / step) * step;
  const ys = (v) => m.t + ih - v / top * ih, xAt = (i) => m.l + band * i + band / 2;
  let g = '';
  for (let v = 0; v <= top + 1e-9; v += step) {
    if (v) g += '<line x1="' + m.l + '" x2="' + (W - m.r) + '" y1="' + ys(v) + '" y2="' + ys(v) + '" style="stroke:var(--grid)"/>';
    g += '<text class="axis-text" x="' + (m.l - 8) + '" y="' + (ys(v) + 4) + '" text-anchor="end">' + Math.round(v) + '</text>';
  }
  g += '<line x1="' + m.l + '" x2="' + (W - m.r) + '" y1="' + (m.t + ih) + '" y2="' + (m.t + ih) + '" style="stroke:var(--axis)"/><g class="hover"></g>';
  notes.forEach((v, i) => {
    if (v > 0) {
      const x = xAt(i) - bw / 2, y = ys(v), r = Math.min(4, bw / 2, (m.t + ih) - y), b = m.t + ih;
      g += '<path d="M' + x + ',' + b + 'V' + (y + r) + 'Q' + x + ',' + y + ' ' + (x + r) + ',' + y + 'H' + (x + bw - r) + 'Q' + (x + bw) + ',' + y + ' ' + (x + bw) + ',' + (y + r) + 'V' + b + 'Z" style="fill:var(--s1)"/>';
    }
    g += '<rect class="hit" data-i="' + i + '" x="' + (m.l + band * i) + '" y="' + m.t + '" width="' + band + '" height="' + ih + '" fill="transparent"/>';
  });
  const last = n - 1;
  g += '<text x="' + xAt(last) + '" y="' + (ys(notes[last]) - 5) + '" text-anchor="middle" style="font-size:11.5px;font-weight:650;fill:var(--ink)">' + notes[last] + '</text>';
  const k = Math.max(2, Math.min(6, Math.floor(iw / 70)));
  [...new Set([...Array(k)].map((_, j) => Math.round(j * (n - 1) / (k - 1))))].forEach((i) =>
    g += '<text class="axis-text" x="' + xAt(i) + '" y="' + (H - 6) + '" text-anchor="middle">' + labels[i] + '</text>');
  host.innerHTML = '<svg viewBox="0 0 ' + W + ' ' + H + '" width="' + W + '" height="' + H + '" tabindex="0" role="img" aria-label="Notes added per day, last 30 days">' + g + '</svg>';

  const svg = host.querySelector('svg'), hov = svg.querySelector('.hover'), tip = $('#tip');
  let cur = -1;
  const show = (i, cx, cy) => {
    cur = i;
    hov.innerHTML = '<rect x="' + (m.l + band * i) + '" y="' + m.t + '" width="' + band + '" height="' + ih + '" style="fill:var(--wash)"/>';
    tip.innerHTML = '<div class="t-head">' + labels[i] + '</div><strong>' + notes[i] + '</strong> <span class="muted">notes added</span>';
    if (cx == null) { const r = svg.getBoundingClientRect(); cx = r.left + xAt(i) * r.width / W; cy = r.top + m.t; }
    tip.classList.add('on');
    const tr = tip.getBoundingClientRect();
    tip.style.left = Math.max(8, cx + 14 + tr.width > innerWidth - 8 ? cx - tr.width - 14 : cx + 14) + 'px';
    tip.style.top = Math.max(8, cy + 14) + 'px';
  };
  const clear = () => { hov.innerHTML = ''; tip.classList.remove('on'); };
  svg.querySelectorAll('.hit').forEach((el) => el.addEventListener('pointermove', (e) => show(+el.dataset.i, e.clientX, e.clientY)));
  svg.addEventListener('pointerleave', clear);
  svg.addEventListener('blur', clear);
  svg.addEventListener('keydown', (e) => {
    if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
    e.preventDefault(); show(Math.max(0, Math.min(n - 1, cur < 0 ? n - 1 : cur + (e.key === 'ArrowRight' ? 1 : -1))));
  });
}
chart($('#notesChart'));
let rT; addEventListener('resize', () => { clearTimeout(rT); rT = setTimeout(() => chart($('#notesChart')), 120); });

const vt = $('#viewToggle');
if (vt) vt.addEventListener('click', () => { const c = $('#notesCard'); c.classList.toggle('as-table'); vt.textContent = c.classList.contains('as-table') ? 'Chart' : 'Table'; });
const more = $('#more');
if (more) more.addEventListener('click', () => { const t = more.previousElementSibling; t.classList.toggle('show-all'); more.textContent = t.classList.contains('show-all') ? 'Show fewer' : more.dataset.all; });
$('#refresh').addEventListener('click', () => location.reload());
const themes = [['auto', 'Theme: follows device'], ['light', 'Theme: light'], ['dark', 'Theme: dark']];
let t = 0;
$('#theme').addEventListener('click', () => {
  t = (t + 1) % 3; const [name, label] = themes[t];
  if (name === 'auto') document.documentElement.removeAttribute('data-theme'); else document.documentElement.dataset.theme = name;
  $('#theme').title = label;
});
})();
`
