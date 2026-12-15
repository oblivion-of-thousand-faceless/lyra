// A count that arrives as a string picks no plural form, and every form is printed at once.
import { describe, expect, it } from 'vitest';
import { reasonParts } from './i18n';
import { translate } from './i18n';

const t = (k: string, v?: Record<string, string | number>) => translate('uk', k, v);

describe('reasonParts', () => {
  it('picks one plural form for a low-mood run, whatever the threshold', () => {
    for (const [n, word] of [[1, 'низький настрій'], [3, 'низькі настрої'], [5, 'низьких настроїв']] as const) {
      const { label } = reasonParts(t, 'mood_low', `${n}|2,2,2`);
      expect(label).toContain(word);
      expect(label).not.toContain('|');
    }
  });

  it('does the same for days without a session', () => {
    expect(reasonParts(t, 'no_session', '30|').label).not.toContain('|');
  });
});
