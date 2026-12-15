// The server speaks one language and the therapist reads another: `timezone: unknown zone` is not a
// sentence to put in front of somebody. See `human` in api.ts.
import { describe, expect, it } from 'vitest';
import { ApiError } from './api';
import { detectLang, translate } from './i18n';

describe('a rejected value is explained in the reader\'s language', () => {
  const message = async (status: number, detail: string) => {
    const original = globalThis.fetch;
    globalThis.fetch = (async () => new Response(JSON.stringify({ detail }), { status })) as typeof fetch;
    try {
      const { api } = await import('./api');
      await api.settings();
      return '';
    } catch (e) {
      return (e as ApiError).message;
    } finally {
      globalThis.fetch = original;
    }
  };

  it('names the field and the reason, in whichever language is being read', async () => {
    const lang = detectLang();
    expect(await message(422, 'timezone: unknown zone'))
      .toBe(`${translate(lang, 'error.field.timezone')}: ${translate(lang, 'error.reason.unknown_zone')}`);
    // and that is a real sentence in both, not the column name the server used
    expect(translate('uk', 'error.field.timezone')).toBe('Часовий пояс');
    expect(translate('uk', 'error.reason.unknown_zone')).toBe('невідома зона');
  });

  it('hands back anything it does not recognise, rather than swallowing it', async () => {
    expect(await message(422, 'that hour is taken')).toBe('that hour is taken');
  });

  it('never borrows a label from another namespace', async () => {
    // `title: must not be blank` used to be looked up as `settings.title` — a key that exists and says
    // «Налаштування», so saving a goal with no title told the therapist about their settings
    const lang = detectLang();
    expect(await message(422, 'title: must not be blank'))
      .toBe(`${translate(lang, 'error.field.title')}: ${translate(lang, 'error.reason.must_not_be_blank')}`);
    expect(translate('uk', 'error.field.title')).toBe('Назва');
  });

  it('keeps a whole line rather than half-translating it', async () => {
    expect(await message(422, 'title: something we have no word for')).toBe('title: something we have no word for');
  });
});
