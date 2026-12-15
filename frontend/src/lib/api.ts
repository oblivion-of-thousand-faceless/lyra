// The single point of contact with the backend. No component calls fetch on its own.
// Authentication is a session cookie (HttpOnly); CSRF is the XSRF-TOKEN cookie → the X-XSRF-TOKEN header.
import { detectLang, translate } from './i18n';
import type * as T from './types';

/**
 * The server answers in one language and the therapist reads another.
 *
 * A rejected time zone arrived on screen as `timezone: unknown zone` — English, prefixed with a column
 * name, in a Ukrainian interface. Validation messages are `field` or `field: reason`, and both halves
 * are already words this product knows: the field is a label on the form, and the reasons are a short
 * closed list. Anything that does not match is shown as it came, which is better than swallowing it.
 */
function human(detail: string): string {
  const m = /^([a-z_]+)(?::\s*(.+))?$/.exec(detail.trim());
  if (!m) return detail;
  const lang = detectLang();
  // Its own namespace, not `settings.*`. Looking a field up there hit keys that exist and mean something
  // else: `title: must not be blank` from a goal became «Налаштування: must not be blank», and `name:`
  // became «Імʼя:» by luck rather than by intent. A field is named here or it is not named at all.
  const label = translate(lang, `error.field.${m[1]}`);
  if (label === `error.field.${m[1]}`) return detail;
  if (!m[2]) return `${label}: ${translate(lang, 'error.reason.invalid')}`;
  const key = `error.reason.${m[2].toLowerCase().replace(/[^a-z]+/g, '_').replace(/^_|_$/g, '')}`;
  const reason = translate(lang, key);
  // half a translated sentence is worse than none: an unknown reason keeps the whole line as it came
  return reason === key ? detail : `${label}: ${reason}`;
}

export class ApiError extends Error {
  status: number;
  constructor(status: number, detail: string) {
    super(detail || `HTTP ${status}`);
    this.status = status;
  }
}

function cookie(name: string): string {
  const m = document.cookie.match(new RegExp(`(?:^|; )${name}=([^;]*)`));
  return m ? decodeURIComponent(m[1]) : '';
}

let csrfReady: Promise<unknown> | null = null;
async function ensureCsrf() {
  if (cookie('XSRF-TOKEN')) return;
  csrfReady = csrfReady || fetch('/api/auth/csrf', { credentials: 'same-origin' }).catch(() => undefined).finally(() => { csrfReady = null; });
  await csrfReady;
}

const unauthorizedListeners = new Set<() => void>();
export function onUnauthorized(fn: () => void) {
  unauthorizedListeners.add(fn);
  return () => { unauthorizedListeners.delete(fn); };
}

async function request<R>(method: string, path: string, body?: unknown, raw?: FormData): Promise<R> {
  const headers: Record<string, string> = {};
  if (method !== 'GET') {
    await ensureCsrf();
    headers['X-XSRF-TOKEN'] = cookie('XSRF-TOKEN');
  }
  const opts: RequestInit = { method, headers, credentials: 'same-origin' };
  if (raw) opts.body = raw;
  else if (body !== undefined) { headers['Content-Type'] = 'application/json'; opts.body = JSON.stringify(body); }
  let res: Response;
  try {
    res = await fetch(path, opts);
  } catch {
    throw new ApiError(0, 'offline');   // no network — a separate status, so the offline queue can tell it apart
  }
  if (res.status === 401 && !path.startsWith('/api/auth/')) unauthorizedListeners.forEach((fn) => fn());
  if (!res.ok) {
    let detail = '';
    try { detail = (await res.json()).detail; } catch { /* body is not JSON */ }
    throw new ApiError(res.status, human(typeof detail === 'string' ? detail : JSON.stringify(detail)));
  }
  if (res.status === 204) return null as R;
  return res.json() as Promise<R>;
}

const qs = (o: Record<string, string | number | boolean | null | undefined>) => {
  const p = new URLSearchParams();
  Object.entries(o).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '') p.set(k, String(v)); });
  const s = p.toString();
  return s ? `?${s}` : '';
};

export const api = {
  // auth
  me: () => request<T.Me>('GET', '/api/auth/me'),
  login: (email: string, password: string) => request<T.Me & { totp_required?: boolean }>('POST', '/api/auth/login', { email, password }),
  totpVerify: (code: string) => request<T.Me>('POST', '/api/auth/totp/verify', { code }),
  register: (p: { email: string; password: string; name: string; lang: string }) => request<T.Me>('POST', '/api/auth/register', p),
  logout: () => request<null>('POST', '/api/auth/logout'),
  patchMe: (p: Partial<Pick<T.Me, 'name' | 'lang'>>) => request<T.Me>('PATCH', '/api/auth/me', p),
  changePassword: (current: string, password: string) => request<null>('POST', '/api/auth/password', { current, password }),
  totpSetup: () => request<{ secret: string; uri: string }>('POST', '/api/auth/totp/setup'),
  /** Enabling hands the recovery codes over once — nothing can read them back afterwards. */
  totpEnable: (code: string) => request<T.Me & { recovery_codes: string[] }>('POST', '/api/auth/totp/enable', { code }),
  newRecoveryCodes: (code: string) => request<{ recovery_codes: string[] }>('POST', '/api/auth/totp/recovery', { code }),
  totpDisable: (code: string) => request<T.Me>('POST', '/api/auth/totp/disable', { code }),
  forgot: (email: string) => request<null>('POST', '/api/auth/forgot', { email }),
  reset: (token: string, password: string) => request<null>('POST', '/api/auth/reset', { token, password }),

  today: () => request<T.Today>('GET', '/api/today'),
  feed: () => request<T.Feed>('GET', '/api/feed'),
  tasks: () => request<T.TherapistTask[]>('GET', '/api/tasks'),
  myApp: (code: string) => request<{ allowed: boolean; url: string }>('GET', `/api/apps/${code}/mine`),
  openMyApp: (code: string) => request<{ allowed: boolean; url: string }>('POST', `/api/apps/${code}/mine`),
  addTask: (p: { text: string; due_on: string | null }) => request<T.TherapistTask>('POST', '/api/tasks', p),
  editTask: (id: number, p: { text?: string; due_on: string | null }) => request<T.TherapistTask>('PATCH', `/api/tasks/${id}`, p),
  toggleTask: (id: number) => request<T.TherapistTask>('POST', `/api/tasks/${id}/toggle`),
  deleteTask: (id: number) => request<void>('DELETE', `/api/tasks/${id}`),
  prep: (id: number) => request<T.ClientPrepData>('GET', `/api/clients/${id}/prep`),
  search: (q: string) => request<T.SearchHit[]>('GET', `/api/search${qs({ q })}`),
  // the sample practice is written in the language the cabinet is shown in
  demoSeed: (lang: T.Lang) => request<{ clients: number }>('POST', `/api/demo/seed?lang=${lang}`),

  clients: (p: { q?: string; archived?: boolean; status?: string; tag?: string; summary?: boolean } = {}) => request<T.Client[]>('GET', `/api/clients${qs(p)}`),
  clientTags: () => request<string[]>('GET', '/api/clients/tags'),
  client: (id: number | string) => request<T.Client>('GET', `/api/clients/${id}`),
  createClient: (p: Partial<T.Client>) => request<T.Client>('POST', '/api/clients', p),
  patchClient: (id: number, p: Record<string, unknown>) => request<T.Client>('PATCH', `/api/clients/${id}`, p),
  closeClient: (id: number, p: { note: string; plan: string }) => request<T.Client>('POST', `/api/clients/${id}/close`, p),
  reopenClient: (id: number) => request<T.Client>('POST', `/api/clients/${id}/reopen`),
  archiveClient: (id: number, archive: boolean) => request<T.Client>('POST', `/api/clients/${id}/${archive ? 'archive' : 'unarchive'}`),
  deleteClient: (id: number) => request<null>('DELETE', `/api/clients/${id}`),
  exportUrl: (id: number) => `/api/clients/${id}/export`,

  notes: (p: { unattached?: boolean; client_id?: number; q?: string; kind?: T.NoteKind } = {}) => request<T.Note[]>('GET', `/api/notes${qs(p)}`),
  createNote: (p: T.PendingNote) => request<T.Note>('POST', '/api/notes', p),
  createNotesBatch: (items: T.PendingNote[]) => request<{ client_uuid: string; note: T.Note | null; error: string | null }[]>('POST', '/api/notes/batch', items),
  patchNote: (id: number, text: string) => request<T.Note>('PATCH', `/api/notes/${id}`, { text }),
  attachNote: (id: number, client_id: number | null, session_id: number | null = null) => request<T.Note>('POST', `/api/notes/${id}/attach`, { client_id, session_id }),
  deleteNote: (id: number) => request<null>('DELETE', `/api/notes/${id}`),

  sessions: (clientId: number) => request<T.Session[]>('GET', `/api/clients/${clientId}/sessions`),
  createSession: (clientId: number, p: Record<string, unknown> = {}) => request<T.Session>('POST', `/api/clients/${clientId}/sessions`, p),
  session: (id: number | string) => request<T.Session>('GET', `/api/sessions/${id}`),
  sessionContext: (id: number | string) => request<T.SessionContext>('GET', `/api/sessions/${id}/context`),
  patchSession: (id: number, p: Record<string, unknown>) => request<T.Session>('PATCH', `/api/sessions/${id}`, p),
  generateProtocol: (id: number, overwrite = false) => request<{ session: T.Session; source: string; reason: string }>('POST', `/api/sessions/${id}/protocol/generate?overwrite=${overwrite}`),
  deleteSession: (id: number) => request<null>('DELETE', `/api/sessions/${id}`),

  homework: (clientId: number) => request<T.Homework[]>('GET', `/api/clients/${clientId}/homework`),
  createHomework: (clientId: number, p: { text: string; due_on?: string | null; session_id?: number | null }) => request<T.Homework>('POST', `/api/clients/${clientId}/homework`, p),
  homeworkFromDraft: (sessionId: number) => request<T.Homework[]>('POST', `/api/sessions/${sessionId}/homework/from-draft`),
  patchHomework: (id: number, p: Record<string, unknown>) => request<T.Homework>('PATCH', `/api/homework/${id}`, p),
  toggleHomework: (id: number) => request<T.Homework>('POST', `/api/homework/${id}/toggle`),
  deleteHomework: (id: number) => request<null>('DELETE', `/api/homework/${id}`),

  goals: (clientId: number) => request<T.Goal[]>('GET', `/api/clients/${clientId}/goals`),
  createGoal: (clientId: number, p: { title: string; description?: string; target_on?: string | null; visible_to_client?: boolean }) => request<T.Goal>('POST', `/api/clients/${clientId}/goals`, p),
  patchGoal: (id: number, p: Record<string, unknown>) => request<T.Goal>('PATCH', `/api/goals/${id}`, p),
  goalUpdate: (id: number, p: { score: number; note?: string; session_id?: number | null }) => request<T.Goal>('POST', `/api/goals/${id}/updates`, p),
  deleteGoal: (id: number) => request<null>('DELETE', `/api/goals/${id}`),

  instruments: () => request<T.Instrument[]>('GET', '/api/instruments'),
  measures: (clientId: number) => request<T.Measure[]>('GET', `/api/clients/${clientId}/measures`),
  createMeasure: (clientId: number, instrument: string, answers?: number[]) => request<T.Measure>('POST', `/api/clients/${clientId}/measures`, { instrument, answers: answers ?? null }),
  deleteMeasure: (id: number) => request<null>('DELETE', `/api/measures/${id}`),
  checkins: (clientId: number, days = 90) => request<T.Checkin[]>('GET', `/api/clients/${clientId}/checkins?days=${days}`),
  habits: (clientId: number, archived = false) => request<T.Habit[]>('GET', `/api/clients/${clientId}/habits${archived ? '?archived=true' : ''}`),
  createHabit: (clientId: number, p: { title: string; icon?: string; days_per_week?: number }) => request<T.Habit>('POST', `/api/clients/${clientId}/habits`, p),
  patchHabit: (id: number, p: Record<string, unknown>) => request<T.Habit>('PATCH', `/api/habits/${id}`, p),
  deleteHabit: (id: number) => request<null>('DELETE', `/api/habits/${id}`),
  journal: (clientId: number) => request<T.JournalEntry[]>('GET', `/api/clients/${clientId}/journal`),
  safetyPlan: (clientId: number) => request<T.SafetyPlan>('GET', `/api/clients/${clientId}/safety-plan`),
  saveSafetyPlan: (clientId: number, sections: Record<string, string>) => request<T.SafetyPlan>('PUT', `/api/clients/${clientId}/safety-plan`, sections),

  documents: (clientId: number) => request<T.Doc[]>('GET', `/api/clients/${clientId}/documents`),
  uploadDocument: (clientId: number, file: File, shared: boolean) => {
    const fd = new FormData();
    fd.append('file', file);
    fd.append('shared', String(shared));
    return request<T.Doc>('POST', `/api/clients/${clientId}/documents`, undefined, fd);
  },
  patchDocument: (id: number, p: Record<string, unknown>) => request<T.Doc>('PATCH', `/api/documents/${id}`, p),
  deleteDocument: (id: number) => request<null>('DELETE', `/api/documents/${id}`),
  documentUrl: (id: number) => `/api/documents/${id}/download`,

  payments: (clientId: number) => request<T.Payment[]>('GET', `/api/clients/${clientId}/payments`),
  createPayment: (clientId: number, p: Record<string, unknown>) => request<T.Payment>('POST', `/api/clients/${clientId}/payments`, p),
  deletePayment: (id: number) => request<null>('DELETE', `/api/payments/${id}`),
  billingSummary: (month?: string) => request<T.BillingSummary>('GET', `/api/billing/summary${qs({ month })}`),

  appointments: (from: string, to: string, client_id?: number) => request<T.Appointment[]>('GET', `/api/appointments${qs({ from, to, client_id })}`),
  createAppointment: (p: Record<string, unknown>) => request<T.Appointment[]>('POST', '/api/appointments', p),
  patchAppointment: (id: number, p: Record<string, unknown>) => request<T.Appointment>('PATCH', `/api/appointments/${id}`, p),
  appointmentToSession: (id: number) => request<{ session_id: number; appointment_id: number }>('POST', `/api/appointments/${id}/session`),
  deleteAppointment: (id: number, scope: 'one' | 'series' = 'one') => request<null>('DELETE', `/api/appointments/${id}?scope=${scope}`),
  /** A client asked for a different time; accepting applies it to the calendar, declining does not. */
  decideRequest: (id: number, how: 'accept' | 'decline') =>
    request<{ id: number; status: string }>('POST', `/api/appointments/requests/${id}/${how}`),
  /** Only the rows the screen actually showed: a capped list must not bury what it did not show. */
  changesSeen: (ids: number[]) => request<null>('POST', '/api/appointments/changes/seen', { ids }),
  sessionPackages: (clientId: number) => request<T.SessionPackage[]>('GET', `/api/clients/${clientId}/packages`),
  createPackage: (clientId: number, p: Record<string, unknown>) => request<T.SessionPackage>('POST', `/api/clients/${clientId}/packages`, p),
  deletePackage: (id: number) => request<null>('DELETE', `/api/packages/${id}`),
  attachPackage: (appointmentId: number, packageId: number | null) =>
    request<{ appointment_id: number }>('POST', `/api/appointments/${appointmentId}/package`, { package_id: packageId }),

  accessList: (clientId: number) => request<T.Access[]>('GET', `/api/clients/${clientId}/access`),
  createAccess: (clientId: number, ttl_days: number | null = null) => request<{ access: T.Access; url: string; retired: number }>('POST', `/api/clients/${clientId}/access`, { ttl_days }),
  revokeAccess: (id: number) => request<T.Access>('POST', `/api/access/${id}/revoke`),
  consents: (clientId: number) => request<T.Consent[]>('GET', `/api/clients/${clientId}/consents`),
  grantConsent: (clientId: number, kind: string, note = '') => request<T.Consent>('POST', `/api/clients/${clientId}/consents`, { kind, note }),
  revokeConsent: (id: number) => request<T.Consent>('POST', `/api/consents/${id}/revoke`),
  intake: (clientId: number) => request<T.Intake>('GET', `/api/clients/${clientId}/intake`),
  saveIntake: (clientId: number, p: Partial<T.Intake>) => request<T.Intake>('PUT', `/api/clients/${clientId}/intake`, p),
  audit: (clientId: number) => request<T.AuditRow[]>('GET', `/api/clients/${clientId}/audit`),

  settings: () => request<T.Settings>('GET', '/api/settings'),
  saveSettings: (p: Partial<T.Settings>) => request<T.Settings>('PUT', '/api/settings', p),
  accountExportUrl: () => '/api/account/export',
  deleteAccount: (password: string) => request<null>('DELETE', '/api/account', { password }),
  // methods
  methods: () => request<T.MethodOut[]>('GET', '/api/methods'),
  method: (id: number) => request<T.MethodOut>('GET', `/api/methods/${id}`),
  requestMethod: (id: number) => request<T.MethodOut>('POST', `/api/methods/${id}/request`),
  createMethod: (p: Record<string, unknown>) => request<T.MethodOut>('POST', '/api/methods', p),
  patchMethod: (id: number, p: Record<string, unknown>) => request<T.MethodOut>('PATCH', `/api/methods/${id}`, p),
  deleteMethod: (id: number) => request<null>('DELETE', `/api/methods/${id}`),
  copyMethod: (id: number) => request<T.MethodOut>('POST', `/api/methods/${id}/copy`),
  clientMethods: (clientId: number) => request<T.MethodRun[]>('GET', `/api/clients/${clientId}/methods`),
  startMethod: (clientId: number, method_id: number, started_on?: string) => request<T.MethodRun>('POST', `/api/clients/${clientId}/methods`, { method_id, started_on }),
  patchMethodRun: (id: number, p: { status: string }) => request<T.MethodRun>('PATCH', `/api/method-runs/${id}`, p),
  deleteMethodRun: (id: number) => request<null>('DELETE', `/api/method-runs/${id}`),
  // external apps
  clientApps: (clientId: number, refresh = false) => request<T.AppOut[]>('GET', `/api/clients/${clientId}/apps${refresh ? '?refresh=true' : ''}`),
  connectApp: (clientId: number, app_code: string, p?: { capabilities?: Record<string, boolean>; setup?: Record<string, unknown> }) =>
    request<T.AppOut[]>('POST', `/api/clients/${clientId}/apps`, { app_code, ...p }),
  appCapabilities: (linkId: number, capabilities: Record<string, boolean>) => request<T.AppOut[]>('PATCH', `/api/client-apps/${linkId}/capabilities`, capabilities),
  restoreAppCapability: (linkId: number, name: string) => request<T.AppOut[]>('POST', `/api/client-apps/${linkId}/capabilities/${name}/restore`),
  revokeApp: (linkId: number) => request<null>('DELETE', `/api/client-apps/${linkId}`),
  /** Opens a throwaway space with a lived-in past in it, so the therapist can look before they give. */
  openAppPreview: (code: string) => request<{ ready: boolean }>('POST', `/api/apps/${code}/preview`),
  closeAppPreview: (code: string) => request<null>('DELETE', `/api/apps/${code}/preview`),
  /** The areas inside the app a goal can go into — its own vocabulary, not ours. */
  appAreas: (linkId: number) => request<{ key: string; name: string }[]>('GET', `/api/client-apps/${linkId}/areas`),
  addAppGoal: (linkId: number, body: { title: string; area?: string; priority?: number }) =>
    request<{ id: number; title: string }>('POST', `/api/client-apps/${linkId}/goals`, body),
  // messages
  inbox: () => request<T.InboxRow[]>('GET', '/api/messages'),
  messages: (clientId: number, after?: number) => request<T.Message[]>('GET', `/api/clients/${clientId}/messages${after ? `?after=${after}` : ''}`),
  sendMessage: (clientId: number, body: string) => request<T.Message>('POST', `/api/clients/${clientId}/messages`, { body }),
};
