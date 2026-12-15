// One live stream per address per tab — shared by everyone who asks, and let go of while the tab is hidden.
//
// Over HTTP/1.1 a browser gives an origin about six connections, and an EventSource holds its slot for
// as long as it is open without ever finishing a response. The practice held one for the shell and a
// second for an open conversation; add the client's own portal in a third tab, as on any Saturday, and
// the next plain `fetch` had nowhere to go: a home screen rendered its greeting and then nothing at
// all, with no error anywhere, until a tab was closed. The fix is not fewer features but fewer sockets:
// two readers of the same address share one, and a tab nobody is looking at holds none.

type Entry = { es: EventSource | null; subs: Set<(e: MessageEvent) => void>; fails: number };

const streams = new Map<string, Entry>();
const reconnects = new Set<() => void>();

function connect(url: string, e: Entry) {
  if (e.es || !e.subs.size) return;
  if (typeof document !== 'undefined' && document.hidden) return;
  const es = new EventSource(url);
  es.addEventListener('message', (ev) => e.subs.forEach((fn) => fn(ev as MessageEvent)));
  // An EventSource retries a dropped connection by itself, but on an HTTP error — a 401 after the
  // backend restarts, which is an ordinary Tuesday here — it fires `error` and goes to CLOSED for good.
  // Nothing then replaces it, because `connect` sees a non-null `es` and returns: live updates stop
  // while everything looks connected. So a closed socket is let go of and retried with a backoff.
  es.addEventListener('error', () => {
    if (es.readyState !== EventSource.CLOSED) return;   // still retrying on its own
    if (e.es === es) e.es = null;
    e.fails += 1;
    const wait = Math.min(30_000, 1000 * 2 ** (e.fails - 1));
    window.setTimeout(() => { if (!e.es) { connect(url, e); resume(); } }, wait);
  });
  es.addEventListener('open', () => { e.fails = 0; });
  e.es = es;
}

function resume() {
  reconnects.forEach((fn) => fn());
}

function drop(e: Entry) {
  e.es?.close();
  e.es = null;
}

/** Listen to `url`; the returned function unsubscribes and closes the socket when nobody is left. */
export function subscribeStream(url: string, on: (e: MessageEvent) => void): () => void {
  let e = streams.get(url);
  if (!e) { e = { es: null, subs: new Set(), fails: 0 }; streams.set(url, e); }
  const entry = e;
  entry.subs.add(on);
  connect(url, entry);
  return () => {
    entry.subs.delete(on);
    // only if this is still the entry under that address, and only once: an unsubscribe called twice
    // would otherwise evict a live entry somebody else had opened and leak its socket
    if (!entry.subs.size && streams.get(url) === entry) { drop(entry); streams.delete(url); }
  };
}

/**
 * Called when the tab comes back and its streams are reopened: whoever was listening has a gap to
 * fill, and waiting out a polling interval to notice is the difference between a live conversation
 * and a stale one.
 */
export function onStreamsResumed(fn: () => void): () => void {
  reconnects.add(fn);
  return () => { reconnects.delete(fn); };
}

if (typeof document !== 'undefined') {
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      streams.forEach(drop);
      return;
    }
    streams.forEach((e, url) => { e.fails = 0; connect(url, e); });
    resume();
  });
  // a page restored from the back/forward cache does not reliably fire `visibilitychange` on iOS Safari
  window.addEventListener('pageshow', (ev) => {
    if (!(ev as PageTransitionEvent).persisted) return;
    streams.forEach((e, url) => { e.fails = 0; connect(url, e); });
    resume();
  });
}
