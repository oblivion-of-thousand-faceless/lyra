import { clsx } from 'clsx';
import { Children, cloneElement, isValidElement, useEffect, useId, useRef, type ComponentProps, type ReactNode } from 'react';

const base = 'w-full rounded-field border border-line-strong bg-panel px-3 py-2 text-[15px] outline-none transition-shadow focus:border-primary focus:ring-4 focus:ring-primary-soft placeholder:text-text-3 disabled:opacity-60';

export function Input({ className, ...rest }: ComponentProps<'input'>) {
  return <input {...rest} className={clsx(base, 'h-10', className)} />;
}
export function Textarea({ className, ...rest }: ComponentProps<'textarea'>) {
  return <textarea {...rest} className={clsx(base, 'min-h-[80px] leading-relaxed', className)} />;
}
export function Select({ className, children, ...rest }: ComponentProps<'select'>) {
  return <select {...rest} className={clsx(base, 'h-10 appearance-none pr-8 bg-[length:16px] bg-[right_10px_center] bg-no-repeat', className)}
    style={{ backgroundImage: "url(\"data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='16' height='16' viewBox='0 0 24 24' fill='none' stroke='%238890a0' stroke-width='2'><path d='m6 9 6 6 6-6'/></svg>\")" }}>
    {children}
  </select>;
}
export function Label({ children, hint, className, htmlFor }: { children: ReactNode; hint?: ReactNode; className?: string; htmlFor?: string }) {
  return <label htmlFor={htmlFor} className={clsx('label block text-xs font-semibold text-text-2 mb-1', className)}>{children}{hint && <span className="ml-2 font-normal text-text-3">{hint}</span>}</label>;
}

/**
 * A label plus a field. A single child gets an id and the label an htmlFor: that way the field
 * is announced by screen readers and found by tests by name, and clicking the label focuses it.
 */
export function Field({ label, children, hint, className }: { label: ReactNode; children: ReactNode; hint?: ReactNode; className?: string }) {
  const id = useId();
  const kids = Children.toArray(children);
  const single = kids.length === 1 && isValidElement<{ id?: string }>(kids[0]) && (kids[0].type === Input || kids[0].type === Textarea || kids[0].type === Select);
  const content = single ? cloneElement(kids[0] as React.ReactElement<{ id?: string }>, { id: (kids[0] as React.ReactElement<{ id?: string }>).props.id ?? id }) : children;
  return <div className={clsx('grid gap-1', className)}><Label hint={hint} htmlFor={single ? ((kids[0] as React.ReactElement<{ id?: string }>).props.id ?? id) : undefined}>{label}</Label>{content}</div>;
}

/**
 * A document field: no border, grows with the text, highlighted only while the caret is in it.
 * This is how writing works in Apple Notes and Notion — text, not a form cell.
 */
export function GrowingTextarea({ className, value, minRows = 2, ...rest }: ComponentProps<'textarea'> & { minRows?: number }) {
  const ref = useRef<HTMLTextAreaElement>(null);
  useEffect(() => {
    const el = ref.current; if (!el) return;
    el.style.height = '0px';
    el.style.height = `${Math.max(el.scrollHeight, minRows * 26)}px`;
  }, [value, minRows]);
  return <textarea ref={ref} value={value} rows={minRows} {...rest}
    className={clsx('block w-full resize-none rounded-field bg-transparent px-2 py-1.5 -mx-2 text-[16px] leading-[26px] text-text outline-none transition-colors placeholder:text-text-3 focus:bg-panel-2', className)} />;
}
