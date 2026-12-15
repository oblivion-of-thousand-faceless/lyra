package app.lyra.kabinet.feed;

import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/** The whole feed of the day: professional news plus one tab per non-archived client. */
@RestController
@Transactional(readOnly = true)
public class FeedController {
    private final FeedService feed;
    private final ClientRepository clients;
    private final SettingsService settings;
    private final CurrentTherapist current;

    public FeedController(FeedService feed, ClientRepository clients, SettingsService settings, CurrentTherapist current) {
        this.feed = feed;
        this.clients = clients;
        this.settings = settings;
        this.current = current;
    }

    @GetMapping("/api/feed")
    Map<String, Object> feed() {
        Long tid = current.id();
        var prefs = settings.read(current.get());
        ZoneId zone = ZoneId.of(String.valueOf(prefs.getOrDefault("timezone", "Europe/Kyiv")));
        var out = new LinkedHashMap<String, Object>();
        out.put("news", feed.news());
        out.put("clients", feed.rows(tid, clients.findAllByTherapistIdAndArchivedAtIsNull(tid),
                prefs, LocalDate.now(zone), zone));
        return out;
    }

    /** The same preparation block, but for a single card: the client overview opens with it. */
    @GetMapping("/api/clients/{id}/prep")
    Map<String, Object> prep(@PathVariable Long id) {
        Long tid = current.id();
        var client = clients.findByIdAndTherapistId(id, tid).orElseThrow(() -> ApiException.notFound("client"));
        var prefs = settings.read(current.get());
        ZoneId zone = ZoneId.of(String.valueOf(prefs.getOrDefault("timezone", "Europe/Kyiv")));
        return feed.rows(tid, java.util.List.of(client), prefs, LocalDate.now(zone), zone)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("client"));
    }
}
