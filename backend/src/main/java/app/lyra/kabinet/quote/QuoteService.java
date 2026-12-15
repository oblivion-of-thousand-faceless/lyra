package app.lyra.kabinet.quote;

import app.lyra.kabinet.common.ApiException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * The day's words: one line a day, the same line all day, and a choice that learns.
 *
 * <p>The catalogue is a resource, not a table — it is content, and it is versioned with the code. What
 * is stored about a person is only what they did with a line: kept it, or waved it away.
 *
 * <p><b>The pick is a pure function of (client, day, reactions made before that day).</b> Nothing is
 * written when a portal is read — the contract says the read path never writes, and it says so because
 * stamping a row inside a GET once made nine of ten concurrent loads answer 500. So there is no "shown"
 * table. Instead every client has their own fixed order of the whole catalogue (a hash of their id and
 * the line's code, which stays put when lines are added), and the calendar walks it: no line comes
 * round again until the whole catalogue has. What the person has told us bends that walk —
 * a line they waved away never returns, a kind of line they keep waving away gives up its day to a kind
 * they keep, and four days in ten a kept kind is brought forward on purpose. Today's taps change
 * tomorrow, never today: a line that moved under somebody's finger would be a slot machine.
 *
 * <p>Reactions are a log: every tap is a row and "none" takes one back. The state as of a moment is the
 * last row before it — which is what makes "reactions made before that day" a fact that this afternoon
 * cannot change. A table that overwrote its rows made the line move under the finger that un-kept it.
 *
 * <p>The one exception is the swap. Waving today's line away shows one other, once — and that one
 * stays, whatever is done to it, because "again" is how a ritual becomes scrolling.
 */
@Service
public class QuoteService {
    public record Quote(String code, String uk, String en, String authorUk, String authorEn,
                        String theme, String intensity) {}

    /**
     * What the portal is given. Both languages, because the portal has a language of its own — the
     * client's, not the therapist's — and it can change while the page is open.
     * `reaction` is this client's own: "like", "dislike" or null. `swapped` says the day's one swap
     * is spent, so the screen can take the control away instead of offering a tap that does nothing.
     */
    public record QuoteOut(String code, String uk, String en, String authorUk, String authorEn,
                           String theme, String reaction, boolean swapped) {
        static QuoteOut of(Quote q, String reaction, boolean swapped) {
            return new QuoteOut(q.code(), q.uk(), q.en(), q.authorUk(), q.authorEn(), q.theme(), reaction, swapped);
        }
    }

    /** How far from today, in the client's own order, a line has to sit before it may stand in for today's. */
    private static final int FAR = 30;

    private final QuoteReactionRepository reactions;
    private final List<Quote> catalogue;
    private final Map<String, Quote> byCode = new HashMap<>();

    public QuoteService(QuoteReactionRepository reactions, ObjectMapper mapper) {
        this.reactions = reactions;
        try (InputStream in = new ClassPathResource("quotes.json").getInputStream()) {
            this.catalogue = List.copyOf(mapper.readValue(in, new TypeReference<List<Quote>>() {}));
        } catch (IOException e) {
            throw new IllegalStateException("quotes.json is missing or unreadable", e);
        }
        for (var q : catalogue) {
            if (byCode.put(q.code(), q) != null) throw new IllegalStateException("duplicate quote code " + q.code());
        }
    }

    public List<Quote> catalogue() { return catalogue; }

    /**
     * @param lowMood the person's latest check-in before today was at the bottom of the scale: a line
     *                that pushes is not what that day needs, so only the soft ones are in play
     */
    @Transactional(readOnly = true)
    public QuoteOut today(Long clientId, LocalDate day, ZoneId zone, boolean lowMood) {
        var all = reactions.findAllByClientIdOrderByAtAscIdAsc(clientId);
        Instant dawn = day.atStartOfDay(zone).toInstant();
        var before = asOf(all, dawn);

        Quote first = pick(clientId, day, before, lowMood, Set.of());
        Quote shown = first;
        // the one swap: today's line was waved away today, so one other stands in — and stays, whatever
        // is done afterwards, including taking the wave back
        boolean waved = all.stream().anyMatch(r -> !r.getAt().isBefore(dawn)
                && r.getQuoteCode().equals(first.code()) && "dislike".equals(r.getReaction()));
        if (waved) shown = pick(clientId, day, before, lowMood, Set.of(first.code()));

        return QuoteOut.of(shown, asOf(all, null).get(shown.code()), waved);
    }

    /** What this person thinks of each line as of a moment (null: now). A reaction taken back is absent. */
    private static Map<String, String> asOf(List<QuoteReaction> log, Instant until) {
        var state = new LinkedHashMap<String, String>();
        for (var r : log) {
            if (until != null && !r.getAt().isBefore(until)) continue;
            state.remove(r.getQuoteCode());
            if (!"none".equals(r.getReaction())) state.put(r.getQuoteCode(), r.getReaction());
        }
        return state;
    }

    @Transactional
    public void react(Long therapistId, Long clientId, String code, String reaction) {
        if (!byCode.containsKey(code)) throw ApiException.notFound("quote");
        String what = reaction == null || reaction.isBlank() ? "none" : reaction;
        if (!Set.of("like", "dislike", "none").contains(what)) throw ApiException.unprocessable("reaction");
        // Saying again what is already so is not an event. The log is never trimmed and is read whole on
        // every load of the portal, so the only rows in it are changes.
        String now = asOf(reactions.findAllByClientIdOrderByAtAscIdAsc(clientId), null).getOrDefault(code, "none");
        if (now.equals(what)) return;
        var row = new QuoteReaction();
        row.setTherapistId(therapistId);
        row.setClientId(clientId);
        row.setQuoteCode(code);
        row.setReaction(what);
        row.setAt(Instant.now());
        reactions.save(row);
    }

    /** The lines this client kept — their own shelf, newest first. */
    @Transactional(readOnly = true)
    public List<QuoteOut> kept(Long clientId) {
        var out = new ArrayList<QuoteOut>();
        asOf(reactions.findAllByClientIdOrderByAtAscIdAsc(clientId), null).forEach((code, reaction) -> {
            var q = byCode.get(code);
            if (q != null && "like".equals(reaction)) out.add(0, QuoteOut.of(q, "like", false));
        });
        return out;
    }

    /** Everything this person did with the lines, for their own copy of their data. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> history(Long clientId) {
        var out = new ArrayList<Map<String, Object>>();
        for (var r : reactions.findAllByClientIdOrderByAtAscIdAsc(clientId)) {
            var q = byCode.get(r.getQuoteCode());
            var row = new LinkedHashMap<String, Object>();
            row.put("quote", r.getQuoteCode());
            row.put("text", q == null ? "" : q.uk());
            row.put("reaction", r.getReaction());
            row.put("at", r.getAt());
            out.add(row);
        }
        return out;
    }

    // ------------------------------------------------------------------ the pick

    Quote pick(Long clientId, LocalDate day, Map<String, String> before, boolean lowMood, Set<String> skip) {
        var order = orderFor(clientId);
        int n = order.size();
        int at = (int) Math.floorMod(day.toEpochDay(), (long) n);
        Quote base = order.get(at);

        var disliked = new HashSet<String>();
        var taste = new HashMap<String, int[]>();   // theme → {kept, waved}
        for (var e : before.entrySet()) {
            var q = byCode.get(e.getKey());
            if (q == null) continue;
            var t = taste.computeIfAbsent(q.theme(), k -> new int[2]);
            if ("like".equals(e.getValue())) t[0]++; else { t[1]++; disliked.add(q.code()); }
        }
        var rnd = new Random(clientId * 1_000_003L + day.toEpochDay());

        boolean baseFits = fits(base, disliked, lowMood, skip) && affinity(taste, base.theme()) >= 0.4;
        boolean bringForward = !taste.isEmpty() && rnd.nextDouble() < 0.4
                && taste.values().stream().anyMatch(t -> t[0] > t[1]);
        if (baseFits && !bringForward) return base;

        // Stand-ins come only from far away in this client's own order, so a line brought forward today
        // is not also the one the calendar was about to reach next week.
        Quote best = null;
        double bestScore = -1;
        for (int i = 0; i < n; i++) {
            int gap = Math.min(Math.floorMod(i - at, n), Math.floorMod(at - i, n));
            if (gap < Math.min(FAR, n / 4)) continue;
            Quote q = order.get(i);
            if (!fits(q, disliked, lowMood, skip)) continue;
            // the taste, plus noise: the same kept theme every day is a bubble of one kind of comfort
            double score = affinity(taste, q.theme()) + rnd.nextDouble() * 0.35;
            if (score > bestScore) { bestScore = score; best = q; }
        }
        if (best != null) return best;
        return fits(base, Set.of(), false, skip) ? base : order.get(Math.floorMod(at + 1, n));
    }

    private static boolean fits(Quote q, Set<String> disliked, boolean lowMood, Set<String> skip) {
        if (skip.contains(q.code()) || disliked.contains(q.code())) return false;
        return !lowMood || !"direct".equals(q.intensity());
    }

    /** Kept over everything said about a theme, smoothed so one tap is a hint and not a verdict. */
    private static double affinity(Map<String, int[]> taste, String theme) {
        var t = taste.get(theme);
        return t == null ? 0.5 : (t[0] + 1.0) / (t[0] + t[1] + 2.0);
    }

    /** This client's own order of the whole catalogue. A hash, not a shuffle: adding a line moves nothing. */
    private List<Quote> orderFor(Long clientId) {
        var order = new ArrayList<>(catalogue);
        order.sort(Comparator.comparingLong((Quote q) -> mix(clientId, q.code())).thenComparing(Quote::code));
        return order;
    }

    private static long mix(long clientId, String code) {
        long h = clientId * 0x9E3779B97F4A7C15L ^ code.hashCode() * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return h;
    }
}
