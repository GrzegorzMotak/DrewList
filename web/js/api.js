// Logowanie Google (Google Identity Services, model tokenowy) + Google Tasks REST API.
// Token dostępu żyje ok. godziny i jest trzymany tylko w sessionStorage tej karty. Brak serwera, brak sekretów.
const SCOPE = 'https://www.googleapis.com/auth/tasks';
const BASE = 'https://tasks.googleapis.com/tasks/v1';
const TOKEN_KEY = 'drewlist.token';

let tokenClient = null, token = null, expiresAt = 0, pending = null;

function loadScript(src) {
  return new Promise((res, rej) => {
    if (document.querySelector(`script[src="${src}"]`)) return res();
    const s = document.createElement('script'); s.src = src; s.async = true; s.onload = res; s.onerror = () => rej(new Error('Nie udało się załadować ' + src));
    document.head.appendChild(s);
  });
}

export const Auth = {
  restore() {
    try { const t = JSON.parse(sessionStorage.getItem(TOKEN_KEY) || 'null'); if (t && t.exp > Date.now() + 30000) { token = t.token; expiresAt = t.exp; return true; } } catch { /* nic */ }
    return false;
  },
  get signedIn() { return !!token && expiresAt > Date.now() + 5000; },
  async init(clientId) {
    await loadScript('https://accounts.google.com/gsi/client');
    tokenClient = google.accounts.oauth2.initTokenClient({
      client_id: clientId, scope: SCOPE,
      callback: (r) => {
        const p = pending; pending = null;
        if (r.error) { p?.rej(new Error(r.error_description || r.error)); return; }
        token = r.access_token; expiresAt = Date.now() + (Number(r.expires_in) || 3600) * 1000;
        sessionStorage.setItem(TOKEN_KEY, JSON.stringify({ token, exp: expiresAt }));
        p?.res(token);
      },
      error_callback: (e) => { const p = pending; pending = null; p?.rej(new Error(e.type || 'Logowanie przerwane')); },
    });
  },
  /** interactive=true → okno wyboru konta; false → próba po cichu (prompt: '') */
  request(interactive) {
    return new Promise((res, rej) => { pending = { res, rej }; tokenClient.requestAccessToken({ prompt: interactive ? 'consent' : '' }); });
  },
  signOut() {
    if (token && window.google) google.accounts.oauth2.revoke(token, () => {});
    token = null; expiresAt = 0; sessionStorage.removeItem(TOKEN_KEY);
  },
};

async function call(method, path, body, retry = true) {
  if (!Auth.signedIn && tokenClient) { try { await Auth.request(false); } catch { throw new Error('Sesja wygasła – zaloguj się ponownie.'); } }
  const r = await fetch(BASE + path, {
    method, headers: { Authorization: 'Bearer ' + token, ...(body ? { 'Content-Type': 'application/json' } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (r.status === 401 && retry && tokenClient) { token = null; await Auth.request(false); return call(method, path, body, false); }
  if (r.status === 204) return null;
  if (!r.ok) { let m = r.statusText; try { m = (await r.json()).error?.message || m; } catch { /* nic */ } const e = new Error(`Google Tasks ${r.status}: ${m}`); e.status = r.status; throw e; }
  return r.json();
}

export const TasksApi = {
  async lists() { const out = []; let page; do { const r = await call('GET', '/users/@me/lists?maxResults=100' + (page ? '&pageToken=' + page : '')); out.push(...(r.items ?? [])); page = r.nextPageToken; } while (page); return out; },
  /** otwarte + zrealizowane z ostatnich [completedDays] dni (0 = wszystkie) – jak synchronizacja w aplikacji */
  async tasks(listId, completedDays = 60) {
    const fetchAll = async (qs) => { const out = []; let page; do { const r = await call('GET', `/lists/${encodeURIComponent(listId)}/tasks?maxResults=100&${qs}` + (page ? '&pageToken=' + page : '')); out.push(...(r.items ?? [])); page = r.nextPageToken; } while (page); return out; };
    const open = await fetchAll('showCompleted=false');
    const q = 'showCompleted=true&showHidden=true' + (completedDays > 0 ? '&completedMin=' + encodeURIComponent(new Date(Date.now() - completedDays * 864e5).toISOString()) : '');
    const comp = await fetchAll(q);
    const seen = new Set(open.map((t) => t.id));
    return [...open, ...comp.filter((t) => !seen.has(t.id) && t.status === 'completed')];
  },
  insert: (listId, body) => call('POST', `/lists/${encodeURIComponent(listId)}/tasks`, body),
  patch: (listId, id, body) => call('PATCH', `/lists/${encodeURIComponent(listId)}/tasks/${encodeURIComponent(id)}`, body),
  remove: (listId, id) => call('DELETE', `/lists/${encodeURIComponent(listId)}/tasks/${encodeURIComponent(id)}`),
};
