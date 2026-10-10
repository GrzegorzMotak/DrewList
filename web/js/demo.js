// Tryb demo (?demo=1): dane przykładowe w pamięci, bez logowania i bez kontaktu z Google.
import { addDays, todayStr, formatStamp } from './core.js';

export function demoApi() {
  const t0 = todayStr();
  const at = (off, h = 10, m = 0) => { const [y, mo, d] = addDays(t0, off).split('-').map(Number); return formatStamp(new Date(y, mo - 1, d, h, m)); };
  const due = (off) => addDays(t0, off) + 'T00:00:00.000Z';
  let n = 0;
  const T = (title, notes, off, extra = {}) => ({ id: 'demo' + ++n, title, notes, due: off == null ? null : due(off), status: 'needsAction', updated: new Date().toISOString(), ...extra });
  const D = (title, notes, offDone, extra = {}) => T(title, `${notes}\nZrealizowano: ${at(offDone)}`, null, { status: 'completed', completed: new Date(Date.now() + offDone * 864e5).toISOString(), ...extra });
  let tasks = [
    T('10mp 25cm', 'Gwiazdka: tak\nOstrzeżenie: nie odbiera, dzwonić dwa razy\nTel: 604 111 222\nAdres: Gorlice, ul. Leśna 5\nDodano: ' + at(-3), -1),
    T('5mp 25cm drobno rąbane', 'VIP: tak\nVIP kolor: niebieski\nVIP opis: teść\nDostawa: 50\nAuto: małe\nDokument: paragon\nTel: 600 123 456\nAdres: Ropa 15\nBrama od podwórka\nDodano: ' + at(-2), 0),
    T('8mp 33cm', 'VIP: tak\nDokument: faktura\nNIP: 1234563218\nFirma: Tartak Nowak Sp. z o.o.\nCena: 2 400\nDostawa: 80\nAuto: duże\nTel: 512 987 654, 500 111 222\nAdres: Kwiatonowice 112 / Gorlice, Rynek 3\nDodano: ' + at(-1), 0),
    T('3pal 25cm suche', 'Tel: 733 222 111\nAdres: Biecz, Krakowska 9\nPłatność: biuro\nDodano: ' + at(-1), 1),
    T('6mp 25cm', 'Tel: 698 777 888\nAdres: Sękowa 44\nzadzwonić przed dostawą\nDodano: ' + at(0), 1),
    T('10mp 33cm', 'Tel: 501 222 333\nAdres: Libusza 7\nDodano: ' + at(0), 3),
    T('5mp ścinki', 'Tel: 605 444 555\nAdres: Moszczenica 2', 3),
    T('7mp 25cm', 'Tel: 790 100 200\nAdres: Uścienne 12', 5),
    T('4mp 25cm', 'Tel: 662 303 404\nAdres: Bystra 3', 5),
    T('10mp 25cm', 'Gwiazdka: tak\nTel: 888 999 000\nAdres: Siary 21', 9),
    T('Brykiet • 2 palety', 'Asortyment: Inne\nCena: 360\nTel: 515 616 717\nAdres: Gorlice, Piłsudskiego 1', 6),
    T('6mp 25cm', 'Tel: 600 999 888\nAdres: Zagórzany 8', null),
    T('3mp 25cm', 'Tel: 721 721 721\nAdres: Kobylanka 5', null),
    D('5mp 25cm', 'Tel: 600 123 456\nAdres: Ropa 15\nVIP: tak\nVIP kolor: niebieski\nVIP opis: teść\nDokument: paragon', -1),
    D('10mp 25cm', 'Tel: 604 700 800\nAdres: Gorlice, Mickiewicza 4', -1),
    D('4mp 33cm', 'Tel: 505 101 202\nAdres: Biecz, Rynek 2', -1),
    D('9mp 25cm', 'Płatność: później\nTel: 507 606 505\nAdres: Rożnowice 17', -1),
    D('4mp 25cm', 'Tel: 603 345 678\nAdres: Gorlice, Węgierska 12', 0),
    D('3mp 33cm', 'Tel: 515 515 515\nAdres: Ropa 3\nPłatność: biuro', 0),
    D('5mp 25cm', 'Tel: 536 400 300\nAdres: Szymbark 3', -2),
    D('6mp 25cm', 'Tel: 664 200 100\nAdres: Stróżówka 9\nPłatność: biuro', -2),
    D('8mp 25cm', 'Płatność: później\nTel: 604 111 222\nAdres: Gorlice, ul. Leśna 5\nOstrzeżenie: nie odbiera, dzwonić dwa razy', -6),
    D('3mp 25cm', 'Status: Rezygnacja\nTel: 799 808 807\nAdres: Glinik 1', -3),
    D('10mp 25cm', 'Tel: 600 123 456\nAdres: Ropa 15\nVIP: tak\nVIP kolor: niebieski\nVIP opis: teść', -40),
  ];
  const wait = (v) => new Promise((r) => setTimeout(() => r(structuredClone(v)), 60));
  return {
    demo: true,
    lists: () => wait([{ id: 'demo-list', title: 'Zamówienia drewno (demo)' }, { id: 'demo-list2', title: 'Inna lista (demo)' }]),
    tasks: (listId) => wait(listId === 'demo-list' ? tasks : []),
    insert: (listId, body) => { const t = { id: 'demo' + ++n, updated: new Date().toISOString(), ...body, completed: body.status === 'completed' ? new Date().toISOString() : undefined }; tasks.push(t); return wait(t); },
    patch: (listId, id, body) => { const t = tasks.find((x) => x.id === id); Object.assign(t, body); if (body.status === 'completed') t.completed = new Date().toISOString(); if (body.completed === null) delete t.completed; return wait(t); },
    remove: (listId, id) => { tasks = tasks.filter((x) => x.id !== id); return wait(null); },
  };
}
