// Testy logiki – przykłady przeniesione z testów Androida (NotesFieldsTest, TitlePartsTest, SettlementTest,
// DocumentTest, DeliveryTest, MultiPhoneTest, OrderGroupsTest, CalendarTest…).
import test from 'node:test';
import assert from 'node:assert/strict';
import * as C from '../js/core.js';
const { NotesFields: N } = C;
const d = (y, m, dd, h = 0, mi = 0) => new Date(y, m - 1, dd, h, mi);

test('adres / podgląd (NotesFieldsTest.parse)', () => {
  assert.equal(N.address('Tel: 600 123 456\nAdres: Gorlice, ul. Leśna 5\nbrama'), 'Gorlice, ul. Leśna 5');
  assert.equal(N.address('Tel: 512 987 654\nKwiatonowice 112, płatność gotówką'), 'Kwiatonowice 112, płatność gotówką');
  assert.equal(N.address('600123456 Ropa 15'), 'Ropa 15');
  assert.equal(N.address('tel. 600-123-456, Ropa 15'), 'Ropa 15');
  assert.equal(N.address('Tel: 600 123 456'), null);
  assert.equal(N.preview('Tel: 600 123 456\nAdres: X 1\nbrama'), 'brama');
  assert.equal(N.preview('Tel: 600 123 456\nRopa 15\npies'), 'pies');
  assert.equal(N.withAddress('Adres: Stara 2\nTel: 1\nx', 'Nowa 1'), 'Adres: Nowa 1\nTel: 1\nx');
  assert.equal(N.withAddress('Adres: Stara 2\nTel: 1', ''), 'Tel: 1');
});

test('rezygnacja', () => {
  const n = N.withCancelled('Tel: 600 123 456\nbrama', true);
  assert.equal(n, 'Status: Rezygnacja\nTel: 600 123 456\nbrama');
  assert.equal(N.isCancelled(n), true);
  assert.equal(N.preview(N.withCancelled('Tel: 600 123 456\nAdres: Ropa 1\npies', true)), 'pies');
  assert.equal(N.address('Status: Rezygnacja\nTel: 600 123 456'), null);
  assert.equal(N.withCancelled(n, false), 'Tel: 600 123 456\nbrama');
  assert.equal(N.isCancelled('Tel: 600 123 456'), false);
  assert.equal(N.isCancelled('Status: rezygnacja'), true);
});

test('daty Dodano/Zrealizowano', () => {
  const t = d(2026, 10, 4, 13, 50);
  const n = N.withDates('Tel: 600 123 456\nAdres: Ropa 1\npies', t, null);
  assert.equal(n, 'Tel: 600 123 456\nAdres: Ropa 1\npies\nDodano: ' + C.formatStamp(t));
  assert.equal(n.endsWith('Dodano: 04.10.2026 13:50'), true);
  assert.equal(+N.created(n), +t);
  assert.equal(N.preview(n + '\nZrealizowano: 05.10.2026 08:00'), 'pies');
  const done = N.withDates(n, N.created(n), t);
  assert.equal(+N.completed(done), +t);
  assert.equal(N.completed(N.withDates(done, N.created(done), null)), null);
  assert.equal(N.copyMeta('stare\nDodano: 01.10.2026 10:00', 'nowe'), 'nowe\nDodano: 01.10.2026 10:00');
  assert.equal(N.address('Dodano: 01.10.2026 10:00\nRopa 1'), 'Ropa 1');
});

test('gwiazdka', () => {
  const n = N.withStar('Tel: 600 123 456\nAdres: Ropa 1\npies', true);
  assert.equal(n, 'Gwiazdka: tak\nTel: 600 123 456\nAdres: Ropa 1\npies');
  assert.equal(N.isStarred(n), true);
  assert.equal(N.preview(n), 'pies');
  assert.equal(N.withStar(n, false), 'Tel: 600 123 456\nAdres: Ropa 1\npies');
  assert.equal(N.address('Gwiazdka: tak\nRopa 2'), 'Ropa 2');
});

test('płatność: później / biuro / zapłacono', () => {
  const later = N.applyPay('x', 'x', true);
  assert.equal(later, 'Płatność: później\nx');
  assert.equal(N.payMode(later), 'later');
  const paid = N.applyPay(later, later, false, d(2026, 10, 9, 12, 30));
  assert.equal(paid, 'x\nZapłacono: 09.10.2026 12:30');
  assert.equal(N.payMode(paid), 'cash');
  assert.equal(+N.paidAt(paid), +d(2026, 10, 9, 12, 30));
  assert.equal(N.applyPayMode('x', 'x', 'office'), 'Płatność: biuro\nx');
  assert.equal(N.isOffice('Płatność: biuro'), true);
  assert.equal(N.preview('Płatność: później\nZapłacono: 01.01.2026 10:00\nAdres: X 1\nbrama'), 'brama');
});

test('dokument / VIP / cena / km (DocumentTest)', () => {
  const n = N.withExtra('Brama od podwórka', { vip: true, price: '1200', km: 12, doc: { kind: 'faktura', nip: '1234563218', firma: 'Tartak Nowak Sp. z o.o.' } });
  assert.ok(n.includes('Dokument: faktura')); assert.ok(n.includes('NIP: 1234563218')); assert.ok(n.includes('Firma: Tartak Nowak Sp. z o.o.'));
  const back = N.doc(n);
  assert.equal(back.kind, 'faktura'); assert.equal(back.nip, '1234563218'); assert.equal(back.firma, 'Tartak Nowak Sp. z o.o.');
  assert.equal(N.docLabel(back), 'FAKTURA • NIP 123-456-32-18');
  assert.equal(N.isVip(n), true); assert.equal(N.price(n), 1200); assert.equal(N.km(n), 12);
  assert.equal(N.withoutExtra(n), 'Brama od podwórka');
  assert.equal(N.preview(N.withAddress(n, 'Gorlice 1')), 'Brama od podwórka');
  const r = N.withExtra('x', { doc: { kind: 'paragon', nip: '123' } });
  assert.ok(r.includes('Dokument: paragon')); assert.ok(!r.includes('NIP:'));
  assert.equal(N.docLabel(N.doc(r)), 'PARAGON');
  assert.equal(N.doc(N.withExtra('x', {})), null);
  assert.equal(N.doc('Dokument: coś innego'), null);
});

test('NIP', () => {
  for (const s of ['1234563218', '123-456-32-18', '123 456 32 18', 'PL1234563218', '5260001246', '5252248481']) assert.equal(C.Nip.isValid(s), true, s);
  for (const s of ['1234563219', '123456321', '12345632188', '', '1234567890', null]) assert.equal(C.Nip.isValid(s), false, String(s));
  assert.equal(C.Nip.format('1234563218'), '123-456-32-18'); assert.equal(C.Nip.format('12-345'), '12345');
});

test('dostawa / auto (DeliveryTest)', () => {
  const n = N.withExtra('uwaga', { delivery: '50', vehicle: 'duze' });
  assert.ok(n.includes('Dostawa: 50')); assert.ok(n.includes('Auto: duże'));
  assert.equal(N.delivery(n), 50); assert.equal(N.vehicle(n), 'duze');
  assert.equal(N.withoutExtra(n), 'uwaga'); assert.equal(N.fullText(n), 'uwaga');
  assert.equal(N.delivery('Dostawa: rano'), null);
  assert.equal(N.withoutExtra('Dostawa: rano'), 'Dostawa: rano');
  assert.equal(N.deliveryLabel(50), '+dostawa 50 zł');
  const o = { id: '1', title: '5mp 25cm', notes: n, status: 'needsAction' };
  const prices = { base: 300 };
  assert.equal(C.amountOf(o, prices), 1550); assert.equal(C.goodsAmount(o, prices), 1500);
  assert.equal(C.amountOf({ ...o, notes: 'Cena: 1080' }, prices), 1080);
});

test('VIP opis i kolor', () => {
  const n = N.withExtra('x', { vip: true, vipDesc: 'teść', vipColor: 'niebieski' });
  assert.equal(n, 'VIP: tak\nVIP kolor: niebieski\nVIP opis: teść\nx');
  assert.equal(N.vipDesc(n), 'teść'); assert.equal(N.vipColor(n).key, 'niebieski');
  assert.equal(N.vipLabel('teść'), 'VIP teść'); assert.equal(N.vipLabel(null), 'VIP');
  assert.equal(N.withExtra('x', { vip: true }), 'VIP: tak\nx'); // pomarańczowy = brak linii
  assert.equal(N.vipColor('VIP kolor: nieznany').key, 'pomarańczowy');
  assert.equal(N.vipColor('VIP kolor: Pomaranczowy').key, 'pomarańczowy');
});

test('ostrzeżenie', () => {
  const n = N.withWarning('Tel: 1\nx', 'nie płaci');
  assert.equal(n, 'Ostrzeżenie: nie płaci\nTel: 1\nx');
  assert.equal(N.warning(n), 'nie płaci');
  assert.equal(N.withWarning(n, null), 'Tel: 1\nx');
  assert.equal(N.withWarning('x', 'a\nb'), 'Ostrzeżenie: a / b\nx');
  assert.equal(N.warning('x'), null); assert.equal(N.warning('Ostrzeżenie:'), '');
  assert.equal(N.preview(n.replace('Tel: 1', 'Tel: 600 123 456')), 'x');
});

test('telefony (MultiPhoneTest)', () => {
  assert.deepEqual(C.PhoneUtils.splitNumbers('600 123 456, +48 500-111-222'), ['600123456', '500111222']);
  assert.deepEqual(C.PhoneUtils.splitNumbers('600123456; 600 123 456'), ['600123456']);
  assert.equal(C.PhoneUtils.normalize('0048600123456'), '600123456');
  assert.equal(C.PhoneUtils.normalize('12345'), null);
  assert.deepEqual(C.PhoneUtils.extractAll('Tel: 600 123 456, 500-111-222'), ['600123456', '500111222']);
  assert.equal(N.withPhones('Tel: 600 123 456\nbrama', ['600123456', '500111222']), 'Tel: 600 123 456, 500 111 222\nbrama');
  assert.equal(N.notesWithPhone('brama', '600123456'), 'Tel: 600 123 456\nbrama');
  assert.equal(N.notesWithPhone('Tel: 600 123 456', '600123456'), 'Tel: 600 123 456');
  assert.deepEqual(N.addresses('Adres: Ropa 1 / Gorlice 2'), ['Ropa 1', 'Gorlice 2']);
  assert.equal(N.address('Adres: Ropa 1 / Gorlice 2'), 'Ropa 1');
});

test('tytuł (TitlePartsTest + drobno rąbane/palety)', () => {
  assert.deepEqual(C.TitleParts.parse('10mp 25cm'), { amount: '10mp', length: '25cm' });
  assert.deepEqual(C.TitleParts.parse('5 mp 33 cm'), { amount: '5mp', length: '33cm' });
  assert.deepEqual(C.TitleParts.parse('6mp buk 33cm'), { amount: '6mp buk', length: '33cm' });
  assert.deepEqual(C.TitleParts.parse('7mp'), { amount: '7mp', length: '' });
  assert.deepEqual(C.TitleParts.parse('40cm'), { amount: '', length: '40cm' });
  assert.deepEqual(C.TitleParts.parse('5mp 25cm drobno rąbane'), { amount: '5mp', length: '25cm' });
  assert.equal(C.TitleParts.isFine('5mp 25cm drobno rąbane'), true);
  assert.equal(C.TitleParts.isCoarse('5mp 33cm grubo rąbane'), true);
  assert.deepEqual(C.TitleParts.parse('5mp 33cm grubo rąbane'), { amount: '5mp', length: '33cm' });
  assert.equal(C.buildTitle({ assortment: 'drewno', amount: '5mp', length: '33cm', coarse: true }), '5mp 33cm grubo rąbane');
  assert.equal(C.parseTitleFields('5mp 33cm grubo rąbane', 'drewno').coarse, true);
  assert.equal(C.TitleParts.dryness('3pal 25cm suche'), 'suche');
  assert.equal(C.buildTitle({ assortment: 'drewno', amount: '5mp', length: '25cm', fine: true }), '5mp 25cm drobno rąbane');
  assert.equal(C.buildTitle({ assortment: 'palety', palQty: '3', length: '25cm', dry: 'suche' }), '3pal 25cm suche');
  assert.equal(C.buildTitle({ assortment: 'scinki', amount: '5mp' }), '5mp ścinki');
  assert.equal(C.buildTitle({ assortment: 'inne', desc: 'Brykiet', qty: '2', unit: 'palety' }), 'Brykiet • 2 palety');
  assert.deepEqual(C.parseTitleFields('Brykiet • 2 palety', 'inne'), { assortment: 'inne', amount: '', length: '', palQty: '', desc: 'Brykiet', qty: '2', unit: 'palety', fine: false, dry: '', coarse: false });
  assert.equal(C.parseTitleFields('3pal 25cm mokre', 'palety').dry, 'mokre');
  assert.equal(C.Assortment.ofTitle('6pal 25cm'), 'palety'); assert.equal(C.Assortment.ofTitle('5mp ścinki'), 'scinki');
  assert.equal(C.Assortment.drewnoMp('7,5mp 25cm'), 7.5); assert.equal(C.Assortment.drewnoMp('10mp25cm'), 10);
});

test('formatowanie liczb', () => {
  assert.equal(C.fmtZl(4250), '4 250 zł'); assert.equal(C.fmtZl(3300.5), '3 300,50 zł'); assert.equal(C.fmtZl(-100), '-100 zł');
  assert.equal(C.fmtNum(1200), '1\u00a0200'); assert.equal(C.fmtNum(7.5), '7,5');
  assert.equal(C.Prices.parse('1 200,50'), 1200.5); assert.equal(C.Prices.parse('abc'), null);
});

// ── rozliczenie (SettlementTest)
const done = (id, title, notes) => ({ id: 'r' + id, title, notes, status: 'completed', due: null, completedAt: null });
const orders = [
  done(1, '5mp 25cm', 'Zrealizowano: 12.10.2026 10:00'),
  done(2, '10mp 25cm', 'Zrealizowano: 13.10.2026 09:00'),
  done(3, '4mp 25cm', 'Zrealizowano: 13.10.2026 11:00'),
  done(4, '9mp 25cm', 'Zrealizowano: 13.10.2026 12:00\nPłatność: później'),
  done(5, '3mp 25cm', 'Zrealizowano: 13.10.2026 12:30\nPłatność: biuro'),
  done(6, '2mp 25cm', 'Zrealizowano: 13.10.2026 13:00\nStatus: rezygnacja'),
  done(7, '1mp 25cm', 'Zrealizowano: 01.10.2026 13:00'),
];
const prices = { base: 300 };
test('gotówka bez później/biuro/rezygnacji/starych', () => {
  const l = C.cashLines(orders, +d(2026, 10, 10), prices);
  assert.deepEqual(l.map((x) => x.date), ['2026-10-12', '2026-10-13']);
  assert.equal(l[0].amount, 1500); assert.equal(l[1].amount, 4200);
});
test('tylko po ostatnim rozliczeniu', () => {
  const l = C.cashLines(orders, +d(2026, 10, 13, 9, 30), prices);
  assert.equal(l.length, 1); assert.equal(l[0].amount, 1200);
});
test('SMS', () => {
  assert.equal(C.smsText([{ date: '2026-10-14', amount: 4250, count: 3 }], null, [], 6, '2026-10-09'), 'Środa 14.10.26: 4 250 zł\nSuma: 4 250 zł');
  const t = C.smsText([{ date: '2026-10-12', amount: 1500 }, { date: '2026-10-13', amount: 4200 }], 5600, [{ who: 'Kowalski', amount: 2700 }, { who: 'Nowak', amount: 600.5 }]);
  assert.ok(t.startsWith('Poniedziałek 12.10.26: 1 500 zł\nWtorek 13.10.26: 4 200 zł\nSuma: 5 700 zł'), t);
  assert.ok(t.includes('W saszetce: 5 600 zł (-100 zł)'));
  assert.ok(t.includes('Do zapłaty: 3 300,50 zł (2 zam.)\nKowalski: 2 700 zł\nNowak: 600,50 zł'));
  assert.equal(C.countedTotal({ 500: 2, 200: 1, 50: 1, 20: 1 }), 1270);
});
test('zaległości', () => {
  const a = C.arrears(orders, prices, () => 'X');
  assert.equal(a.length, 1); assert.equal(a[0].amount, 2700);
});

// ── grupowanie (OrderGroupsTest)
test('grupy: ★ Ważne, zaległe, dziś, jutro, dni, bez terminu, zrealizowane', () => {
  const o = (id, due, notes = '', status = 'needsAction') => ({ id, title: '5mp 25cm', notes, status, due: due ? due + 'T00:00:00.000Z' : null, completedAt: null });
  const list = [
    o('a', '2026-10-09'), o('b', '2026-10-10'), o('c', '2026-10-11'), o('d', '2026-10-15'), o('e', null),
    o('f', '2026-10-20', 'Gwiazdka: tak'), o('g', null, 'Gwiazdka: tak'), o('h', '2026-10-15'),
    o('z', '2026-10-01', 'Zrealizowano: 09.10.2026 10:00', 'completed'), o('y', null, 'Zrealizowano: 10.10.2026 08:00', 'completed'),
  ];
  const g = C.groupOrders(list, '2026-10-10');
  assert.deepEqual(g.map((x) => x.title), ['★ Ważne', 'Zaległe', 'Dziś', 'Jutro', 'czw., 15 paź', 'Bez terminu']);
  assert.deepEqual(g[0].orders.map((x) => x.id), ['f', 'g']); // z terminem najpierw
  assert.equal(g[1].overdue, true);
  assert.deepEqual(g[4].orders.map((x) => x.id), ['d', 'h']);
  assert.equal(C.hasNoDue(list), true);
  const dg = C.groupCompleted(list, '2026-10-10');
  assert.deepEqual(dg.map((x) => x.title), ['Zrealizowane – dziś', 'Zrealizowane – wczoraj']);
});

// ── kalendarz / pojemność
test('kolory obłożenia', () => {
  assert.equal(C.loadColor(0, 25, false), 'gray'); assert.equal(C.loadColor(25, 25, true), 'red');
  assert.equal(C.loadColor(12.5, 25, true), 'orange'); assert.equal(C.loadColor(12.4, 25, true), 'green'); assert.equal(C.loadColor(0, 25, true), 'green');
  assert.equal(C.isWorking('2026-10-11', [1, 2, 3, 4, 5, 6]), false); // niedziela nigdy
  assert.equal(C.isWorking('2026-10-10', [1, 2, 3, 4, 5]), false); // sobota
  assert.equal(C.isWorking('2026-10-10', [1, 2, 3, 4, 5], { '2026-10-10': true }), true);
  assert.equal(C.isWorking('2026-11-11', [1, 2, 3, 4, 5], {}, true), false); // święto
  assert.equal(C.holidayName('2026-04-05'), 'Wielkanoc'); assert.equal(C.easter(2026), '2026-04-05');
  const m = C.loadByDay([{ id: '1', title: '10mp 25cm', notes: '', status: 'needsAction', due: '2026-10-12T00:00:00.000Z' }, { id: '2', title: '5mp ścinki', notes: '', status: 'needsAction', due: '2026-10-12T00:00:00.000Z' }, { id: '3', title: '3pal', notes: '', status: 'needsAction', due: '2026-10-12T00:00:00.000Z' }]);
  assert.equal(m.get('2026-10-12'), 15);
});

// ── pełny obieg formularz → zadanie → formularz (zgodność formatu)
test('zapis zamówienia: format zgodny z aplikacją i bezstratny', () => {
  const f = { ...C.emptyForm(), assortment: 'drewno', amount: '5mp', length: '25cm', fine: true, phone: '600 123 456', address: 'Gorlice, Leśna 5',
    notes: 'brama', due: '2026-10-12', starred: true, vip: true, vipDesc: 'teść', vipColor: 'niebieski', delivery: '50', vehicle: 'male',
    doc: { kind: 'faktura', nip: '1234563218', firma: 'Nowak' }, warning: 'dzwonić przed' };
  const now = d(2026, 10, 10, 18, 40);
  const p = C.taskPayload(f, { notes: '', status: 'needsAction', isNew: true }, now);
  assert.equal(p.title, '5mp 25cm drobno rąbane'); assert.equal(p.due, '2026-10-12T00:00:00.000Z'); assert.equal(p.status, 'needsAction');
  assert.equal(p.completed, null);
  assert.equal(p.notes, 'Gwiazdka: tak\nOstrzeżenie: dzwonić przed\nTel: 600 123 456\nAdres: Gorlice, Leśna 5\nVIP: tak\nVIP kolor: niebieski\nVIP opis: teść\nDostawa: 50\nAuto: małe\nDokument: faktura\nNIP: 1234563218\nFirma: Nowak\nbrama\nDodano: 10.10.2026 18:40');
  const o = { id: 'x', ...p, completedAt: null };
  const back = C.formFromOrder(o);
  assert.equal(back.amount, '5mp'); assert.equal(back.fine, true); assert.equal(back.vipDesc, 'teść'); assert.equal(back.vipColor, 'niebieski');
  assert.equal(back.delivery, '50'); assert.equal(back.vehicle, 'male'); assert.equal(back.notes, 'brama'); assert.equal(back.phone, '600 123 456');
  assert.equal(back.warning, 'dzwonić przed'); assert.equal(back.doc.nip, '1234563218'); assert.equal(back.starred, true);
  // ponowny zapis bez zmian nie zmienia notatek
  const p2 = C.taskPayload(back, { notes: o.notes, status: o.status }, d(2026, 10, 11));
  assert.equal(p2.notes, o.notes);
  // odhaczenie dopisuje Zrealizowano, cofnięcie usuwa
  const dn = C.togglePayloadDone(o, true, d(2026, 10, 12, 9, 5));
  assert.equal(dn.status, 'completed'); assert.ok(dn.notes.endsWith('Dodano: 10.10.2026 18:40\nZrealizowano: 12.10.2026 09:05'), dn.notes);
  const re = C.togglePayloadDone({ ...o, ...dn }, false);
  assert.equal(re.status, 'needsAction'); assert.equal(re.notes.includes('Zrealizowano'), false); assert.equal(re.completed, null);
});

test('zapłata zaległości: Płatność: później → Zapłacono', () => {
  const o = { id: 'u', title: '5mp 25cm', notes: 'Płatność: później\nTel: 600 123 456\nZrealizowano: 05.10.2026 10:00', status: 'completed' };
  const f = C.formFromOrder(o); assert.equal(f.payMode, 'later');
  f.payMode = 'cash';
  const p = C.taskPayload(f, o, d(2026, 10, 9, 12, 30));
  assert.ok(p.notes.includes('Zapłacono: 09.10.2026 12:30')); assert.ok(!p.notes.includes('Płatność'));
  assert.ok(p.notes.includes('Zrealizowano: 05.10.2026 10:00'));
});

test('historia klienta i uzupełnianie', () => {
  const a = { id: '1', title: '5mp 25cm', notes: 'Tel: 600 123 456\nAdres: Ropa 1\nVIP: tak\nVIP opis: teść\nOstrzeżenie: gotówka\nDokument: paragon', status: 'completed', completedAt: '2026-05-01T10:00:00Z' };
  const b = { id: '2', title: '3mp 25cm', notes: '+48 500 111 222', status: 'needsAction', due: '2026-10-12T00:00:00.000Z' };
  assert.deepEqual(C.historyForPhone([a, b], '0048600123456').map((x) => x.id), ['1']);
  const cd = C.clientDefaults([a, b], '600123456');
  assert.equal(cd.address, 'Ropa 1'); assert.equal(cd.vip, true); assert.equal(cd.vipDesc, 'teść'); assert.equal(cd.warning, 'gotówka'); assert.equal(cd.doc.kind, 'paragon');
  assert.equal(C.clientDefaults([a], '111222333'), null);
});
