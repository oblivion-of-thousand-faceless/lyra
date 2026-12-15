package app.lyra.kabinet.search;

import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.homework.HomeworkRepository;
import app.lyra.kabinet.method.MethodService;
import app.lyra.kabinet.note.NoteRepository;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Search everywhere (Cmd+K): clients, notes, sessions, homework and methods. Case-insensitive matching
 * in Java — a therapist has thousands of records, not millions; we will add a Postgres full-text index
 * once there is a real need for one.
 *
 * Methods and tasks are here because they were the two things a therapist would most obviously look
 * for and not find: «кайдзен» is one of the four top-level places in the navigation, and «три добрі
 * речі» was both a method in the catalogue and an open task on somebody's list — and search answered
 * with nothing at all. The journal, check-ins and messages stay out on purpose: those are the client's
 * own words, and a search box is not the way into them.
 */
@RestController
@Transactional(readOnly = true)
public class SearchController {
    public record Hit(String type, Long id, Long clientId, String clientName, String title, String snippet, String date) {}

    private final ClientRepository clients;
    private final NoteRepository notes;
    private final SessionRepository sessions;
    private final HomeworkRepository homework;
    private final MethodService methods;
    private final CurrentTherapist current;

    public SearchController(ClientRepository clients, NoteRepository notes, SessionRepository sessions,
                            HomeworkRepository homework, MethodService methods, CurrentTherapist current) {
        this.clients = clients;
        this.notes = notes;
        this.sessions = sessions;
        this.homework = homework;
        this.methods = methods;
        this.current = current;
    }

    @GetMapping("/api/search")
    List<Hit> search(@RequestParam String q, @RequestParam(defaultValue = "20") int limit) {
        // a negative limit made `Stream.limit` throw and a large one overflowed `limit * 3`, the
        // ceiling that stops the scan below; both came back as 500 from a plain query string
        limit = Math.max(1, Math.min(limit, 100));
        String needle = q.strip().toLowerCase(Locale.ROOT);
        if (needle.length() < 2) return List.of();
        Long tid = current.id();
        var all = new ArrayList<Client>();
        all.addAll(clients.findAllByTherapistIdAndArchivedAtIsNull(tid));
        all.addAll(clients.findAllByTherapistIdAndArchivedAtIsNotNull(tid));
        Map<Long, String> names = all.stream().collect(Collectors.toMap(Client::getId, Client::getName));
        // Each kind is collected on its own and the answer is woven from all of them, so a query with
        // twenty client hits still shows the method it matched. Appending them all to one list and
        // cutting at `limit` meant the two kinds added last — methods and tasks — were the two a busy
        // query never returned, which is precisely what adding them was for.
        var byClient = new ArrayList<Hit>();
        var byNote = new ArrayList<Hit>();
        var bySession = new ArrayList<Hit>();
        var byHomework = new ArrayList<Hit>();
        var byMethod = new ArrayList<Hit>();
        var hits = byClient;
        for (Client c : all) {
            String hay = (c.getName() + " " + c.getNote() + " " + c.getTags() + " " + c.getEmail()).toLowerCase(Locale.ROOT);
            if (hay.contains(needle)) hits.add(new Hit("client", c.getId(), c.getId(), c.getName(), c.getName(), snippet(c.getNote(), needle), null));
        }
        hits = byNote;
        for (var n : notes.findAllByTherapistIdOrderByCapturedAtDescIdDesc(tid)) {
            if (n.getText().toLowerCase(Locale.ROOT).contains(needle)) {
                hits.add(new Hit("note", n.getId(), n.getClientId(), names.getOrDefault(n.getClientId(), ""), "", snippet(n.getText(), needle), n.getCapturedAt().toString()));
            }
            if (hits.size() >= limit * 3) break;
        }
        hits = bySession;
        for (var s : sessions.findAllByTherapistIdOrderByHeldOnDescIdDesc(tid)) {
            String hay = (s.getRawNotes() + " " + (s.getProtocol() == null ? "" : s.getProtocol()) + " " + s.getRiskNote()).toLowerCase(Locale.ROOT);
            if (hay.contains(needle)) {
                hits.add(new Hit("session", s.getId(), s.getClientId(), names.getOrDefault(s.getClientId(), ""), s.getHeldOn().toString(), snippet(s.getRawNotes().isBlank() ? hay : s.getRawNotes(), needle), s.getHeldOn().toString()));
            }
            if (hits.size() >= limit * 3) break;
        }
        hits = byHomework;
        for (var h : homework.openOrDoneSinceFor(names.keySet(), java.time.Instant.now().minus(java.time.Duration.ofDays(365)))) {
            if (h.getText().toLowerCase(Locale.ROOT).contains(needle)) {
                hits.add(new Hit("homework", h.getId(), h.getClientId(), names.getOrDefault(h.getClientId(), ""), "",
                        snippet(h.getText(), needle), h.getDueOn() == null ? null : h.getDueOn().toString()));
            }
            if (hits.size() >= limit * 3) break;
        }
        hits = byMethod;
        var lang = current.get().getLang();
        for (var m : methods.visibleAll(tid)) {
            String title = MethodService.title(m, lang), summary = MethodService.summary(m, lang);
            if ((title + " " + summary).toLowerCase(Locale.ROOT).contains(needle)) {
                hits.add(new Hit("method", m.getId(), null, "", title, snippet(summary, needle), null));
            }
        }
        // People first, then round by round.
        //
        // A flat list cut at `limit` never showed a method, because methods were appended last; an even
        // weave fixed that and capped people at a fifth of the page, so a surname three clients share
        // showed two of them. Clients get the front of the page — that is what a search box is mostly
        // for — and everything else takes turns behind them.
        var out = new ArrayList<Hit>();
        int forClients = Math.min(byClient.size(), Math.max(1, limit / 2));
        out.addAll(byClient.subList(0, forClients));
        var lists = List.of(byClient.subList(forClients, byClient.size()), byMethod, bySession, byNote, byHomework);
        for (int round = 0; out.size() < limit; round += 1) {
            boolean any = false;
            for (var list : lists) {
                if (round >= list.size() || out.size() >= limit) continue;
                out.add(list.get(round));
                any = true;
            }
            if (!any) break;
        }
        return out;
    }

    static String snippet(String text, String needle) {
        if (text == null) return "";
        int i = text.toLowerCase(Locale.ROOT).indexOf(needle);
        if (i < 0) return text.length() > 120 ? text.substring(0, 120) + "…" : text;
        int from = Math.max(0, i - 50), to = Math.min(text.length(), i + needle.length() + 70);
        return (from > 0 ? "…" : "") + text.substring(from, to).replace('\n', ' ') + (to < text.length() ? "…" : "");
    }
}
