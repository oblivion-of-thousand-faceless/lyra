// Measures in words: "Anxiety · GAD-7 · 4 · mild", not "GAD7 4". A measure code on its own
// tells nothing to someone who does not look at it every day.
type Row = { instrument: string; score: number | null; band: string; filled_at: string };

const CODES: Record<string, string> = { phq9: 'PHQ-9', gad7: 'GAD-7', wellbeing: '0–10' };

/** The latest entry for each measure — the list arrives newest first. */
export function latestPerInstrument<T extends Row>(rows: T[]): T[] {
  const seen = new Set<string>();
  return rows.filter((m) => (seen.has(m.instrument) ? false : (seen.add(m.instrument), true)));
}

export function measureLabel(t: (k: string) => string, m: Row): string {
  const name = t(`measure.name.${m.instrument}`);
  const code = CODES[m.instrument];
  const band = m.band ? t(`measure.band.${m.band}`) : '';
  return [name.startsWith('measure.') ? (code ?? m.instrument) : name, code && !name.startsWith('measure.') ? code : '', m.score ?? '—', band]
    .filter((x) => x !== '' && x !== undefined).join(' · ');
}
