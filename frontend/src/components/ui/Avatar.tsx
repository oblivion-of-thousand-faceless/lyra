import { clsx } from 'clsx';
import { hue, initials } from '@/lib/format';

/**
 * An avatar with initials and a stable colour derived from the name. `ring` is the status ring,
 * like in stories: red for "needs attention", aqua for "something new", grey for "quiet".
 */
export function Avatar({ name, size = 'md', ring, className }:
  { name: string; size?: 'sm' | 'md' | 'lg' | 'xl'; ring?: 'attention' | 'new' | 'quiet'; className?: string }) {
  const s = size === 'sm' ? 'h-7 w-7 text-[11px]' : size === 'lg' ? 'h-14 w-14 text-xl' : size === 'xl' ? 'h-16 w-16 text-2xl' : 'h-9 w-9 text-sm';
  const h = hue(name);
  return (
    <div className={clsx('flex flex-none items-center justify-center rounded-full font-display font-bold select-none', s,
      ring === 'attention' ? 'ring-attention' : ring === 'new' ? 'ring-new' : ring === 'quiet' ? 'ring' : '', className)}
      style={{ background: `hsl(${h} 45% var(--avatar-fill, 88%))`, color: `hsl(${h} 45% var(--avatar-ink, 28%))` }} aria-hidden>
      {/* a nameless avatar used to be a middot in a circle, which reads as a rendering fault; an empty
          disc in the name's own hue reads as "we do not know this person's name yet", which is true */}
      {initials(name)}
    </div>
  );
}
