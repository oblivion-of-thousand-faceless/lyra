// The portal's living ground: mounted once behind the shell, re-made when the skin changes.
import { useEffect, useRef, useState } from 'react';
import { resolveMode, useTheme, type Theme } from '../../lib/theme';
import { useQuiet } from '../../lib/quiet';
import { runAmbient, type SceneMaker } from './engine';
import { aurora, cyber, forest, night, paws, season } from './scenes';

const SCENES: Partial<Record<Theme, SceneMaker>> = { night, cyber, forest, paws, season };

type Handle = ReturnType<typeof runAmbient>;
let current: Handle | null = null;

/** Something good just happened here — a check-in, a saved entry. The scene answers. */
export function ambientBurst(el: Element | null) {
  if (!current || !el) return;
  const r = el.getBoundingClientRect();
  current.burst(r.left + r.width / 2, r.top + r.height / 2);
}

/** The skin's emblem was pressed: whatever this world does when somebody asks it to. */
export function ambientPlay() { current?.play(); }

export function Ambient({ lights, seed }: { lights: number; seed: number }) {
  const host = useRef<HTMLDivElement>(null);
  const theme = useTheme();
  const quiet = useQuiet();
  const count = useRef(lights);
  count.current = lights;
  // light and dark are one scene in two grounds, so the *resolved* mode is part of the key
  // …and under «system» that mode follows the OS, which can change while the page is open: the tokens
  // flip at once, and the scene stayed the daytime one over a dark ground until something re-rendered
  const [, setScheme] = useState(0);
  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const flip = () => setScheme((n) => n + 1);
    mq.addEventListener('change', flip);
    return () => mq.removeEventListener('change', flip);
  }, []);
  const mode = resolveMode(theme);

  useEffect(() => {
    if (!host.current) return;
    const handle = runAmbient(host.current, SCENES[theme] ?? aurora, { quiet, lights: count.current, seed });
    current = handle;
    document.documentElement.setAttribute('data-ambient', '');
    return () => {
      handle.destroy();
      if (current === handle) { current = null; document.documentElement.removeAttribute('data-ambient'); }
    };
  }, [theme, mode, quiet, seed]);

  // a new light arrives without rebuilding the sky it arrives in
  useEffect(() => { current?.setLights(lights); }, [lights]);

  // beneath the shell, above the body's own ground: the shell is not positioned, so anything at zero
  // or above would be painted over it
  return <div ref={host} aria-hidden className="pointer-events-none fixed inset-0 z-[-1] [contain:strict]" />;
}
