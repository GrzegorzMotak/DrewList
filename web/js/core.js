// DrewList Web – logika danych 1:1 z aplikacją Android (NotesFields.kt, TitleParts.kt, Assortment.kt,
// OrderGroups.kt, Stats.kt, Settlement.kt, Capacity.kt, Holidays.kt, PhoneUtils.kt, Nip.kt).
// Czysty JS bez zależności od przeglądarki – testowany w node (tests/).
// Daty „dniowe” to napisy 'YYYY-MM-DD' (bez stref czasowych); chwile (Zrealizowano:/Zapłacono:) to obiekty Date.

const NBSP = '\u00a0';
const lines = (s) => String(s ?? '').split(/\r\n|\n|\r/);
const re = (src) => new RegExp(src, 'iu');

// ───────────── daty ─────────────
export const pad = (n) => String(n).padStart(2, '0');
export const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const parseYmd = (s) => { const [y, m, d] = s.split('-').map(Number); return new Date(y, m - 1, d); };
export const addDays = (s, n) => { const d = parseYmd(s); d.setDate(d.getDate() + n); return ymd(d); };
export const todayStr = () => ymd(new Date());
export const dowMon1 = (s) => { const w = parseYmd(s).getDay(); return w === 0 ? 7 : w; }; // pn=1 … nd=7
const DOW_SHORT = ['niedz.', 'pon.', 'wt.', 'śr.', 'czw.', 'pt.', 'sob.'];
const DOW_LONG = ['Niedziela', 'Poniedziałek', 'Wtorek', 'Środa', 'Czwartek', 'Piątek', 'Sobota'];
const MON_SHORT = ['sty', 'lut', 'mar', 'kwi', 'maj', 'cze', 'lip', 'sie', 'wrz', 'paź', 'lis', 'gru'];
export const MON_LONG = ['Styczeń', 'Luty', 'Marzec', 'Kwiecień', 'Maj', 'Czerwiec', 'Lipiec', 'Sierpień', 'Wrzesień', 'Październik', 'Listopad', 'Grudzień'];
/** „pon., 12 paź” */
export const dayLabel = (s) => { const d = parseYmd(s); return `${DOW_SHORT[d.getDay()]}, ${d.getDate()} ${MON_SHORT[d.getMonth()]}`; };
/** „Poniedziałek 12.10.26” */
export const dayLong = (s) => { const d = parseYmd(s); return `${DOW_LONG[d.getDay()]} ${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${String(d.getFullYear()).slice(2)}`; };

/** „dd.MM.yyyy HH:mm” (czas lokalny) */
export const formatStamp = (d) => `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
export function parseStamp(s) {
  s = String(s).trim();
  let m = /^(\d{2})\.(\d{2})\.(\d{4}) (\d{2}):(\d{2})$/.exec(s);
  if (m) return new Date(+m[3], +m[2] - 1, +m[1], +m[4], +m[5]);
  m = /^(\d{2})\.(\d{2})\.(\d{4})$/.exec(s);
  if (m) return new Date(+m[3], +m[2] - 1, +m[1]);
  return null;
}

// ───────────── liczby / ceny ─────────────
export const Prices = {
  parse(s) {
    if (s == null) return null;
    const t = String(s).trim().replace(/[\s\u00a0\u202f]/g, '').replace(',', '.');
    if (t === '' || !/^[+-]?(\d+\.?\d*|\.\d+)$/.test(t)) return null;
    return Number(t);
  },
};
/** Java DecimalFormat("#,##0.##", pl): grupy spacją niełamliwą, przecinek dziesiętny. */
export function fmtNum(v) {
  const r = Math.round(v * 100) / 100;
  const [i, f] = Math.abs(r).toFixed(2).split('.');
  const g = i.replace(/\B(?=(\d{3})+(?!\d))/g, NBSP);
  const frac = f.replace(/0+$/, '');
  return (r < 0 ? '-' : '') + g + (frac ? ',' + frac : '');
}
export const fmtMp = (v) => fmtNum(v) + ' mp';
/** „4 250 zł” / „600,50 zł” (zwykła spacja jak w SMS-ie z aplikacji) */
export function fmtZl(v) {
  const whole = Math.abs(v - Math.round(v)) < 0.005;
  const x = whole ? Math.round(v) : Math.round(v * 100) / 100;
  const [i, f] = Math.abs(x).toFixed(whole ? 0 : 2).split('.');
  const g = i.replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  return (x < 0 ? '-' : '') + g + (f ? ',' + f : '') + ' zł';
}

// ───────────── telefon / NIP ─────────────
const phoneCandidate = /(?<!\d)(?:(?:\+|00)\s?48[\s\-.]?|48)?(?:\d{3}[\s\-.]?\d{3}[\s\-.]?\d{3}|\d{2}[\s\-.]?\d{3}[\s\-.]?\d{2}[\s\-.]?\d{2})(?!\d)/g;
export const PhoneUtils = {
  normalize(raw) {
    if (!raw || !String(raw).trim()) return null;
    const d = String(raw).replace(/\D/g, '');
    if (d.length < 9 || d.length > 13) return null;
    return d.slice(-9);
  },
  short(raw) { const n = PhoneUtils.normalize(raw); return n ? n.match(/.{3}/g).join(' ') : (raw ?? ''); },
  pretty(raw) { return PhoneUtils.short(raw); },
  extractAll(text) {
    if (!text || !String(text).trim()) return [];
    const out = [];
    for (const m of String(text).matchAll(phoneCandidate)) {
      const n = m[0].replace(/\D/g, '').slice(-9);
      if (n.length === 9 && !out.includes(n)) out.push(n);
    }
    return out;
  },
  splitNumbers(raw) {
    if (!raw || !String(raw).trim()) return [];
    const out = [];
    for (const p of String(raw).split(/[,;/\n]/)) { const n = PhoneUtils.normalize(p); if (n && !out.includes(n)) out.push(n); }
    return out;
  },
  /** numery zamówienia (pierwszy = główny): z notatek, potem z tytułu */
  ofOrder(title, notes) {
    const out = [];
    for (const n of [...PhoneUtils.extractAll(notes), ...PhoneUtils.extractAll(title)]) if (!out.includes(n)) out.push(n);
    return out;
  },
};
export const Nip = {
  digits(s) { return String(s ?? '').replace(/^PL/i, '').replace(/\D/g, ''); },
  isValid(s) {
    const d = Nip.digits(s);
    if (d.length !== 10) return false;
    const w = [6, 5, 7, 2, 3, 4, 5, 6, 7];
    let sum = 0; for (let i = 0; i < 9; i++) sum += (+d[i]) * w[i];
    const c = sum % 11;
    return c !== 10 && c === +d[9];
  },
  format(s) { const d = Nip.digits(s); return d.length === 10 ? `${d.slice(0, 3)}-${d.slice(3, 6)}-${d.slice(6, 8)}-${d.slice(8)}` : d; },
};

export const VIP_COLORS = [
  { key: 'pomarańczowy', label: 'Pomarańczowy', bg: '#FF9800', fg: '#1A1000' },
  { key: 'niebieski', label: 'Niebieski', bg: '#2196F3', fg: '#FFFFFF' },
  { key: 'zielony', label: 'Zielony', bg: '#43A047', fg: '#FFFFFF' },
  { key: 'fioletowy', label: 'Fioletowy', bg: '#8E24AA', fg: '#FFFFFF' },
  { key: 'czerwony', label: 'Czerwony', bg: '#E53935', fg: '#FFFFFF' },
];
const stripPl = (s) => s.replace(/ń/g, 'n').replace(/ó/g, 'o');
export function vipColorOf(key) {
  const k = String(key ?? '').trim().toLowerCase();
  if (!k) return VIP_COLORS[0];
  const names = ['orange', 'blue', 'green', 'purple', 'red'];
  const i = VIP_COLORS.findIndex((c, idx) => c.key === k || stripPl(c.key) === k || names[idx] === k);
  return VIP_COLORS[i < 0 ? 0 : i];
}
export const CARS = { male: { short: 'małe', label: 'Małe auto (do 5 mp)', maxMp: 5 }, duze: { short: 'duże', label: 'Duże auto (do 10 mp)', maxMp: 10 } };
const carOf = (s) => { const k = String(s ?? '').trim().toLowerCase(); return (k === 'małe' || k === 'male') ? 'male' : (k === 'duże' || k === 'duze') ? 'duze' : null; };

// ───────────── NotesFields ─────────────
const R = {
  status: re('^\\s*status\\s*:\\s*rezygnacja\\s*$'),
  star: re('^\\s*gwiazdka\\s*:\\s*tak\\s*$'),
  pay: re('^\\s*płatność\\s*:\\s*(później|biuro)\\s*$'),
  later: re('^\\s*płatność\\s*:\\s*później\\s*$'),
  office: re('^\\s*płatność\\s*:\\s*biuro\\s*$'),
  paid: re('^\\s*zapłacono\\s*:\\s*(.+?)\\s*$'),
  extra: re('^\\s*(?:(?:vip|vip\\s+opis|vip\\s+kolor|cena|asortyment|km|dokument|nip|firma|ostrzeżenie)\\s*:.*|dostawa\\s*:\\s*[\\d\\s.,]+(?:zł)?\\s*|auto\\s*:\\s*(?:małe|duże|male|duze)\\s*)$'),
  delivery: re('^\\s*dostawa\\s*:\\s*([\\d\\s.,]+?)\\s*(?:zł)?\\s*$'),
  vehicle: re('^\\s*auto\\s*:\\s*(małe|duże|male|duze)\\s*$'),
  vip: re('^\\s*vip\\s*:\\s*tak\\s*$'),
  price: re('^\\s*cena\\s*:\\s*(.+?)\\s*$'),
  km: re('^\\s*km\\s*:\\s*(\\d+)\\s*$'),
  inne: re('^\\s*asortyment\\s*:\\s*inne\\s*$'),
  doc: re('^\\s*dokument\\s*:\\s*(.+?)\\s*$'),
  nip: re('^\\s*nip\\s*:\\s*(.+?)\\s*$'),
  firma: re('^\\s*firma\\s*:\\s*(.+?)\\s*$'),
  warning: re('^\\s*ostrzeżenie\\s*:\\s*(.*?)\\s*$'),
  vipDesc: re('^\\s*vip\\s+opis\\s*:\\s*(.+?)\\s*$'),
  vipColor: re('^\\s*vip\\s+kolor\\s*:\\s*(.+?)\\s*$'),
  created: re('^\\s*dodano\\s*:\\s*(.+?)\\s*$'),
  done: re('^\\s*zrealizowano\\s*:\\s*(.+?)\\s*$'),
  address: re('^\\s*adres\\s*:\\s*(.*)$'),
  phone: re('^(?=(?:\\D*\\d){9})\\s*(tel\\.?|telefon|nr|tel\\. kom\\.?|kom\\.?)?\\s*:?\\s*\\+?\\d[\\d\\s\\-.()+,;/]{7,}\\s*$'),
  phoneInText: /(?:(?:\+|00)\s?48[\s\-.]?)?\d{3}[\s\-.]?\d{3}[\s\-.]?\d{3}|\d{2}[\s\-.]?\d{3}[\s\-.]?\d{2}[\s\-.]?\d{2}/g,
  telPrefix: /\b(tel\.?|telefon|kom\.?)\s*:?/giu,
};
const full = (r, l) => r.test(l);
const lineValue = (notes, r) => { for (const l of lines(notes)) { const m = r.exec(l); if (m) return m[1]; } return null; };
const anyLine = (notes, r) => lines(notes).some((l) => r.test(l));
const joinTrim = (arr) => arr.join('\n').trim();
const oneLine = (s) => String(s).replace(/\s*[\r\n]+\s*/g, ' ').trim();

export const CANCELLED_LINE = 'Status: Rezygnacja';
export const STAR_LINE = 'Gwiazdka: tak';
export const PAY_LATER_LINE = 'Płatność: później';
export const OFFICE_LINE = 'Płatność: biuro';
export const ADDR_SEP = ' / ';

export const NotesFields = {
  isCancelled: (n) => anyLine(n, R.status),
  withoutStatusLine: (n) => joinTrim(lines(n).filter((l) => !R.status.test(l))),
  withCancelled(n, cancelled) { const rest = NotesFields.withoutStatusLine(n); if (!cancelled) return rest; return rest ? `${CANCELLED_LINE}\n${rest}` : CANCELLED_LINE; },

  isStarred: (n) => anyLine(n, R.star),
  withoutStarLine: (n) => joinTrim(lines(n).filter((l) => !R.star.test(l))),
  withStar(n, starred) { const rest = NotesFields.withoutStarLine(n); if (!starred) return rest; return rest ? `${STAR_LINE}\n${rest}` : STAR_LINE; },

  paidAt: (n) => { const v = lineValue(n, R.paid); return v ? parseStamp(v) : null; },
  isPayLater: (n) => anyLine(n, R.later),
  isOffice: (n) => anyLine(n, R.office),
  /** 'cash' | 'later' | 'office' */
  payMode: (n) => NotesFields.isPayLater(n) ? 'later' : NotesFields.isOffice(n) ? 'office' : 'cash',
  withoutPayLines: (n) => joinTrim(lines(n).filter((l) => !R.pay.test(l) && !R.paid.test(l))),
  applyPay(base, notes, payLater, now = new Date()) {
    const rest = NotesFields.withoutPayLines(notes);
    if (payLater) return rest ? `${PAY_LATER_LINE}\n${rest}` : PAY_LATER_LINE;
    const paid = NotesFields.isPayLater(base) ? 'Zapłacono: ' + formatStamp(now)
      : (lines(base).find((l) => R.paid.test(l)) ?? '').trim() || null;
    return [rest, paid].filter((x) => x).join('\n');
  },
  applyPayMode(base, notes, mode, now = new Date()) {
    if (mode === 'office') { const rest = NotesFields.withoutPayLines(notes); return rest ? `${OFFICE_LINE}\n${rest}` : OFFICE_LINE; }
    return NotesFields.applyPay(base, notes, mode === 'later', now);
  },

  isVip: (n) => anyLine(n, R.vip),
  vipDesc: (n) => { const v = lineValue(n, R.vipDesc); return v && v.trim() ? v : null; },
  vipColor: (n) => vipColorOf(lineValue(n, R.vipColor)),
  vipLabel: (desc) => (!desc || !desc.trim()) ? 'VIP' : 'VIP ' + desc.trim(),
  km: (n) => { const v = lineValue(n, R.km); return v == null ? null : parseInt(v, 10); },
  delivery(n) { const v = lineValue(n, R.delivery); const p = v == null ? null : Prices.parse(v); return p != null && p > 0 ? p : null; },
  vehicle(n) { const v = lineValue(n, R.vehicle); return v == null ? null : carOf(v); },
  deliveryLabel: (a) => '+dostawa ' + fmtZl(a),
  priceLabel: (p) => 'Cena: ' + fmtZl(p),
  isInne: (n) => anyLine(n, R.inne),
  price(n) { const v = lineValue(n, R.price); return v == null ? null : Prices.parse(v.replace(/zł/i, '').trim()); },
  doc(n) {
    const kind = (lineValue(n, R.doc) ?? '').trim().toLowerCase();
    if (kind !== 'paragon' && kind !== 'faktura') return null;
    if (kind === 'paragon') return { kind };
    const nip = Nip.digits(lineValue(n, R.nip));
    return { kind, nip: nip || null, firma: lineValue(n, R.firma) };
  },
  docLabel(d) { return !d ? '' : d.kind === 'paragon' ? 'PARAGON' : 'FAKTURA' + (d.nip ? ' • NIP ' + Nip.format(d.nip) : ''); },
  /** null = brak linii; '' = bez opisu */
  warning(n) { return lineValue(n, R.warning); },
  withWarning(notes, reason) {
    const rest = lines(notes).filter((l) => !R.warning.test(l)).join('\n');
    if (reason == null) return rest;
    const line = 'Ostrzeżenie: ' + String(reason).replace(/\s*[\r\n]+\s*/g, ' / ').trim();
    return rest.trim() === '' ? line : line + '\n' + rest;
  },
  withoutExtra: (n) => joinTrim(lines(n).filter((l) => !R.extra.test(l))),
  /** Dopisuje ukryte linie VIP/Cena/Asortyment/Km/Dostawa/Auto/Dokument (po jednej, na początku). */
  withExtra(notes, { vip = false, price = null, inne = false, km = null, doc = null, delivery = null, vehicle = null, vipDesc = null, vipColor = 'pomarańczowy' } = {}) {
    const p = price != null && price !== '' ? Prices.parse(price) : null;
    const del = delivery != null && delivery !== '' ? Prices.parse(delivery) : null;
    const colorKey = vipColorOf(vipColor).key;
    const out = [];
    if (vip) out.push('VIP: tak');
    if (vip && colorKey !== 'pomarańczowy') out.push('VIP kolor: ' + colorKey);
    if (vip) { const d = vipDesc ? oneLine(vipDesc) : ''; if (d) out.push('VIP opis: ' + d); }
    if (p != null) out.push('Cena: ' + fmtNum(p));
    if (inne) out.push('Asortyment: Inne');
    if (km != null && km !== '') out.push('Km: ' + km);
    if (del != null && del > 0) out.push('Dostawa: ' + fmtNum(del).replace(/[\s\u00a0\u202f]/g, ''));
    if (vehicle) out.push('Auto: ' + CARS[vehicle].short);
    if (doc) {
      out.push('Dokument: ' + doc.kind);
      if (doc.kind === 'faktura') {
        if (doc.nip) out.push('NIP: ' + doc.nip);
        const f = doc.firma ? oneLine(doc.firma) : '';
        if (f) out.push('Firma: ' + f);
      }
    }
    const rest = NotesFields.withoutExtra(notes);
    return [...out, ...(rest ? [rest] : [])].join('\n');
  },

  created: (n) => { const v = lineValue(n, R.created); return v ? parseStamp(v) : null; },
  completed: (n) => { const v = lineValue(n, R.done); return v ? parseStamp(v) : null; },
  withoutMeta: (n) => joinTrim(lines(n).filter((l) => !R.created.test(l) && !R.done.test(l))),
  withDates(notes, created, completed) {
    const rest = NotesFields.withoutMeta(notes);
    const meta = [created ? 'Dodano: ' + formatStamp(created) : null, completed ? 'Zrealizowano: ' + formatStamp(completed) : null].filter((x) => x);
    return [...(rest ? [rest] : []), ...meta].join('\n');
  },
  copyMeta(from, to) {
    const keep = lines(from).filter((l) => R.created.test(l) || R.done.test(l));
    const rest = NotesFields.withoutMeta(to);
    return [...(rest ? [rest] : []), ...keep].join('\n');
  },

  explicitAddress(n) { for (const l of lines(n)) { const m = R.address.exec(l); const v = m?.[1].trim(); if (v) return v; } return null; },
  splitAddresses: (raw) => String(raw ?? '').split(ADDR_SEP).map((s) => s.trim()).filter(Boolean),
  joinAddresses: (list) => list.map((s) => s.trim()).filter(Boolean).join(ADDR_SEP),
  _technical: (l) => l.trim() === '' || R.phone.test(l) || R.address.test(l) || R.status.test(l) || R.created.test(l) || R.done.test(l) || R.star.test(l) || R.extra.test(l) || R.pay.test(l) || R.paid.test(l),
  derivedLine(n) {
    for (const l of lines(n)) {
      if (NotesFields._technical(l)) continue;
      const cleaned = l.replace(R.phoneInText, ' ').replace(R.telPrefix, ' ').replace(/\s{2,}/g, ' ').trim().replace(/^[,;\-–/. ]+|[,;\-–/. ]+$/g, '');
      return cleaned.length >= 3 && /\p{L}/u.test(cleaned) ? [l, cleaned] : null;
    }
    return null;
  },
  /** podstawowy adres: jawny albo pierwsza niepusta linia bez numerów telefonu */
  address(n) {
    const e = NotesFields.explicitAddress(n);
    if (e != null) return NotesFields.splitAddresses(e)[0] ?? e;
    return NotesFields.derivedLine(n)?.[1] ?? null;
  },
  addresses(n) {
    const e = NotesFields.explicitAddress(n);
    if (e != null) return NotesFields.splitAddresses(e);
    const d = NotesFields.derivedLine(n); return d ? [d[1]] : [];
  },
  isAddressDerived: (n) => NotesFields.explicitAddress(n) == null && NotesFields.derivedLine(n) != null,
  withoutAddressLine: (n) => joinTrim(lines(n).filter((l) => !R.address.test(l))),
  withAddress(notes, address) {
    const rest = NotesFields.withoutAddressLine(notes);
    const a = NotesFields.joinAddresses(NotesFields.splitAddresses(String(address ?? '').replace(/\n/g, ' ')));
    if (!a) return rest;
    return rest ? `Adres: ${a}\n${rest}` : `Adres: ${a}`;
  },
  isPhoneLine: (l) => R.phone.test(l),
  withPhones(notes, numbers) {
    const rest = joinTrim(lines(notes).filter((l) => !R.phone.test(l)));
    const line = 'Tel: ' + numbers.map((x) => PhoneUtils.short(x)).join(', ');
    return rest ? `${line}\n${rest}` : line;
  },
  /** Dopisuje numer(y) do notatek, jeśli jeszcze ich tam nie ma (jak OrderRepository.notesWithPhone). */
  notesWithPhone(notes, phone) {
    const all = PhoneUtils.splitNumbers(phone);
    if (all.length > 1) return NotesFields.withPhones(notes, all);
    const n = PhoneUtils.normalize(phone);
    if (!n) return notes;
    if (PhoneUtils.extractAll(notes).includes(n)) return notes;
    const line = 'Tel: ' + PhoneUtils.pretty(phone);
    return String(notes).trim() === '' ? line : `${line}\n${notes}`;
  },
  /** uwagi bez linii technicznych (telefon, adres, status, gwiazdka, daty, płatność, ukryte) */
  fullText: (n) => joinTrim(lines(n).filter((l) => !(R.phone.test(l) || R.address.test(l) || R.status.test(l) || R.created.test(l) || R.done.test(l) || R.star.test(l) || R.extra.test(l) || R.pay.test(l) || R.paid.test(l)))),
  /** podgląd: jak fullText, ale bez linii, z której zgadnięto adres */
  preview(n) {
    const derived = NotesFields.explicitAddress(n) == null ? NotesFields.derivedLine(n)?.[0] : null;
    let skipped = false;
    return joinTrim(lines(n).filter((l) => {
      if (R.phone.test(l) || R.address.test(l) || R.status.test(l) || R.created.test(l) || R.done.test(l) || R.star.test(l) || R.extra.test(l) || R.pay.test(l) || R.paid.test(l)) return false;
      if (derived != null && !skipped && l === derived) { skipped = true; return false; }
      return true;
    }));
  },
};

// ───────────── tytuł: ilość / długość / asortyment ─────────────
const lengthToken = /(\d+(?:[.,]\d+)?)\s*cm\b/iu;
const amountOnly = /^(\d+(?:[.,]\d+)?)\s*mp$/iu;
const fineRe = /drobno\s+r[ąa]bane/giu;
const coarseRe = /grubo\s+r[ąa]bane/giu;
const dryRe = /(?<![\p{L}])(suche|mokre)(?![\p{L}])/giu;
const mpToken = /(\d+(?:[.,]\d+)?)\s*mp(?![a-ząćęłńóśźż])/iu;
const palToken = /(\d+(?:[.,]\d+)?)\s*pal\.?(?![a-ząćęłńóśźż])/iu;
const scinkiWord = /ścink|scink/iu;
export const FINE = 'drobno rąbane';
export const COARSE = 'grubo rąbane';
export const TitleParts = {
  isFine: (t) => new RegExp(fineRe.source, 'iu').test(t ?? ''),
  isCoarse: (t) => new RegExp(coarseRe.source, 'iu').test(t ?? ''),
  dryness: (t) => { const m = new RegExp(dryRe.source, 'iu').exec(t ?? ''); return m ? m[1].toLowerCase() : ''; },
  stripFlags: (t) => String(t ?? '').replace(fineRe, ' ').replace(coarseRe, ' ').replace(dryRe, ' ').replace(/\s{2,}/g, ' ').trim(),
  parse(title) {
    const t = TitleParts.stripFlags(title);
    const m = lengthToken.exec(t);
    const length = m ? m[1] + 'cm' : '';
    const rest = (m ? t.slice(0, m.index) + t.slice(m.index + m[0].length) : t).replace(/\s{2,}/g, ' ').trim();
    const a = amountOnly.exec(rest);
    return { amount: a ? a[1] + 'mp' : rest, length };
  },
  join: (amount, length) => [amount, length].filter((x) => x && x.trim()).join(' '),
  normalizeAmount: (s) => /^\d+([.,]\d+)?$/.test(s.trim()) ? s.trim() + 'mp' : s.trim(),
  normalizeLength: (s) => /^\d+([.,]\d+)?$/.test(s.trim()) ? s.trim() + 'cm' : s.trim(),
};
const num = (r, t) => { const m = r.exec(t); return m ? parseFloat(m[1].replace(',', '.')) || 0 : 0; };
export const Assortment = {
  DREWNO: 'drewno', PALETY: 'palety', SCINKI: 'scinki', INNE: 'inne',
  labels: { drewno: 'Drewno', palety: 'Palety', scinki: 'Ścinki', inne: 'Inne' },
  ofTitle(t) { t = t ?? ''; return palToken.test(t) ? 'palety' : scinkiWord.test(t) ? 'scinki' : 'drewno'; },
  of: (t, n) => NotesFields.isInne(n) ? 'inne' : Assortment.ofTitle(t),
  pallets: (t) => Assortment.ofTitle(t) === 'palety' ? num(palToken, t ?? '') : 0,
  scinkiMp: (t) => Assortment.ofTitle(t) === 'scinki' ? num(mpToken, t ?? '') : 0,
  drewnoMp: (t) => Assortment.ofTitle(t) === 'drewno' ? num(mpToken, t ?? '') : 0,
};
/** Pola formularza → tytuł (OrderTitle.title) */
export function buildTitle(f) {
  const a = f.assortment;
  if (a === 'drewno') { const t = TitleParts.join(f.amount, f.length); const flag = f.fine ? FINE : f.coarse ? COARSE : ''; return flag ? [t, flag].filter((x) => x.trim()).join(' ') : t; }
  if (a === 'palety') {
    const parts = [];
    const q = (f.palQty ?? '').trim();
    if (q) parts.push(q.replace(',', '.').replace(/\.+$/, '') + 'pal');
    if ((f.length ?? '').trim()) parts.push(f.length);
    if (parts.length && f.dry) parts.push(f.dry);
    return parts.join(' ');
  }
  if (a === 'scinki') return (f.amount ?? '').trim() ? `${f.amount} ścinki` : '';
  const q = [f.qty, f.unit].map((x) => (x ?? '').trim()).filter(Boolean).join(' ');
  return !q ? (f.desc ?? '').trim() : !(f.desc ?? '').trim() ? q : `${f.desc.trim()} • ${q}`;
}
/** Tytuł → pola formularza (OrderTitle.parse) */
export function parseTitleFields(title, assortment) {
  const t = String(title ?? '').trim();
  const base = { assortment, amount: '', length: '', palQty: '', desc: '', qty: '', unit: '', fine: false, dry: '', coarse: false };
  if (assortment === 'drewno') { const p = TitleParts.parse(t); return { ...base, amount: p.amount, length: p.length, fine: TitleParts.isFine(t), coarse: !TitleParts.isFine(t) && TitleParts.isCoarse(t) }; }
  if (assortment === 'palety') {
    const m = /(\d+(?:[.,]\d+)?)\s*pal\.?/iu.exec(t);
    const rest = TitleParts.stripFlags(m ? t.slice(0, m.index) + t.slice(m.index + m[0].length) : t);
    return { ...base, length: TitleParts.parse(rest).length, palQty: m ? m[1] : '', dry: TitleParts.dryness(t) };
  }
  if (assortment === 'scinki') { const rest = t.replace(/ścinki|scinki/giu, '').trim(); return { ...base, amount: TitleParts.parse(rest).amount }; }
  const i = t.lastIndexOf(' • ');
  if (i < 0) return { ...base, desc: t };
  const q = t.slice(i + 3).trim(); const sp = q.indexOf(' ');
  return { ...base, desc: t.slice(0, i).trim(), qty: sp < 0 ? q : q.slice(0, sp), unit: sp < 0 ? '' : q.slice(sp + 1).trim() };
}

// ───────────── zamówienie ─────────────
/** Zadanie Google Tasks → zamówienie (jak SyncRepository) */
export function orderFromTask(t, listId) {
  return {
    id: t.id, listId, title: t.title ?? '', notes: t.notes ?? '', due: t.due ?? null,
    status: t.status ?? 'needsAction', completedAt: t.completed ?? null, updated: t.updated ?? null,
  };
}
export const isDone = (o) => o.status === 'completed';
export const isCancelled = (o) => isDone(o) && NotesFields.isCancelled(o.notes);
export const isPayLater = (o) => NotesFields.isPayLater(o.notes);
export const isStarred = (o) => NotesFields.isStarred(o.notes);
export const dueDay = (o) => (o.due && o.due.length >= 10 && /^\d{4}-\d{2}-\d{2}/.test(o.due)) ? o.due.slice(0, 10) : null;
export const phonesOf = (o) => PhoneUtils.ofOrder(o.title, o.notes);
/** Data realizacji (YYYY-MM-DD) jak OrderGroups.completedAt */
export function completedDay(o) {
  const d = NotesFields.completed(o.notes) ?? (o.completedAt ? new Date(o.completedAt) : null);
  return d && !isNaN(d) ? ymd(d) : null;
}
/** Stats.completionDateOrNull: + termin jako ostatnia deska ratunku */
export const completionDateOrNull = (o) => completedDay(o) ?? dueDay(o);
/** Etykieta tytułu z doklejonymi flagami */
export function orderSummary(o) {
  const a = Assortment.of(o.title, o.notes);
  return { assortment: a, mp: Assortment.drewnoMp(o.title), pal: Assortment.pallets(o.title), scinki: Assortment.scinkiMp(o.title) };
}

// ───────────── grupowanie listy (OrderGroups.group) ─────────────
export function groupOrders(orders, today = todayStr()) {
  const result = [];
  const open = orders.filter((o) => !isDone(o));
  const sortIn = (l) => l.map((o) => [o, dueDay(o) ?? '9999-99-99']).sort((a, b) => (a[1] < b[1] ? -1 : a[1] > b[1] ? 1 : 0)).map((x) => x[0]);
  const starred = open.filter(isStarred);
  if (starred.length) result.push({ key: 'starred', title: '★ Ważne', overdue: false, orders: sortIn(starred) });
  const rest = open.filter((o) => !isStarred(o));
  const tomorrow = addDays(today, 1);
  const overdue = [], todayL = [], tomL = [], noDue = []; const later = new Map();
  for (const o of rest) {
    const d = dueDay(o);
    if (d == null) noDue.push(o);
    else if (d < today) overdue.push(o);
    else if (d === today) todayL.push(o);
    else if (d === tomorrow) tomL.push(o);
    else { if (!later.has(d)) later.set(d, []); later.get(d).push(o); }
  }
  if (overdue.length) result.push({ key: 'overdue', title: 'Zaległe', overdue: true, orders: sortIn(overdue) });
  if (todayL.length) result.push({ key: 'today', title: 'Dziś', overdue: false, orders: sortIn(todayL) });
  if (tomL.length) result.push({ key: 'tomorrow', title: 'Jutro', overdue: false, orders: sortIn(tomL) });
  [...later.keys()].sort().forEach((d) => result.push({ key: 'd' + d, title: dayLabel(d), overdue: false, orders: sortIn(later.get(d)) }));
  if (noDue.length) result.push({ key: 'nodue', title: 'Bez terminu', overdue: false, orders: sortIn(noDue) });
  return result;
}
/** Zrealizowane: grupy wg daty realizacji, najnowsze najpierw */
export function groupCompleted(orders, today = todayStr()) {
  const done = orders.filter(isDone).map((o) => [o, completedDay(o)]);
  const by = new Map();
  for (const [o, d] of done) { const k = d ?? ''; if (!by.has(k)) by.set(k, []); by.get(k).push(o); }
  return [...by.keys()].sort((a, b) => (a < b ? 1 : a > b ? -1 : 0)).map((d) => {
    const t = d === '' ? 'bez daty' : d === today ? 'dziś' : d === addDays(today, -1) ? 'wczoraj' : dayLabel(d);
    return { key: 'done' + d, title: 'Zrealizowane – ' + t, overdue: false, orders: by.get(d) };
  });
}
export const hasNoDue = (orders) => orders.some((o) => !isDone(o) && !isStarred(o) && dueDay(o) == null);

// ───────────── kwoty (Stats) ─────────────
export function priceFor(title, prices) {
  const a = Assortment.ofTitle(title);
  if (a === 'palety') return prices.pallet ?? null;
  if (a === 'scinki') return prices.scinki ?? null;
  const len = TitleParts.parse(title).length;
  if (len === '20cm') return prices.p20 ?? prices.base ?? null;
  if (len === '25cm') return prices.p25 ?? prices.base ?? null;
  if (len === '33cm') return prices.p33 ?? prices.base ?? null;
  return prices.base ?? null;
}
export function units(title) {
  const a = Assortment.ofTitle(title);
  return a === 'palety' ? Assortment.pallets(title) : a === 'scinki' ? Assortment.scinkiMp(title) : Assortment.drewnoMp(title);
}
export function goodsAmount(o, prices) {
  const own = NotesFields.price(o.notes);
  if (own != null) return own;
  if (Assortment.of(o.title, o.notes) === 'inne') return 0;
  return units(o.title) * (priceFor(o.title, prices) ?? 0);
}
export const amountOf = (o, prices) => goodsAmount(o, prices) + (NotesFields.delivery(o.notes) ?? 0);
export function parsePrices(settings) {
  const p = (k) => Prices.parse(settings[k]);
  return { base: p('price'), p25: p('price25'), p33: p('price33'), p20: p('price20'), pallet: p('pricePallet'), scinki: p('priceScinki') };
}

// ───────────── pojemność / kalendarz ─────────────
export const DEFAULT_LIMIT = 25;
export const DEFAULT_WORK_DAYS = [1, 2, 3, 4, 5];
export const mpOf = (title) => Assortment.drewnoMp(title) + Assortment.scinkiMp(title);
export function loadByDay(orders) {
  const m = new Map();
  for (const o of orders) { if (isDone(o)) continue; const d = dueDay(o); if (!d) continue; m.set(d, (m.get(d) ?? 0) + mpOf(o.title)); }
  return m;
}
/** Kalendarz z aplikacji: mp zaplanowane + zrealizowane tego dnia */
export function calendarLoad(orders) {
  const m = loadByDay(orders);
  for (const o of orders) {
    if (!isDone(o) || isCancelled(o)) continue;
    const d = completedDay(o); if (!d) continue;
    m.set(d, (m.get(d) ?? 0) + mpOf(o.title));
  }
  return m;
}
export function easter(year) {
  const a = year % 19, b = Math.floor(year / 100), c = year % 100, d = Math.floor(b / 4), e = b % 4, f = Math.floor((b + 8) / 25);
  const g = Math.floor((b - f + 1) / 3), h = (19 * a + b - d - g + 15) % 30, i = Math.floor(c / 4), k = c % 4;
  const l = (32 + 2 * e + 2 * i - h - k) % 7, m = Math.floor((a + 11 * h + 22 * l) / 451);
  const month = Math.floor((h + l - 7 * m + 114) / 31), day = ((h + l - 7 * m + 114) % 31) + 1;
  return `${year}-${pad(month)}-${pad(day)}`;
}
const holCache = new Map();
export function holidays(year) {
  if (holCache.has(year)) return holCache.get(year);
  const e = easter(year); const y = (m, d) => `${year}-${pad(m)}-${pad(d)}`;
  const m = {
    [y(1, 1)]: 'Nowy Rok', [y(1, 6)]: 'Trzech Króli', [e]: 'Wielkanoc', [addDays(e, 1)]: 'Poniedziałek Wielkanocny',
    [y(5, 1)]: 'Święto Pracy', [y(5, 3)]: 'Święto Konstytucji 3 Maja', [addDays(e, 49)]: 'Zielone Świątki', [addDays(e, 60)]: 'Boże Ciało',
    [y(8, 15)]: 'Wniebowzięcie NMP', [y(11, 1)]: 'Wszystkich Świętych', [y(11, 11)]: 'Święto Niepodległości',
    [y(12, 25)]: 'Boże Narodzenie', [y(12, 26)]: 'Drugi dzień Bożego Narodzenia',
  };
  if (year >= 2025) m[y(12, 24)] = 'Wigilia';
  holCache.set(year, m); return m;
}
export const holidayName = (d) => holidays(+d.slice(0, 4))[d] ?? null;
export function isWorking(d, workDays = DEFAULT_WORK_DAYS, overrides = {}, useHolidays = false) {
  const w = dowMon1(d);
  if (w === 7) return false;
  if (d in overrides) return !!overrides[d];
  if (useHolidays && holidayName(d)) return false;
  return workDays.includes(w);
}
/** 'gray' | 'red' | 'orange' | 'green' (LoadColors.of) */
export function loadColor(load, limit, working) {
  if (!working) return 'gray';
  if (load >= limit - 1e-9 && load > 0) return 'red';
  if (load >= limit * 0.5) return 'orange';
  return 'green';
}

// ───────────── rozliczenie (Settlement) ─────────────
export const isCash = (o) => isDone(o) && !isCancelled(o) && !isPayLater(o) && !NotesFields.isOffice(o.notes);
/** Chwila zapłaty: „Zapłacono:” → „Zrealizowano:” → znacznik ukończenia z Google */
export function paidInstant(o) {
  const d = NotesFields.paidAt(o.notes) ?? NotesFields.completed(o.notes) ?? (o.completedAt ? new Date(o.completedAt) : null);
  return d && !isNaN(d) ? d : null;
}
export function cashLines(orders, sinceMs, prices) {
  const by = new Map(); const seen = new Set();
  for (const o of orders) {
    if (!isCash(o) || seen.has(o.id)) continue; seen.add(o.id);
    const i = paidInstant(o); if (!i || !(i.getTime() > sinceMs)) continue;
    const d = ymd(i); const cur = by.get(d) ?? { date: d, amount: 0, count: 0 };
    cur.amount += amountOf(o, prices); cur.count++; by.set(d, cur);
  }
  return [...by.values()].sort((a, b) => (a.date < b.date ? -1 : 1));
}
export function arrears(orders, prices, nameOf) {
  return orders.filter((o) => isDone(o) && !isCancelled(o) && isPayLater(o)).map((o) => ({ who: nameOf(o), amount: amountOf(o, prices), order: o }));
}
export const shortName = (s, max = 16) => { s = s.trim(); return s.length <= max ? s : s.slice(0, max - 1).trimEnd() + '…'; };
export function smsText(ls, counted, debtors, maxDebtors = 6, today = todayStr()) {
  const total = ls.reduce((a, l) => a + l.amount, 0);
  const out = [];
  if (!ls.length) out.push(dayLong(today) + ': 0 zł'); else ls.forEach((l) => out.push(dayLong(l.date) + ': ' + fmtZl(l.amount)));
  out.push('Suma: ' + fmtZl(total));
  if (counted != null && Math.abs(counted - total) >= 0.005) {
    const diff = counted - total;
    out.push('W saszetce: ' + fmtZl(counted) + ' (' + (diff > 0 ? '+' : '') + fmtZl(diff) + ')');
  }
  if (debtors.length) {
    out.push('Do zapłaty: ' + fmtZl(debtors.reduce((a, d) => a + d.amount, 0)) + ' (' + debtors.length + ' zam.)');
    [...debtors].sort((a, b) => b.amount - a.amount).slice(0, maxDebtors).forEach((d) => out.push(shortName(d.who) + ': ' + fmtZl(d.amount)));
    if (debtors.length > maxDebtors) out.push('+' + (debtors.length - maxDebtors) + ' więcej');
  }
  return out.join('\n');
}
export function countedTotal(counts) { return Object.entries(counts).reduce((a, [k, v]) => a + Number(k) * v, 0); }
export const BANKNOTES = [500, 200, 100, 50, 20, 10];

/** Kwota gotówki z dzisiaj (wg daty zapłaty) */
export function cashToday(orders, prices, today = todayStr()) {
  return cashLines(orders, -Infinity, prices).find((l) => l.date === today) ?? { date: today, amount: 0, count: 0 };
}

// ───────────── historia klienta ─────────────
export function historyForPhone(orders, phone) {
  const n = PhoneUtils.normalize(phone); if (!n) return [];
  return orders.filter((o) => phonesOf(o).includes(n)).sort((a, b) => {
    const da = completedDay(a) ?? dueDay(a) ?? '', db = completedDay(b) ?? dueDay(b) ?? '';
    return da < db ? 1 : da > db ? -1 : 0;
  });
}
/** Dane klienta do uzupełnienia nowego zamówienia z ostatniego zamówienia (VIP, dokument, ostrzeżenie, adres) */
export function clientDefaults(orders, phone) {
  const h = historyForPhone(orders, phone); if (!h.length) return null;
  const pick = (f) => { for (const o of h) { const v = f(o); if (v != null && v !== false) return v; } return null; };
  const vipO = h.find((o) => NotesFields.isVip(o.notes));
  return {
    address: pick((o) => NotesFields.address(o.notes)),
    vip: !!vipO, vipDesc: vipO ? NotesFields.vipDesc(vipO.notes) : null, vipColor: vipO ? NotesFields.vipColor(vipO.notes).key : 'pomarańczowy',
    doc: pick((o) => NotesFields.doc(o.notes)),
    warning: pick((o) => { const w = NotesFields.warning(o.notes); return w != null && w !== '' ? w : null; }),
  };
}

// ───────────── budowa / zapis zamówienia ─────────────
/** Formularz → notatki, zgodnie z kolejnością operacji w EditOrderScreen / OrderRepository.save */
export function buildNotes(form, base = { notes: '', status: 'needsAction' }, now = new Date()) {
  let n = NotesFields.withExtra(String(form.notes ?? '').trim(), {
    vip: form.vip, price: form.price, inne: form.assortment === 'inne', km: form.km, doc: form.doc,
    delivery: form.delivery, vehicle: form.vehicle || null,
    vipDesc: form.vipDesc, vipColor: form.vipColor,
  });
  n = NotesFields.withAddress(n, form.address);
  n = NotesFields.copyMeta(base.notes ?? '', n);
  if (form.cancelled && form.done) n = NotesFields.withCancelled(n, true);
  n = NotesFields.applyPayMode(base.notes ?? '', n, form.payMode ?? 'cash', now);
  n = NotesFields.notesWithPhone(n, form.phone);
  const wasDone = base.status === 'completed';
  const created = NotesFields.created(base.notes ?? '') ?? (base.isNew ? now : null);
  const completed = !form.done ? null : (NotesFields.completed(base.notes ?? '') ?? (wasDone && base.completedAt ? new Date(base.completedAt) : now));
  if (!form.done) n = NotesFields.withoutStatusLine(n);
  n = NotesFields.withDates(n, created, completed);
  if (form.warning !== undefined) n = NotesFields.withWarning(n, (form.warning ?? '').trim() === '' ? null : form.warning);
  n = NotesFields.withStar(n, !!form.starred);
  return n;
}
/** Zamówienie → pola formularza */
export function formFromOrder(o) {
  const a = Assortment.of(o.title, o.notes);
  const t = parseTitleFields(o.title, a === 'inne' ? 'inne' : a);
  const phones = phonesOf(o);
  const addrs = NotesFields.addresses(o.notes);
  const doc = NotesFields.doc(o.notes);
  return {
    ...t, assortment: a,
    phone: phones.map((p) => PhoneUtils.short(p)).join(', '),
    address: NotesFields.joinAddresses(addrs),
    notes: NotesFields.preview(o.notes),
    due: dueDay(o) ?? '',
    starred: isStarred(o), done: isDone(o), cancelled: isCancelled(o),
    vip: NotesFields.isVip(o.notes), vipDesc: NotesFields.vipDesc(o.notes) ?? '', vipColor: NotesFields.vipColor(o.notes).key,
    price: NotesFields.price(o.notes) != null ? fmtNum(NotesFields.price(o.notes)).replace(/\u00a0/g, '') : '',
    delivery: NotesFields.delivery(o.notes) != null ? fmtNum(NotesFields.delivery(o.notes)).replace(/\u00a0/g, '') : '',
    vehicle: NotesFields.vehicle(o.notes) ?? '',
    km: NotesFields.km(o.notes) ?? '',
    doc: doc ? { kind: doc.kind, nip: doc.nip ?? '', firma: doc.firma ?? '' } : null,
    payMode: NotesFields.payMode(o.notes),
    warning: NotesFields.warning(o.notes) ?? '',
  };
}
export const emptyForm = () => ({
  assortment: 'drewno', amount: '', length: '', palQty: '', desc: '', qty: '', unit: '', fine: false, coarse: false, dry: 'suche',
  phone: '', address: '', notes: '', due: '', starred: false, done: false, cancelled: false,
  vip: false, vipDesc: '', vipColor: 'pomarańczowy', price: '', delivery: '', vehicle: '', km: '', doc: null, payMode: 'cash', warning: '',
});
/** Payload do Google Tasks (tytuł, notatki, termin, status) – tylko pola, które zna aplikacja */
export function taskPayload(form, base, now = new Date()) {
  const notes = buildNotes(form, base, now);
  const due = form.due ? `${form.due}T00:00:00.000Z` : null;
  const body = { title: buildTitle(form).trim(), notes, due, status: form.done ? 'completed' : 'needsAction' };
  if (!form.done) body.completed = null;
  return body;
}
/** Szybkie przełączniki */
export function togglePayloadDone(o, done, now = new Date()) {
  const f = formFromOrder(o); f.done = done; if (!done) f.cancelled = false;
  // formularz nie zna ukrytych linii nieznanych typów → przepisujemy je z oryginału
  return taskPayload(f, { notes: o.notes, status: o.status, completedAt: o.completedAt }, now);
}
