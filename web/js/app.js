import * as C from './core.js';
import { Auth, TasksApi } from './api.js';
import { demoApi } from './demo.js';

const { NotesFields: N } = C;
const $ = (s, r = document) => r.querySelector(s);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const DEMO = new URLSearchParams(location.search).get('demo') === '1';

// ───────────── ustawienia (tylko w tej przeglądarce) ─────────────
const SKEY = 'drewlist.settings';
const DEFAULTS = { clientId: '', listId: '', price: '', price25: '', price33: '', price20: '', pricePallet: '', priceScinki: '', limit: '25', workDays: [1, 2, 3, 4, 5], overrides: {}, holidays: true, completedDays: 60, settlementSince: 0, settlementHistory: [] };
const loadSettings = () => { try { return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(SKEY) || '{}') }; } catch { return { ...DEFAULTS }; } };
const saveSettings = () => localStorage.setItem(SKEY, JSON.stringify(S.settings));

const S = {
  settings: loadSettings(), api: null, user: null,
  lists: [], listId: null, orders: [], loading: false, error: null,
  view: 'list', q: '', calMonth: C.todayStr().slice(0, 7), calSel: null,
  modal: null, menu: null, expandedWarn: new Set(), counts: {}, coins: false,
};
if (DEMO) { S.settings = { ...DEFAULTS, listId: 'demo-list', price: '300', price25: '300', price33: '330', pricePallet: '180', priceScinki: '120', settlementSince: Date.now() - 4 * 864e5 }; }
const prices = () => C.parsePrices(S.settings);
const limit = () => C.Prices.parse(S.settings.limit) || C.DEFAULT_LIMIT;
const working = (d) => C.isWorking(d, S.settings.workDays, S.settings.overrides, S.settings.holidays);

function toast(msg, err = false) {
  const t = $('#toast'); t.textContent = msg; t.className = 'toast' + (err ? ' err' : ''); t.hidden = false;
  clearTimeout(toast.t); toast.t = setTimeout(() => (t.hidden = true), err ? 6000 : 2600);
}

// ───────────── dane ─────────────
async function loadOrders() {
  S.loading = true; S.error = null; render();
  try {
    const tasks = await S.api.tasks(S.listId, Number(S.settings.completedDays) || 0);
    S.orders = tasks.map((t) => C.orderFromTask(t, S.listId));
  } catch (e) { S.error = e.message; }
  S.loading = false; render();
}
async function boot() {
  const cfg = (window.DREWLIST_CONFIG || {}).clientId || '';
  const clientId = S.settings.clientId || cfg;
  if (DEMO) { S.api = demoApi(); S.user = 'Tryb demo'; await afterLogin(); return; }
  if (!clientId) { S.view = 'login'; render(); return; }
  try {
    await Auth.init(clientId);
    S.api = TasksApi;
    if (Auth.restore()) await afterLogin(); else { S.view = 'login'; render(); }
  } catch (e) { S.view = 'login'; S.error = e.message; render(); }
}
async function afterLogin() {
  S.view = 'list';
  const qp = new URLSearchParams(location.search);
  if (DEMO && qp.get('view')) S.view = qp.get('view');
  if (DEMO && qp.get('sel')) S.calSel = qp.get('sel');
  try {
    S.lists = await S.api.lists();
    S.listId = S.lists.find((l) => l.id === S.settings.listId)?.id ?? (S.lists.length === 1 ? S.lists[0].id : null);
    if (!S.listId) { S.view = 'pick'; render(); return; }
    await loadOrders();
    const qp2 = new URLSearchParams(location.search);
    if (DEMO && qp2.get('open') === 'new') openForm(null);
    if (DEMO && qp2.get('open') === 'edit') openForm(S.orders.find((o) => N.isVip(o.notes) && N.doc(o.notes)?.kind === 'faktura'));
    if (DEMO && qp2.get('open') === 'history') { S.modal = { type: 'history', phone: '600123456' }; render(); }
  } catch (e) { S.error = e.message; S.view = 'login'; render(); }
}
async function signIn() {
  try { await Auth.request(true); S.user = 'Google'; await afterLogin(); } catch (e) { toast(e.message, true); }
}
const byId = (id) => S.orders.find((o) => o.id === id);
async function patchOrder(o, body) {
  try {
    const t = await S.api.patch(S.listId, o.id, body);
    Object.assign(o, C.orderFromTask({ ...t }, S.listId)); toast('Zapisano'); render();
  } catch (e) { toast(e.message, true); }
}
const stamp = () => new Date();
function setDoneBody(o, done, cancelled = false) {
  let n = o.notes;
  if (!done) n = N.withoutStatusLine(n);
  if (done && cancelled) n = N.withCancelled(n, true);
  n = N.withDates(n, N.created(n), done ? (N.completed(n) ?? stamp()) : null);
  const b = { status: done ? 'completed' : 'needsAction', notes: n };
  if (!done) b.completed = null;
  return b;
}
const orderName = (o) => { const p = C.phonesOf(o)[0]; return p ? C.PhoneUtils.short(p) : (N.address(o.notes) ?? '(bez nazwy)').slice(0, 16); };

// ───────────── widoki ─────────────
function visible(list) {
  const q = S.q.trim().toLowerCase(); if (!q) return list;
  const digits = q.replace(/\D/g, '');
  return list.filter((o) => (o.title + '\n' + o.notes).toLowerCase().includes(q) || (digits.length >= 3 && C.phonesOf(o).some((p) => p.includes(digits.slice(-9)))));
}
function tagsHtml(o) {
  const t = [];
  const w = N.warning(o.notes);
  if (w != null && w !== '' && !C.isDone(o)) { const exp = S.expandedWarn.has(o.id); t.push(`<span class="tag warn ${exp ? '' : 'short'}" data-act="togglewarn" data-id="${o.id}">⚠ ${esc(w)}</span>`); }
  if (N.isVip(o.notes)) { const c = N.vipColor(o.notes); const d = N.vipDesc(o.notes); t.push(`<span class="tag vip" style="background:${c.bg};color:${c.fg}">${esc(d ? 'VIP ' + d.toLowerCase() : 'VIP')}</span>`); }
  const doc = N.doc(o.notes); if (doc) t.push(`<span class="tag doc">${esc(N.docLabel(doc))}</span>`);
  const own = N.price(o.notes); if (own != null) t.push(`<span class="tag price">${esc(N.priceLabel(own))}</span>`);
  const del = N.delivery(o.notes); if (del != null) t.push(`<span class="tag del">${esc(N.deliveryLabel(del))}${N.vehicle(o.notes) ? ' • ' + (N.vehicle(o.notes) === 'duze' ? 'duże' : 'małe') + ' auto' : ''}</span>`);
  if (C.isStarred(o) && !C.isDone(o)) t.push('<span class="tag star">★ ważne</span>');
  if (C.isPayLater(o)) t.push('<span class="tag pay">Zapłaci później</span>');
  if (N.isOffice(o.notes)) t.push('<span class="tag ok">Zapłacone w biurze</span>');
  if (C.isCancelled(o)) t.push('<span class="tag pay">Rezygnacja</span>');
  return t.length ? `<div class="tags">${t.join('')}</div>` : '';
}
function cardHtml(o) {
  const done = C.isDone(o);
  const phones = C.phonesOf(o);
  const addrs = N.addresses(o.notes);
  const notes = N.preview(o.notes);
  const mp = C.mpOf(o.title), a = C.Assortment.of(o.title, o.notes);
  const d = C.dueDay(o); const cd = C.completedDay(o);
  const amt = C.amountOf(o, prices());
  const meta = [done ? (cd ? 'Zrealizowano ' + C.dayLabel(cd) : '') : (d ? C.dayLabel(d) : 'bez terminu'), amt > 0 ? C.fmtZl(amt) : '', C.Assortment.labels[a] !== 'Drewno' ? C.Assortment.labels[a] : ''].filter(Boolean).join(' • ');
  const car = N.vehicle(o.notes);
  const carWarn = car && mp > C.CARS[car].maxMp ? `<div class="warnbox">⚠ ${mp} mp przekracza limit auta (${C.CARS[car].maxMp} mp)</div>` : '';
  return `<article class="card ${done ? 'done' : ''} ${C.isCancelled(o) ? 'cancelled' : ''}" data-id="${o.id}">
    ${tagsHtml(o)}
    <div class="title">${esc(o.title || '(bez tytułu)')}</div>
    <div class="meta">${esc(meta)}</div>${carWarn}
    <div class="btnrow">${phones.map((p) => `<a class="pill phone" href="tel:${esc(C.PhoneUtils.pretty(p).replace(/\s/g, ''))}">📞 ${esc(C.PhoneUtils.short(p))}</a>`).join('')}
      ${addrs.map((x) => `<a class="pill addr" target="_blank" rel="noopener" href="https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(x)}">📍 ${esc(x)}</a>`).join('')}</div>
    ${notes ? `<div class="notes">${esc(notes)}</div>` : ''}
    <div class="actions">
      ${done ? `<button class="btn sm" data-act="reopen" data-id="${o.id}">↩ Przywróć</button>` : `<button class="btn good sm" data-act="done" data-id="${o.id}">✓ Zrealizowane</button>`}
      <button class="btn sm" data-act="edit" data-id="${o.id}">✎ Edytuj</button>
      ${C.isPayLater(o) ? `<button class="btn sm primary" data-act="paid" data-id="${o.id}">Zapłacone</button>` : ''}
      <span class="spacer"></span>
      <div class="menu"><button class="btn sm" data-act="menu" data-id="${o.id}">⋮</button>
        ${S.menu === o.id ? `<div class="pop">
          ${phones.length ? `<button data-act="history" data-id="${o.id}">🕘 Historia klienta</button>` : ''}
          ${!done ? `<button data-act="star" data-id="${o.id}">${C.isStarred(o) ? '☆ Zdejmij gwiazdkę' : '★ Oznacz jako ważne'}</button>` : ''}
          ${done ? `<button data-act="paymode" data-mode="cash" data-id="${o.id}">💵 Gotówka (opłacone)</button>` : ''}
          <button data-act="paymode" data-mode="later" data-id="${o.id}">⏳ Zapłaci później</button>
          <button data-act="paymode" data-mode="office" data-id="${o.id}">🏢 Zapłacone w biurze</button>
          ${!done ? `<button data-act="cancel" data-id="${o.id}">🚫 Rezygnacja klienta</button>` : ''}
          <button class="red" data-act="delete" data-id="${o.id}">🗑 Usuń</button></div>` : ''}
      </div>
    </div></article>`;
}
function groupHtml(g, today) {
  const mp = g.orders.reduce((a, o) => a + C.mpOf(o.title), 0);
  let dot = '';
  if (/^d\d/.test(g.key) || g.key === 'today' || g.key === 'tomorrow') {
    const day = g.key === 'today' ? today : g.key === 'tomorrow' ? C.addDays(today, 1) : g.key.slice(1);
    const col = C.loadColor(C.loadByDay(S.orders).get(day) ?? 0, limit(), working(day));
    dot = `<span class="dot" style="background:var(--c-${col})"></span>`;
  }
  const hol = (/^d\d/.test(g.key) && C.holidayName(g.key.slice(1))) ? ' • ' + C.holidayName(g.key.slice(1)) : '';
  return `<section class="group" id="g-${g.key}"><div class="ghead ${g.overdue ? 'overdue' : ''}"><h2>${dot}${esc(g.title)}</h2><span class="sum">${g.orders.length} zam.${mp ? ' • ' + C.fmtMp(mp) : ''}${esc(hol)}</span></div>
    <div class="grid">${g.orders.map(cardHtml).join('')}</div></section>`;
}
function viewList() {
  const today = C.todayStr();
  const open = visible(S.orders.filter((o) => !C.isDone(o)));
  const g = C.groupOrders(open, today);
  const nodue = g.some((x) => x.key === 'nodue');
  return (nodue ? `<div class="btnrow" style="margin-bottom:6px"><button class="btn sm" data-act="goto" data-to="g-nodue">Bez terminu ↓</button></div>` : '') +
    (g.length ? g.map((x) => groupHtml(x, today)).join('') : `<div class="empty">${S.q ? 'Brak wyników wyszukiwania.' : 'Brak otwartych zamówień. 🎉'}</div>`);
}
function viewDone() {
  const g = C.groupCompleted(visible(S.orders.filter(C.isDone)));
  return `<div class="info">Pokazuję zrealizowane z ostatnich ${S.settings.completedDays || 'wszystkich'} dni (zmienisz w Ustawieniach).</div>` +
    (g.length ? g.map((x) => groupHtml(x, C.todayStr())).join('') : '<div class="empty">Brak zrealizowanych zamówień.</div>');
}
function viewUnpaid() {
  const list = visible(S.orders.filter((o) => C.isDone(o) && !C.isCancelled(o) && C.isPayLater(o)))
    .sort((a, b) => ((C.completionDateOrNull(a) ?? '') < (C.completionDateOrNull(b) ?? '') ? 1 : -1));
  const total = list.reduce((a, o) => a + C.amountOf(o, prices()), 0);
  return `<div class="panel"><div class="meta">Do zapłaty (zrealizowane „Zapłaci później”)</div><div class="big">${C.fmtZl(total)}</div><div class="meta">${list.length} zam.</div></div>` +
    (list.length ? `<div class="grid">${list.map(cardHtml).join('')}</div>` : '<div class="empty">Brak niezapłaconych zamówień. 🎉</div>');
}
function viewCalendar() {
  const [y, m] = S.calMonth.split('-').map(Number);
  const first = `${y}-${C.pad(m)}-01`; const lead = C.dowMon1(first) - 1; const days = new Date(y, m, 0).getDate();
  const loads = C.calendarLoad(S.orders); const today = C.todayStr(); const lim = limit();
  let cells = ['Pn', 'Wt', 'Śr', 'Cz', 'Pt', 'So', 'Nd'].map((x) => `<div class="dow">${x}</div>`).join('') + '<div class="cell pad"></div>'.repeat(lead);
  for (let i = 1; i <= days; i++) {
    const d = `${y}-${C.pad(m)}-${C.pad(i)}`; const w = working(d); const l = loads.get(d) ?? 0; const col = C.loadColor(l, lim, w);
    cells += `<button class="cell ${col} ${d === today ? 'today' : ''} ${d === S.calSel ? 'sel' : ''} ${C.holidayName(d) ? 'hol' : ''}" data-act="calday" data-d="${d}"><span class="dn">${i}</span><span class="mp">${l ? C.fmtNum(l) : ''}</span></button>`;
  }
  const sel = S.calSel;
  let detail = '';
  if (sel) {
    const dayOrders = S.orders.filter((o) => (!C.isDone(o) && C.dueDay(o) === sel) || (C.isDone(o) && !C.isCancelled(o) && C.completedDay(o) === sel));
    const hol = C.holidayName(sel);
    detail = `<div class="panel" style="margin-top:14px"><div class="inline" style="margin-bottom:8px"><h3 style="margin:0;flex:1">${C.dayLong(sel)}${hol ? ' • ' + esc(hol) : ''}</h3>
      <button class="btn sm" data-act="newon" data-d="${sel}">+ Nowe</button>
      <button class="btn sm" data-act="toggleworking" data-d="${sel}">${working(sel) ? 'Oznacz jako wolny' : 'Oznacz jako pracujący'}</button></div>
      <div class="meta" style="margin-bottom:8px">Obłożenie: ${C.fmtNum(loads.get(sel) ?? 0)} / ${C.fmtNum(lim)} mp</div>
      ${dayOrders.length ? `<div class="grid">${dayOrders.map(cardHtml).join('')}</div>` : '<div class="meta">Brak zamówień tego dnia.</div>'}</div>`;
  }
  return `<div class="cal"><div class="calhead"><button class="btn" data-act="calprev">‹</button><h2>${C.MON_LONG[m - 1]} ${y}</h2><button class="btn" data-act="calnext">›</button><button class="btn" data-act="caltoday">Dziś</button></div>
    <div class="calgrid">${cells}</div>
    <div class="legend"><span><span class="dot" style="background:var(--c-green)"></span>wolne (&lt; 50% limitu)</span><span><span class="dot" style="background:var(--c-orange)"></span>≥ 50% limitu</span><span><span class="dot" style="background:var(--c-red)"></span>pełny (≥ ${C.fmtNum(lim)} mp)</span><span><span class="dot" style="background:var(--c-gray)"></span>dzień wolny</span><span><span class="dot" style="background:#d070ff"></span>święto</span></div>
    <div class="sub">Liczba w kratce = mp zaplanowane + zrealizowane tego dnia (limit dzienny ${C.fmtNum(lim)} mp, z Ustawień).</div>${detail}</div>`;
}
function settlementCalc() {
  const P = prices(); const today = C.todayStr();
  const since = S.settings.settlementSince || +new Date(C.parseYmd(C.addDays(today, -7)));
  const lines = C.cashLines(S.orders, since, P);
  const todayLine = C.cashToday(S.orders, P, today);
  const total = lines.reduce((a, l) => a + l.amount, 0);
  const debtors = C.arrears(S.orders, P, orderName);
  const counted = C.countedTotal(S.counts) + (S.counts[0] || 0);
  const anyCounted = Object.values(S.counts).some((v) => v > 0);
  const sms = C.smsText(lines, anyCounted ? C.countedTotal(S.counts) : null, debtors);
  return { P, since, lines, todayLine, total, debtors, anyCounted, sms, counted: C.countedTotal(S.counts) };
}
function viewKasa() {
  const k = settlementCalc();
  const sinceTxt = S.settings.settlementSince ? new Date(S.settings.settlementSince).toLocaleString('pl-PL', { dateStyle: 'short', timeStyle: 'short' }) : 'brak zapisanego rozliczenia – liczę ostatnie 7 dni';
  return `<div class="kasa">
    <div class="info">Stan „Saszetka rozliczona” jest w aplikacji na telefonie i <b>nie jest synchronizowany</b> z Google. Tu ustawiasz własny punkt startu (zapisany tylko w tej przeglądarce) – kliknięcie „Saszetka rozliczona” tutaj nie zeruje licznika na telefonie.</div>
    <div class="panel"><div class="meta">Dziś (${C.dayLong(C.todayStr())})</div><div class="big">${C.fmtZl(k.todayLine.amount)}</div><div class="meta">${k.todayLine.count} zam. gotówką</div>
      <hr><div class="meta">Razem między rozliczeniami (od: ${esc(sinceTxt)})</div><div class="mid">${C.fmtZl(k.total)}</div>
      <table class="t" style="margin-top:8px">${k.lines.map((l) => `<tr><td>${C.dayLong(l.date)} <span class="sub">(${l.count} zam.)</span></td><td>${C.fmtZl(l.amount)}</td></tr>`).join('') || '<tr><td class="sub">Brak gotówki w tym okresie.</td><td></td></tr>'}</table>
      <div class="inline" style="margin-top:12px"><label class="lbl" style="flex:none">Ostatnie rozliczenie:</label><input type="datetime-local" id="since" value="${k.since ? toLocalInput(k.since) : ''}"><button class="btn" data-act="setsince">Ustaw</button></div></div>
    <div class="panel"><h3>Policz banknoty</h3><div class="notes-grid">${C.BANKNOTES.map((b) => `<div class="inline"><label>${b} zł</label><input type="number" min="0" inputmode="numeric" data-count="${b}" value="${S.counts[b] || ''}" placeholder="0"></div>`).join('')}</div>
      <div class="meta" style="margin-top:8px">${k.anyCounted ? `Policzone: <b>${C.fmtZl(k.counted)}</b> (oczekiwano ${C.fmtZl(k.total)}, różnica ${C.fmtZl(k.counted - k.total)})` : 'Wpisz liczbę sztuk, aby porównać z oczekiwaną kwotą.'}</div></div>
    <div class="panel"><h3>SMS z rozliczeniem</h3><pre class="sms">${esc(k.sms)}</pre>
      <div class="btnrow"><button class="btn primary" data-act="copysms">Kopiuj</button><a class="btn" style="text-decoration:none" href="sms:?&body=${encodeURIComponent(k.sms)}">Otwórz w SMS (telefon)</a><button class="btn" data-act="settled">Saszetka rozliczona (tu)</button></div></div>
    <div class="panel"><h3>Zaległości (${k.debtors.length})</h3><table class="t">${k.debtors.map((d) => `<tr><td>${esc(d.who)}</td><td>${C.fmtZl(d.amount)}</td></tr>`).join('') || '<tr><td class="sub">Brak.</td><td></td></tr>'}</table></div>
    ${S.settings.settlementHistory.length ? `<div class="panel"><h3>Historia rozliczeń (tylko ta przeglądarka)</h3>${S.settings.settlementHistory.slice(0, 15).map((h) => `<div class="hist-row"><b>${new Date(h.at).toLocaleString('pl-PL', { dateStyle: 'short', timeStyle: 'short' })}</b> – ${C.fmtZl(h.total)}<div class="sub" style="white-space:pre-wrap">${esc(h.text)}</div></div>`).join('')}</div>` : ''}
  </div>`;
}
const toLocalInput = (ms) => { const d = new Date(ms); return `${C.ymd(d)}T${C.pad(d.getHours())}:${C.pad(d.getMinutes())}`; };
function viewSettings() {
  const s = S.settings; const inp = (k, label, ph = '') => `<div class="field"><label>${label}</label><input type="text" inputmode="decimal" data-set="${k}" value="${esc(s[k])}" placeholder="${ph}"></div>`;
  return `<div class="kasa">
    <div class="panel"><h3>Lista zamówień</h3><select data-set="listId">${S.lists.map((l) => `<option value="${esc(l.id)}" ${l.id === S.listId ? 'selected' : ''}>${esc(l.title)}</option>`).join('')}</select>
      <div class="field"><label>Zrealizowane pobieraj z ostatnich (dni, 0 = wszystkie)</label><input type="number" data-set="completedDays" value="${esc(s.completedDays)}"></div></div>
    <div class="panel"><h3>Ceny (zł za mp / paletę)</h3><div class="sub" style="margin-bottom:6px">Ceny z telefonu nie są w Google Tasks – wpisz je tutaj, żeby kwoty w Kasie zgadzały się z aplikacją. Cena własna zamówienia ma pierwszeństwo.</div>
      <div class="two keep">${inp('price', 'Cena za 1 mp (domyślna)')}${inp('price20', 'Cena za mp – 20 cm')}${inp('price25', 'Cena za mp – 25 cm')}${inp('price33', 'Cena za mp – 33 cm')}${inp('pricePallet', 'Cena za paletę')}${inp('priceScinki', 'Cena za mp ścinek')}</div></div>
    <div class="panel"><h3>Kalendarz</h3>${inp('limit', 'Dzienny limit mp')}
      <div class="lbl">Dni pracy (niedziela zawsze wolna)</div><div class="seg" style="margin:6px 0 10px">${['Pn', 'Wt', 'Śr', 'Cz', 'Pt', 'So'].map((n, i) => `<button class="${s.workDays.includes(i + 1) ? 'on' : ''}" data-act="workday" data-n="${i + 1}">${n}</button>`).join('')}</div>
      <label class="chk"><input type="checkbox" data-setchk="holidays" ${s.holidays ? 'checked' : ''}> Święta ustawowe są dniami wolnymi</label></div>
    <div class="panel"><h3>Logowanie Google</h3>
      ${DEMO ? '<div class="sub">Tryb demo – dane przykładowe, nic nie jest wysyłane do Google.</div>' : `<div class="field"><label>OAuth Client ID (aplikacja internetowa)</label><input type="text" data-set="clientId" value="${esc(s.clientId)}" placeholder="${esc((window.DREWLIST_CONFIG || {}).clientId || '123…apps.googleusercontent.com')}"></div>
      <div class="sub">Zmiana Client ID działa po odświeżeniu strony.</div><div class="btnrow" style="margin-top:10px"><button class="btn danger" data-act="signout">Wyloguj</button></div>`}</div></div>`;
}
function viewLogin() {
  const hasId = !!(S.settings.clientId || (window.DREWLIST_CONFIG || {}).clientId);
  return `<div class="login"><h1>🪵 Drew<span style="color:var(--accent)">List</span> Web</h1><p>Podgląd i zarządzanie zamówieniami z Google Tasks – te same dane co w aplikacji na telefonie.</p>
    ${S.error ? `<div class="banner">${esc(S.error)}</div>` : ''}
    ${hasId ? '<button class="btn primary" style="font-size:18px;padding:14px 24px" data-act="signin">Zaloguj przez Google</button>' : `<div class="info" style="text-align:left">Brak OAuth Client ID. Wklej go poniżej (albo wpisz w <code>config.js</code>) – instrukcja w README.md.</div>
      <div class="field" style="text-align:left"><input type="text" id="cid" placeholder="123456789-abc….apps.googleusercontent.com"></div><button class="btn primary" data-act="savecid">Zapisz i kontynuuj</button>`}
    <p class="sub" style="margin-top:28px">Chcesz tylko zobaczyć, jak to wygląda? <a href="?demo=1">Tryb demo</a></p></div>`;
}
function viewPick() {
  return `<div class="login"><h2>Wybierz listę zadań z zamówieniami</h2>${S.lists.map((l) => `<p><button class="btn" data-act="picklist" data-id="${esc(l.id)}" style="font-size:17px;padding:12px 22px">${esc(l.title)}</button></p>`).join('')}</div>`;
}

const TABS = [['list', 'Zamówienia'], ['done', 'Zrealizowane'], ['unpaid', 'Niezapłacone'], ['calendar', 'Kalendarz'], ['kasa', 'Kasa'], ['settings', 'Ustawienia']];
function render() {
  const app = $('#app');
  if (S.view === 'login') { app.innerHTML = viewLogin(); return; }
  if (S.view === 'pick') { app.innerHTML = viewPick(); return; }
  const openN = S.orders.filter((o) => !C.isDone(o)).length;
  const unpaidN = S.orders.filter((o) => C.isDone(o) && !C.isCancelled(o) && C.isPayLater(o)).length;
  const scroll = window.scrollY;
  const body = { list: viewList, done: viewDone, unpaid: viewUnpaid, calendar: viewCalendar, kasa: viewKasa, settings: viewSettings }[S.view]();
  const searchable = ['list', 'done', 'unpaid'].includes(S.view);
  const active = document.activeElement; const keepSearch = active?.id === 'q';
  app.innerHTML = `<header class="topbar"><div class="row"><div class="brand">🪵 Drew<b>List</b> <span>Web${DEMO ? ' • demo' : ''}</span></div>
      ${searchable ? `<div class="search"><span>🔍</span><input id="q" type="search" placeholder="Szukaj: nazwa, telefon, adres…" value="${esc(S.q)}">${S.q ? '<button class="x" data-act="clearq">✕</button>' : ''}</div>` : '<div class="spacer"></div>'}
      <button class="iconbtn" data-act="refresh" title="Odśwież">${S.loading ? '<span class="spin">⟳</span>' : '⟳'}</button></div>
    <nav class="tabs">${TABS.map(([k, l]) => `<button class="tab ${S.view === k ? 'on' : ''}" data-act="tab" data-v="${k}">${l}${k === 'list' ? `<span class="n">${openN}</span>` : k === 'unpaid' && unpaidN ? `<span class="n">${unpaidN}</span>` : ''}</button>`).join('')}</nav></header>
    <main>${S.error ? `<div class="banner">${esc(S.error)}</div>` : ''}${S.loading && !S.orders.length ? '<div class="empty">Ładowanie…</div>' : body}</main>
    <button class="fab" data-act="new">＋ Nowe</button>${S.modal ? modalHtml() : ''}`;
  window.scrollTo(0, scroll);
  if (keepSearch) { const el = $('#q'); el.focus(); el.setSelectionRange(el.value.length, el.value.length); }
}

// ───────────── formularz zamówienia ─────────────
function openForm(order, preset = {}) {
  const isNew = !order;
  const f = order ? C.formFromOrder(order) : { ...C.emptyForm(), ...preset };
  f.phones = (f.phone ? f.phone.split(',').map((x) => x.trim()).filter(Boolean) : []); if (!f.phones.length) f.phones = [''];
  f.addrs = f.address ? N.splitAddresses(f.address) : []; if (!f.addrs.length) f.addrs = [''];
  S.modal = { type: 'form', f, orderId: order?.id ?? null, isNew, autofilled: false };
  render();
}
const AMOUNTS = ['3mp', '5mp', '10mp'], LENGTHS = ['20cm', '25cm', '33cm'];
const seg = (items, cur, fld) => `<div class="seg">${items.map(([v, l]) => `<button type="button" class="${cur === v ? 'on' : ''}" data-act="set" data-f="${fld}" data-v="${esc(v)}">${esc(l)}</button>`).join('')}</div>`;
function modalHtml() {
  const m = S.modal;
  if (m.type === 'form') return formHtml(m);
  if (m.type === 'history') return historyHtml(m);
  if (m.type === 'confirm') return `<div class="overlay"><div class="modal" style="max-width:420px"><h2>${esc(m.title)}</h2><p class="meta">${esc(m.text)}</p><div class="formfoot"><button class="btn danger" data-act="confirmyes">${esc(m.yes)}</button><button class="btn" data-act="closemodal">Anuluj</button></div></div></div>`;
  return '';
}
function formHtml(m) {
  const f = m.f; const a = f.assortment;
  const dueLoad = f.due ? (C.loadByDay(S.orders.filter((o) => o.id !== m.orderId)).get(f.due) ?? 0) : 0;
  const newMp = C.mpOf(C.buildTitle(f));
  const col = f.due ? C.loadColor(dueLoad, limit(), working(f.due)) : null;
  const car = f.vehicle; const carW = car && newMp > C.CARS[car].maxMp ? `<div class="warnbox">⚠ ${newMp} mp przekracza limit auta (${C.CARS[car].maxMp} mp)</div>` : '';
  const prefix = (title, sub) => `<div class="field"><label>${title}</label>${sub}</div>`;
  let asortFields = '';
  if (a === 'drewno') asortFields = `${prefix('Ilość', `${seg([...AMOUNTS.map((x) => [x, x])], f.amount, 'amount')}<input type="text" data-f="amount" value="${esc(f.amount)}" placeholder="np. 7mp" ${''}>`)}
    ${prefix('Długość', `${seg(LENGTHS.map((x) => [x, x]), f.length, 'length')}<input type="text" data-f="length" value="${esc(f.length)}" placeholder="np. 40cm">`)}
    <div class="field"><button type="button" class="btn ${f.fine ? 'primary' : ''}" data-act="toggle" data-f="fine">${f.fine ? '✓ ' : ''}Drobno rąbane</button> <button type="button" class="btn ${f.coarse ? 'primary' : ''}" data-act="toggle" data-f="coarse">${f.coarse ? '✓ ' : ''}Grubo rąbane</button></div>`;
  else if (a === 'palety') asortFields = `${prefix('Liczba palet', `<input type="text" inputmode="decimal" data-f="palQty" value="${esc(f.palQty)}" placeholder="np. 3">`)}
    ${prefix('Długość', `${seg(LENGTHS.map((x) => [x, x]), f.length, 'length')}<input type="text" data-f="length" value="${esc(f.length)}">`)}
    ${prefix('Rodzaj', seg([['suche', 'Suche'], ['mokre', 'Mokre']], f.dry, 'dry'))}`;
  else if (a === 'scinki') asortFields = prefix('Ilość (mp ścinek)', `${seg(AMOUNTS.map((x) => [x, x]), f.amount, 'amount')}<input type="text" data-f="amount" value="${esc(f.amount)}" placeholder="np. 5mp">`);
  else asortFields = `${prefix('Opis', `<input type="text" data-f="desc" value="${esc(f.desc)}">`)}<div class="two keep">${prefix('Ilość', `<input type="text" data-f="qty" value="${esc(f.qty)}">`)}${prefix('Jednostka', `<input type="text" data-f="unit" value="${esc(f.unit)}">`)}</div>`;
  return `<div class="overlay"><form class="modal" id="orderform" autocomplete="off">
    <div class="head"><h2>${m.isNew ? 'Nowe zamówienie' : 'Edytuj zamówienie'}</h2><button type="button" class="btn sm" data-act="closemodal">✕</button></div>
    ${prefix('Asortyment', seg([['drewno', 'Drewno'], ['palety', 'Palety'], ['scinki', 'Ścinki'], ['inne', 'Inne']], a, 'assortment'))}
    ${asortFields}
    <div class="field"><label>Telefon (pierwszy = podstawowy)</label>${f.phones.map((p, i) => `<div class="inline" style="margin-bottom:6px"><input type="tel" inputmode="tel" data-phone="${i}" value="${esc(p)}" placeholder="600 123 456">${i === 0 ? `<button type="button" class="btn" data-act="addphone" ${f.phones.length >= 4 ? 'disabled' : ''}>＋</button>` : `<button type="button" class="btn" data-act="delphone" data-i="${i}">✕</button>`}</div>`).join('')}</div>
    <div class="field"><label>Adres (pierwszy = podstawowy)</label>${f.addrs.map((p, i) => `<div class="inline" style="margin-bottom:6px"><input type="text" data-addr="${i}" value="${esc(p)}" placeholder="Miejscowość, ulica">${i === 0 ? `<button type="button" class="btn" data-act="addaddr" ${f.addrs.length >= 4 ? 'disabled' : ''}>＋</button>` : `<button type="button" class="btn" data-act="deladdr" data-i="${i}">✕</button>`}</div>`).join('')}</div>
    <div class="field"><label>Termin</label><div class="inline"><input type="date" data-f="due" value="${esc(f.due)}"><button type="button" class="btn" data-act="due" data-v="0">Dziś</button><button type="button" class="btn" data-act="due" data-v="1">Jutro</button><button type="button" class="btn" data-act="due" data-v="">Brak</button></div>
      ${f.due ? `<div class="sub"><span class="dot" style="background:var(--c-${col})"></span>${C.dayLabel(f.due)}: zaplanowane ${C.fmtNum(dueLoad)} mp${newMp ? ' + ta ' + C.fmtNum(newMp) + ' mp' : ''} / limit ${C.fmtNum(limit())} mp${!working(f.due) ? ' (dzień wolny)' : ''}</div>` : ''}</div>
    <div class="field"><label>Uwagi</label><textarea data-f="notes">${esc(f.notes)}</textarea></div>
    <hr>
    <div class="field"><label>Ostrzeżenie (pokaże się na kafelku; puste = brak)</label><input type="text" data-f="warning" value="${esc(f.warning)}" placeholder="np. nie odbiera, dzwonić dwa razy"></div>
    <div class="field"><div class="inline"><button type="button" class="btn ${f.vip ? 'primary' : ''}" data-act="toggle" data-f="vip" style="flex:none">${f.vip ? '✓ ' : ''}VIP</button><input type="text" data-f="vipDesc" value="${esc(f.vipDesc)}" placeholder="opis VIP (np. teść), opcjonalnie"></div>
      ${f.vip ? `<div class="seg" style="margin-top:6px">${C.VIP_COLORS.map((c) => `<button type="button" class="sw ${f.vipColor === c.key ? 'on' : ''}" title="${c.label}" style="background:${c.bg}" data-act="set" data-f="vipColor" data-v="${c.key}"></button>`).join('')}</div>` : ''}</div>
    <div class="field"><label>Dokument</label>${seg([['', 'Brak'], ['paragon', 'Paragon'], ['faktura', 'Faktura']], f.doc?.kind ?? '', 'doc')}
      ${f.doc?.kind === 'faktura' ? `<div class="two keep"><input type="text" inputmode="numeric" data-f="doc.nip" value="${esc(f.doc.nip)}" placeholder="NIP">${f.doc.nip && !C.Nip.isValid(f.doc.nip) ? '' : ''}<input type="text" data-f="doc.firma" value="${esc(f.doc.firma)}" placeholder="Nazwa firmy"></div>${f.doc.nip && !C.Nip.isValid(f.doc.nip) ? '<div class="warnbox">⚠ NIP ma niepoprawną sumę kontrolną</div>' : ''}` : ''}</div>
    <div class="two keep"><div class="field"><label>Cena własna zamówienia, zł (opcjonalnie)</label><input type="text" inputmode="decimal" data-f="price" value="${esc(f.price)}"></div>
      <div class="field"><label>Dostawa, zł</label><input type="text" inputmode="decimal" data-f="delivery" value="${esc(f.delivery)}"></div></div>
    <div class="field"><label>Auto do dostawy</label>${seg([['', 'Brak'], ['male', C.CARS.male.label], ['duze', C.CARS.duze.label]], f.vehicle, 'vehicle')}${carW}</div>
    <div class="field"><label>Płatność</label>${seg([['cash', 'Gotówka przy odbiorze'], ['later', 'Zapłaci później'], ['office', 'Zapłacone w biurze']], f.payMode, 'payMode')}</div>
    <div class="field"><label class="chk"><input type="checkbox" data-chk="starred" ${f.starred ? 'checked' : ''}> ★ Ważne (na górze listy)</label>
      <label class="chk"><input type="checkbox" data-chk="done" ${f.done ? 'checked' : ''}> Zrealizowane</label>
      ${f.done ? `<label class="chk"><input type="checkbox" data-chk="cancelled" ${f.cancelled ? 'checked' : ''}> Rezygnacja klienta</label>` : ''}</div>
    <div class="formfoot"><button class="btn primary" type="submit">Zapisz</button><button type="button" class="btn" data-act="closemodal">Anuluj</button></div>
  </form></div>`;
}
function setPath(obj, path, v) { const p = path.split('.'); let o = obj; while (p.length > 1) { const k = p.shift(); o[k] ??= {}; o = o[k]; } o[p[0]] = v; }
function formPatch(f) {
  return { ...f, phone: f.phones.map((x) => x.trim()).filter(Boolean).join(', '), address: C.NotesFields.joinAddresses(f.addrs) };
}
async function saveForm() {
  const m = S.modal; const f = formPatch(m.f);
  if (!C.buildTitle(f).trim() && !confirm('Tytuł zamówienia jest pusty. Zapisać mimo to?')) return;
  const o = m.orderId ? byId(m.orderId) : null;
  const base = o ? { notes: o.notes, status: o.status, completedAt: o.completedAt } : { notes: '', status: 'needsAction', isNew: true };
  const body = C.taskPayload(f, base, new Date());
  try {
    const t = o ? await S.api.patch(S.listId, o.id, body) : await S.api.insert(S.listId, body);
    const no = C.orderFromTask(t, S.listId);
    if (o) Object.assign(o, no); else S.orders.push(no);
    S.modal = null; toast('Zapisano'); render();
  } catch (e) { toast(e.message, true); }
}
function autofill() {
  const m = S.modal; const f = m.f; const p = f.phones[0];
  if (!m.isNew || !C.PhoneUtils.normalize(p)) return;
  const d = C.clientDefaults(S.orders, p); if (!d) return;
  let n = 0;
  if (!f.addrs.some((x) => x.trim()) && d.address) { f.addrs = [d.address]; n++; }
  if (!f.vip && d.vip) { f.vip = true; f.vipDesc = d.vipDesc ?? ''; f.vipColor = d.vipColor; n++; }
  if (!f.doc && d.doc) { f.doc = { kind: d.doc.kind, nip: d.doc.nip ?? '', firma: d.doc.firma ?? '' }; n++; }
  if (!f.warning && d.warning) { f.warning = d.warning; n++; }
  if (n) { toast('Uzupełniono dane klienta z historii'); render(); }
}
function historyHtml(m) {
  const list = C.historyForPhone(S.orders, m.phone);
  const total = list.filter((o) => C.isDone(o) && !C.isCancelled(o)).reduce((a, o) => a + C.amountOf(o, prices()), 0);
  return `<div class="overlay"><div class="modal"><div class="head"><h2>Historia klienta • ${esc(C.PhoneUtils.short(m.phone))}</h2><button class="btn sm" data-act="closemodal">✕</button></div>
    <div class="meta">${list.length} zam. • zrealizowane razem: ${C.fmtZl(total)}</div>
    ${list.map((o) => `<div class="hist-row"><div>${tagsHtml(o)}<b>${esc(o.title)}</b> <span class="sub">${C.isDone(o) ? 'zrealizowane ' + (C.completedDay(o) ? C.dayLabel(C.completedDay(o)) : '') : (C.dueDay(o) ? 'termin ' + C.dayLabel(C.dueDay(o)) : 'bez terminu')}</span></div><div class="sub">${esc(N.address(o.notes) ?? '')}${C.amountOf(o, prices()) ? ' • ' + C.fmtZl(C.amountOf(o, prices())) : ''}</div></div>`).join('') || '<div class="empty">Brak zamówień.</div>'}
    <div class="formfoot"><button class="btn primary" data-act="repeat" data-phone="${esc(m.phone)}">＋ Nowe zamówienie dla klienta</button></div></div></div>`;
}

// ───────────── zdarzenia ─────────────
document.addEventListener('click', async (e) => {
  const t = e.target.closest('[data-act]');
  if (!t) { if (S.menu) { S.menu = null; render(); } return; }
  const act = t.dataset.act, id = t.dataset.id, o = id ? byId(id) : null;
  const m = S.modal;
  switch (act) {
    case 'tab': S.view = t.dataset.v; S.menu = null; S.error = null; render(); window.scrollTo(0, 0); break;
    case 'refresh': await loadOrders(); break;
    case 'signin': await signIn(); break;
    case 'signout': Auth.signOut(); S.orders = []; S.view = 'login'; render(); break;
    case 'savecid': { const v = $('#cid').value.trim(); if (!v) return; S.settings.clientId = v; saveSettings(); location.reload(); break; }
    case 'picklist': S.listId = id; S.settings.listId = id; saveSettings(); S.view = 'list'; await loadOrders(); break;
    case 'clearq': S.q = ''; render(); break;
    case 'goto': document.getElementById(t.dataset.to)?.scrollIntoView({ behavior: 'smooth' }); break;
    case 'menu': S.menu = S.menu === id ? null : id; render(); e.stopPropagation(); break;
    case 'togglewarn': S.expandedWarn.has(id) ? S.expandedWarn.delete(id) : S.expandedWarn.add(id); render(); break;
    case 'done': S.menu = null; await patchOrder(o, setDoneBody(o, true)); break;
    case 'reopen': S.menu = null; await patchOrder(o, setDoneBody(o, false)); break;
    case 'cancel': S.menu = null; await patchOrder(o, setDoneBody(o, true, true)); break;
    case 'star': S.menu = null; await patchOrder(o, { notes: N.withStar(o.notes, !C.isStarred(o)) }); break;
    case 'paid': await patchOrder(o, { notes: N.applyPayMode(o.notes, o.notes, 'cash', new Date()) }); break;
    case 'paymode': S.menu = null; await patchOrder(o, { notes: N.applyPayMode(o.notes, o.notes, t.dataset.mode, new Date()) }); break;
    case 'delete': S.menu = null; S.modal = { type: 'confirm', title: 'Usunąć zamówienie?', text: `„${o.title || 'zamówienie'}” zostanie też usunięte z Google Tasks (i z aplikacji na telefonie).`, yes: 'Usuń', run: async () => { try { await S.api.remove(S.listId, o.id); S.orders = S.orders.filter((x) => x.id !== o.id); toast('Usunięto'); } catch (er) { toast(er.message, true); } } }; render(); break;
    case 'confirmyes': { const run = m.run; S.modal = null; await run(); render(); break; }
    case 'history': S.menu = null; S.modal = { type: 'history', phone: C.phonesOf(o)[0] }; render(); break;
    case 'repeat': { const d = C.clientDefaults(S.orders, t.dataset.phone); S.modal = null; openForm(null, { phone: C.PhoneUtils.short(t.dataset.phone), address: d?.address ?? '', vip: d?.vip ?? false, vipDesc: d?.vipDesc ?? '', vipColor: d?.vipColor ?? 'pomarańczowy', doc: d?.doc ? { kind: d.doc.kind, nip: d.doc.nip ?? '', firma: d.doc.firma ?? '' } : null, warning: d?.warning ?? '' }); break; }
    case 'new': openForm(null); break;
    case 'edit': S.menu = null; openForm(o); break;
    case 'closemodal': S.modal = null; render(); break;
    // formularz
    case 'set': { const f = m.f; const fld = t.dataset.f; let v = t.dataset.v;
      if (fld === 'doc') f.doc = v ? { kind: v, nip: f.doc?.nip ?? '', firma: f.doc?.firma ?? '' } : null;
      else if (fld === 'assortment') { f.assortment = v; if (v === 'palety' && !f.dry) f.dry = 'suche'; }
      else if ((fld === 'amount' || fld === 'length') && f[fld] === v) f[fld] = '';
      else if (fld === 'vehicle' && f.vehicle === v) f.vehicle = '';
      else f[fld] = v;
      render(); break; }
    case 'toggle': m.f[t.dataset.f] = !m.f[t.dataset.f]; if (m.f[t.dataset.f] && t.dataset.f === 'fine') m.f.coarse = false; if (m.f[t.dataset.f] && t.dataset.f === 'coarse') m.f.fine = false; render(); break;
    case 'addphone': m.f.phones.push(''); render(); break;
    case 'delphone': m.f.phones.splice(+t.dataset.i, 1); render(); break;
    case 'addaddr': m.f.addrs.push(''); render(); break;
    case 'deladdr': m.f.addrs.splice(+t.dataset.i, 1); render(); break;
    case 'due': m.f.due = t.dataset.v === '' ? '' : C.addDays(C.todayStr(), +t.dataset.v); render(); break;
    // kalendarz
    case 'calprev': case 'calnext': { const [y, mo] = S.calMonth.split('-').map(Number); const d = new Date(y, mo - 1 + (act === 'calnext' ? 1 : -1), 1); S.calMonth = `${d.getFullYear()}-${C.pad(d.getMonth() + 1)}`; render(); break; }
    case 'caltoday': S.calMonth = C.todayStr().slice(0, 7); S.calSel = C.todayStr(); render(); break;
    case 'calday': S.calSel = t.dataset.d; render(); break;
    case 'newon': openForm(null, { due: t.dataset.d }); break;
    case 'toggleworking': { const d = t.dataset.d; S.settings.overrides[d] = !working(d); saveSettings(); render(); break; }
    // kasa / ustawienia
    case 'copysms': { const k = settlementCalc(); try { await navigator.clipboard.writeText(k.sms); toast('Skopiowano SMS'); } catch { toast('Nie udało się skopiować', true); } break; }
    case 'setsince': { const v = $('#since').value; if (v) { S.settings.settlementSince = +new Date(v); saveSettings(); render(); } break; }
    case 'settled': { const k = settlementCalc(); S.modal = { type: 'confirm', title: 'Saszetka rozliczona?', text: `Zapiszę rozliczenie (${C.fmtZl(k.anyCounted ? k.counted : k.total)}) w historii tej przeglądarki i policzę kolejne dni od teraz. Telefon nie zostanie zmieniony.`, yes: 'Rozliczone', run: async () => { S.settings.settlementHistory.unshift({ at: Date.now(), total: k.anyCounted ? k.counted : k.total, text: C.smsText(k.lines, k.anyCounted ? k.counted : null, []) }); S.settings.settlementHistory = S.settings.settlementHistory.slice(0, 30); S.settings.settlementSince = Date.now(); S.counts = {}; saveSettings(); } }; render(); break; }
    case 'workday': { const n = +t.dataset.n; const w = S.settings.workDays; S.settings.workDays = w.includes(n) ? w.filter((x) => x !== n) : [...w, n].sort(); saveSettings(); render(); break; }
  }
});
document.addEventListener('input', (e) => {
  const t = e.target;
  if (t.id === 'q') { S.q = t.value; render(); return; }
  if (t.dataset.count) { S.counts[t.dataset.count] = Math.max(0, parseInt(t.value || '0', 10) || 0); const k = settlementCalc(); document.querySelector('.sms').textContent = k.sms; return; }
  if (S.modal?.type === 'form') {
    const f = S.modal.f;
    if (t.dataset.f) setPath(f, t.dataset.f, t.value);
    else if (t.dataset.phone != null) f.phones[+t.dataset.phone] = t.value;
    else if (t.dataset.addr != null) f.addrs[+t.dataset.addr] = t.value;
  }
});
document.addEventListener('change', async (e) => {
  const t = e.target;
  if (S.modal?.type === 'form') {
    const f = S.modal.f;
    if (t.dataset.chk) { f[t.dataset.chk] = t.checked; if (t.dataset.chk === 'done' && !t.checked) f.cancelled = false; render(); }
    else if (t.dataset.phone === '0') autofill();
    else if (t.dataset.f === 'due' || t.dataset.f === 'amount' || t.dataset.f === 'palQty') render();
    return;
  }
  if (t.dataset.set) {
    const k = t.dataset.set;
    if (k === 'listId') { S.listId = t.value; S.settings.listId = t.value; saveSettings(); await loadOrders(); return; }
    S.settings[k] = k === 'completedDays' ? (parseInt(t.value, 10) || 0) : t.value; saveSettings(); if (k !== 'clientId') render();
  } else if (t.dataset.setchk) { S.settings[t.dataset.setchk] = t.checked; saveSettings(); }
});
document.addEventListener('submit', (e) => { e.preventDefault(); if (e.target.id === 'orderform') saveForm(); });
document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && S.modal) { S.modal = null; render(); } });

boot();
