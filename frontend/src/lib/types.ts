// API types. Fields are snake_case, exactly as the backend returns them (no conversion: fewer places to go wrong).

export type Lang = 'uk' | 'en';
export type Channel = '' | 'mindly' | 'in_person' | 'skype' | 'other';
export type ClientStatus = 'active' | 'paused' | 'finished';
export type Risk = '' | 'low' | 'medium' | 'high';
export type Template = 'protocol' | 'soap' | 'dap' | 'birp';

export interface Me { id: number; email: string; name: string; lang: Lang; totp_enabled: boolean; recovery_codes_left: number; created_at?: string }

export interface ClientSummary {
  last_session_on: string | null; next_appointment_at: string | null; open_homework: number; sessions_count: number;
  last_measure: string | null; last_measure_score: number | null; last_measure_band: string | null; last_mood: number | null;
  pending_measures: number; unfiled_notes: number;
}
export interface Client {
  id: number; name: string; channel: Channel; status: ClientStatus; started_on: string | null; rate: string; frequency: string;
  note: string; archived_at: string | null; created_at: string; updated_at: string; tags: string[]; email: string; phone: string;
  risk_level: Risk; fee_default: number | null; currency: string;
  city: string; country_code: string; region_code: string | null; summary: ClientSummary | null;
 closed_at: string | null; closing_note: string; closing_plan: string;}
export type NoteKind = 'note' | 'memo';
export interface Note {
  id: number; client_uuid: string; client_id: number | null; session_id: number | null; text: string; kind: NoteKind; captured_at: string;
  attached_at: string | null; created_at: string; updated_at: string;
}
export interface PendingNote { client_uuid: string; text: string; captured_at: string; client_id: number | null; kind?: NoteKind;
  /** Why the server refused it last time. The capture stays in the queue either way: text a person
   *  wrote is never dropped because a request failed. */
  error?: string }
export interface Session {
  id: number; client_id: number; held_on: string; duration_min: number | null; raw_notes: string; template: Template;
  section_keys: string[]; protocol: Record<string, string> | null; protocol_generated: Record<string, string> | null;
  protocol_source: string; risk_level: Risk; risk_note: string; has_note: boolean; fee: number | null;
  paid_at: string | null; paid_amount: number | null; started_at: string | null; created_at: string; updated_at: string;
}
export interface SessionContext {
  previous: { id: number; held_on: string; template: Template; sections: Record<string, string>; raw_notes: string } | null;
  goals: { id: number; title: string }[];
  measures: { instrument: string; score: number; band: string; filled_at: string }[];
}
export interface Homework {
  id: number; client_id: number; session_id: number | null; text: string; due_on: string | null; done_at: string | null;
  done_by: string; reflection: string; reflected_at: string | null; created_at: string;
  /** therapist | client: whose word the task is. A client's own is theirs to change; the therapist reads it. */
  created_by?: 'therapist' | 'client';
}
/** The therapist's own to-do: a line on a day, not about anybody in particular. */
export interface TherapistTask { id: number; text: string; due_on: string | null; done_at: string | null; created_at: string }
export interface GoalUpdate { id: number; session_id: number | null; score: number; note: string; at: string; by: 'therapist' | 'client' }
export interface Goal {
  id: number; client_id: number; title: string; description: string; status: 'active' | 'achieved' | 'dropped'; target_on: string | null;
  closed_at: string | null; created_at: string; last_score: number | null; updates: GoalUpdate[]; visible_to_client: boolean; created_by: 'therapist' | 'client';
}
export interface Instrument {
  code: string; title: Record<Lang, string>; intro: Record<Lang, string>; items: Record<Lang, string>[];
  options: Record<Lang, string>[]; max_score: number; bands: { from: number; to: number; key: string }[];
}
export interface Measure {
  id: number; client_id: number; instrument: string; answers: number[] | null; score: number | null; band: string;
  risk_flag: boolean; filled_by: string; requested_at: string; filled_at: string | null;
}
export interface Checkin { id: number; mood: number; note: string; tags: string[]; at: string }
export interface Habit {
  id: number; client_id: number; title: string; icon: string; days_per_week: number; created_by: 'client' | 'therapist';
  /** The run that prescribes it, when a method does: it lives on that method's screen and nowhere else. */
  method_run_id: number | null;
  archived_at: string | null; created_at: string; checks: string[]; week_done: number; week_target: number;
  rate30: number; total: number; done_today: boolean;
}
export type JournalKind = 'journal' | 'thought' | 'gratitude';
export interface JournalEntry {
  id: number; client_id: number; kind: JournalKind; text: string; mood: number | null; tags: string[];
  fields: Record<string, string | number> | null; private_entry: boolean; at: string;
}
export const SAFETY_SECTIONS = ['warning_signs', 'coping', 'people', 'places', 'professionals', 'environment', 'reasons'] as const;
export interface SafetyPlan { client_id: number; sections: Record<string, string>; updated_at: string | null; filled: boolean }
export interface Doc { id: number; client_id: number; filename: string; mime: string; size: number; shared_with_client: boolean; uploaded_at: string }
export interface Payment { id: number; client_id: number; session_id: number | null; amount: number; currency: string; method: string; paid_on: string; note: string }
export interface BillingSummary {
  /** `received` and `outstanding` are in `currency` — the practice's own. A practice that sees people
   *  in two currencies finds the rest in `by_currency`; a single figure over both is not money. */
  month: string; currency: string; received: number; payments_count: number; outstanding: number;
  by_currency: { currency: string; received: number; outstanding: number }[];
  unpaid_sessions: { session_id: number; client_id: number; client_name: string; currency: string; held_on: string; fee: number }[];
  by_client: { client_id: number; client_name: string; currency: string; amount: number }[]; payments: Payment[];
}
export interface Appointment {
  id: number; client_id: number; client_name: string; session_id: number | null; starts_at: string; ends_at: string;
  status: 'planned' | 'held' | 'cancelled' | 'no_show'; kind: '' | 'online' | 'in_person'; location: string; note: string;
  series_id: number | null; reminder_sent_at: string | null;
}
export interface Access { id: number; client_id: number; expires_at: string; revoked_at: string | null; last_used_at: string | null; created_at: string }
export interface Consent { id: number; client_id: number; kind: 'notes' | 'recording'; note: string; granted_at: string; revoked_at: string | null }
export interface Intake { client_id: number; request: string; expectations: string; context: string; risks: string; attention: string; updated_at: string | null }
export interface AuditRow { id: number; action: string; ip: string; at: string }
export interface Settings {
  default_session_min: number; default_fee: number; currency: string; default_template: Template; work_start: string; work_end: string;
  work_days: number[]; reminder_hours: number; retention_months: number;
  /** a mode or a skin — the client and the therapist choose from the same list */
  theme: string;
  portal_display_name: string;
  ai_enabled: boolean; timezone: string;
  attention_score_delta: number; attention_low_mood_count: number; attention_low_mood_max: number;
  attention_low_mood_days: number; attention_no_session_days: number; attention_quiet_days: number;
  attention_quiet_enabled: boolean;
  /** Whether the client may move a meeting themselves, and how long before it the door closes. */
  portal_self_change: boolean;
  portal_change_window_hours: number; attention_events_enabled: boolean;
}
export interface Reason { code: string; detail: string; hint: string }
export interface ClientPrepData {
  client_id: number; name: string; flag: boolean; has_new: boolean; session_today: boolean;
  next_appointment_at: string | null; reasons: Reason[];
  since_last_session: {
    homework: { id: number; text: string; reflection: string }[];
    journal: JournalEntry[];
    checkins: { count: number; avg: number; last_mood: number | null };
    habits_rate: number;
  };
  before_session: {
    last_plan: { session_id: number; held_on: string; text: string } | null;
    homework_overdue: { id: number; text: string; due_on: string }[];
    memos: { id: number; text: string; captured_at: string }[];
    measures: { instrument: string; score: number; band: string; filled_at: string }[];
  };
}
export interface NewsRow {
  id: number; title: string; summary_uk: string; summary_en: string;
  url: string; source: string; published_at: string;
}
export interface Feed { news: NewsRow[]; clients: ClientPrepData[] }
export interface NextAppointment {
  appointment_id: number; client_id: number; starts_at: string; kind: '' | 'online' | 'in_person';
  session_id: number | null; note_status: NoteStatus; prep: ClientPrepData | null;
}
/** none — no session yet; empty — there is one, but nothing written down; written — there is text */
export type NoteStatus = 'none' | 'empty' | 'written';
export interface SessionWithoutNote { session_id: number; client_id: number; client_name: string; held_on: string; age_days: number }
export interface SessionRequest {
  id: number; appointment_id: number; client_id: number; client_name: string;
  kind: 'reschedule' | 'cancel'; proposed_at: string | null; seen_starts_at: string; note: string;
}

export interface SessionChange {
  id: number; client_id: number; client_name: string;
  kind: 'reschedule' | 'cancel'; was: string; now: string | null; at: string;
}

export interface SessionPackage {
  id: number; total: number; used: number; left: number; note: string;
  expires_on: string | null; payment_id: number | null; created_at: string;
}

export interface Today {
  date: string;
  appointments: { appointment: Appointment; note_status: NoteStatus; paid: boolean | null }[];
  next_appointment: NextAppointment | null;
  notes_missing: { items: SessionWithoutNote[]; total: number };
  unfiled: Note[]; unfiled_count: number; active_clients: number; unread_messages: number;
  /** What clients have asked about the schedule and nobody has answered yet. */
  session_requests: SessionRequest[];
  /** What the policy already answered for them, until they have looked. */
  session_changes: SessionChange[];
  session_changes_total: number;
}
export interface MethodStep { day: number; kind: 'homework' | 'journal'; title: string; text: string }
export interface MethodHabit { title: string; icon: string; days_per_week: number }
export interface MethodOut { id: number; code: string; kind: 'marathon' | 'exercise' | 'protocol'; title: string; summary: string; days: number; price_cents: number; currency: string; author: string; access: 'none' | 'requested' | 'granted'; runs: number; mine: boolean; copied_from: number | null; app_code: string; app_name: string; steps: MethodStep[]; habits: MethodHabit[] }
export interface MethodRun { id: number; client_id: number; method_id: number; method_title: string; kind: string; started_on: string; status: 'active' | 'paused' | 'done'; day: number; days: number; steps_done: number; steps_total: number; finished_on: string | null }
/** Which rights are on. The keys are the app's own — LYRA holds no list of them. */
export type AppCapabilities = Record<string, boolean>;
/** A piece of the app's own text, in both of the product's languages. */
export type AppText = { uk: string; en: string };
/** One field of the form an app asks a therapist to fill in before handing it to a client. */
export interface AppSetupField {
  key: string; type: 'text' | 'toggle' | 'number' | 'weekday';
  label: AppText; hint?: AppText; placeholder?: AppText; none?: AppText;
  default?: string | number | boolean | null; min?: number; max?: number; nullable?: boolean;
  /** The toggle this field depends on: hidden, and not sent, while that one is off. */
  when?: string;
}
/**
 * What an app says about itself (`GET /api/manifest` on the app, cached by LYRA). Everything the
 * cabinet draws about an app comes from here, so a second app needs no change on this side.
 */
export interface AppManifest {
  version: number; id: string;
  capabilities?: { key: string; default: boolean; label: AppText; hint?: AppText }[];
  setup?: AppSetupField[];
  accepts?: string[];
  prescriptions?: { key: string; label: AppText }[];
  preview?: boolean;
}
export interface AppProgress {
  status?: 'active' | 'grace' | 'locked' | 'personal';
  capabilities?: AppCapabilities;
  /** capability -> the day it was switched back on; what the client had before waits behind it */
  fresh_from?: Record<string, string>;
  days_left?: number | null;
  program?: { name: string; day: number; length: number; attempt?: number; complete_days?: number; missed_days?: number; adherence: number } | null;
  goals?: { active: number; achieved: number };
  days_logged?: number; metrics_logged?: number; last_day_on?: string | null;
  /** The same state as a row of facts, in the app's own words: what a host draws without knowing the app. */
  facts?: { key: string; label: AppText; value: string }[];
}
export interface AppOut {
  code: string; name: string; summary: string; ready: boolean; connected: boolean;
  link_id: number | null; url: string; connected_at: string | null; revoked_at: string | null;
  reopenable: boolean; progress: AppProgress | null;
  manifest?: AppManifest | null;
}
export interface Message { id: number; client_id: number; sender: 'therapist' | 'client'; body: string; sent_at: string; read_at: string | null }
export interface InboxRow { client_id: number; client_name: string; last: Message | null; unread: number }
export interface SearchHit { type: 'client' | 'note' | 'session' | 'homework' | 'method'; id: number; client_id: number | null; client_name: string; title: string; snippet: string; date: string | null }
