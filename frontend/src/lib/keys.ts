// Storage keys, in one place and scoped by role.
//
// The practice and the client's portal share an origin, so a key spelled once is a key two people share:
// a client choosing English — or the cyberpunk skin, or a quiet screen — in their own portal changed the
// therapist's cabinet in the same browser, and neither of them could see why. Every key that holds a
// *person's* choice is asked for through here; `public/theme.js` repeats the same rule in plain JS
// because it has to run before any module does.
export const inPortal = typeof window !== 'undefined' && window.location.pathname.startsWith('/c/');

/** `lyra.thing` in the practice, `lyra.thing.portal` in a client's portal. */
export function roleKey(name: string): string {
  return inPortal ? `${name}.portal` : name;
}
