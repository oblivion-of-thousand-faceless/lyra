package app.lyra.kabinet.message;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live conversation updates over SSE. Two keys: the therapist (all of their conversations) and the client (one conversation).
 * No WebSocket infrastructure: SseEmitter is asynchronous and does not hold on to a Tomcat thread.
 *
 * <p>The therapist's stream deliberately carries the whole practice — the inbox counts on it — so a
 * single conversation on screen must decide for itself which of those messages belongs to it. That is
 * the reader's job, in {@code useLiveMessages}; here we only fan out.
 *
 * <p>A subscription is a held async request, and the portal's is reachable with nothing but a link,
 * so the number one key may hold open is bounded like every other portal write. Over the ceiling the
 * oldest goes, not the newest: a person reopening their portal in a new tab must not be the one
 * refused.
 */
@Service
public class MessageHub {
    private static final long TIMEOUT_MS = 25 * 60 * 1000L;
    /** Browsers, tabs and a phone that never sleeps: a person needs a handful, a script wants thousands. */
    private static final int MAX_PER_KEY = 8;
    private final Map<Long, List<SseEmitter>> byTherapist = new ConcurrentHashMap<>();
    private final Map<Long, List<SseEmitter>> byClient = new ConcurrentHashMap<>();

    public SseEmitter subscribeTherapist(Long therapistId) { return add(byTherapist, therapistId); }
    public SseEmitter subscribeClient(Long clientId) { return add(byClient, clientId); }

    private SseEmitter add(Map<Long, List<SseEmitter>> map, Long key) {
        var e = new SseEmitter(TIMEOUT_MS);
        // The add happens *inside* the same atomic step as the lookup. With `computeIfAbsent` followed by
        // `list.add`, the last existing subscriber could drop in between: it saw an empty list, unmapped
        // the key, and the emitter added a moment later lived in a list nothing could reach again — the
        // browser holding a stream `fan` can never find, which is the symptom this class keeps trying to
        // kill. An identity check on removal narrowed that window; only this closes it.
        var list = map.compute(key, (k, v) -> {
            var into = v == null ? new CopyOnWriteArrayList<SseEmitter>() : v;
            into.add(e);
            return into;
        });
        // The key is dropped only when *this* list is the one still mapped and still empty. `remove(key,
        // value)` compares by `equals`, and any two empty lists are equal — so one tab closing could
        // unmap a list another tab had just added a live emitter to, or unmap a different list entirely.
        // Either way that browser holds a stream `fan` can never find again: messages stop arriving live
        // with nothing anywhere to say so.
        Runnable drop = () -> {
            list.remove(e);
            map.computeIfPresent(key, (k, v) -> v == list && v.isEmpty() ? null : v);
        };
        e.onCompletion(drop); e.onTimeout(drop); e.onError(x -> drop.run());
        // over the ceiling the oldest goes — polled rather than indexed, because two threads adding for
        // the same key could both see the list over the limit and the loser's `get(0)` then threw out of
        // `subscribe`, leaving the emitter it had already added dead in the list for twenty-five minutes
        while (list.size() > MAX_PER_KEY) {
            var oldest = list.stream().findFirst().orElse(null);
            if (oldest == null || oldest == e || !list.remove(oldest)) break;
            oldest.complete();     // releases the async request instead of waiting out its 25 minutes
        }
        try {
            e.send(SseEmitter.event().name("hello").data("ok"));
        } catch (IOException x) {
            drop.run();
            try { e.completeWithError(x); } catch (Exception ignored) { /* already finished */ }
        }
        return e;
    }

    /** A new message goes to both sides of the conversation. */
    public void publish(Long therapistId, Long clientId, Object payload) {
        fan(byTherapist, therapistId, payload);
        fan(byClient, clientId, payload);
    }

    private void fan(Map<Long, List<SseEmitter>> map, Long key, Object payload) {
        var list = map.get(key);
        if (list == null) return;
        for (var e : list) {
            try {
                e.send(SseEmitter.event().name("message").data(payload));
            } catch (Exception x) {
                // the browser is gone: let go of the async request too, or it lingers until its timeout
                list.remove(e);
                try { e.completeWithError(x); } catch (Exception ignored) { /* already finished */ }
            }
        }
        if (list.isEmpty()) map.computeIfPresent(key, (k, v) -> v == list && v.isEmpty() ? null : v);
    }
}
