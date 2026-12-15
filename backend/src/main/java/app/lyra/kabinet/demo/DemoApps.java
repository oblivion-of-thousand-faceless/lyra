package app.lyra.kabinet.demo;

import app.lyra.kabinet.app.AppsService;
import app.lyra.kabinet.client.ClientRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Connecting a demonstration cabinet to the companion app, and giving it a past.
 *
 * <p>The demo seeder built eight clients with six weeks of sessions, notes, homework and check-ins
 * behind them, and connected none of them to anything — the word `polaris_atlas` did not appear in
 * it. So the one screen the whole marketplace is about was the only screen in the product with
 * nothing on it, and whoever was being shown the product concluded, reasonably, that the integration
 * did not work.
 *
 * <p>A separate bean because the seeder is {@code @Transactional} and this talks over the network:
 * a self-invocation would never reach the proxy, and the seed's transaction would sit open holding a
 * pooled connection for as long as the app took to answer. Two of the eight get the app, not all
 * eight — a practice where every client uses every companion app is not a practice anybody has.
 *
 * <p>And it runs <em>after</em> the seed commits, not merely outside its transaction. Suspending the
 * seeder's transaction is exactly what made the clients invisible: the rows saving the connection ran
 * in a transaction of their own, the eight clients were not committed yet, and every insert came back
 * as a foreign-key violation on a client that demonstrably existed.
 *
 * <p>Nothing here is allowed to fail the seed. The app lives in another process, is off as often as
 * it is on during development, and a cabinet full of clients is worth having even when it is.
 */
@Component
public class DemoApps {
    private static final Logger log = LoggerFactory.getLogger(DemoApps.class);
    private static final String CODE = "polaris_atlas";
    /** Who gets it: enough history to read, and not so much that the marathon is already over. */
    private static final Map<String, Integer> WITH_APP = Map.of("Ніна", 24, "Андрій", 17, "Nina", 24, "Andrew", 17);

    private final AppsService apps;
    private final ClientRepository clients;
    private final app.lyra.kabinet.method.MethodRepository catalogue;
    private final app.lyra.kabinet.method.MethodLicenseRepository licences;

    public DemoApps(AppsService apps, ClientRepository clients,
                    app.lyra.kabinet.method.MethodRepository catalogue,
                    app.lyra.kabinet.method.MethodLicenseRepository licences) {
        this.apps = apps;
        this.clients = clients;
        this.catalogue = catalogue;
        this.licences = licences;
    }

    /**
     * The demonstration owns the licence it would otherwise have to buy.
     *
     * «Кайдзен-марафон» is priced in the catalogue and delivered by this app, so its licence is what
     * opens the app. There is no billing yet, and until there is, this was a line of SQL somebody had
     * to remember to run by hand — written down in CLAUDE.md, which is where instructions go to be
     * forgotten.
     */
    @Transactional
    void licence(Long therapistId) {
        for (var m : catalogue.findAllByAppCodeAndTherapistIdIsNull(CODE)) {
            if (m.getPriceCents() == 0) continue;
            var l = licences.findByTherapistIdAndMethodId(therapistId, m.getId())
                    .orElseGet(() -> {
                        var x = new app.lyra.kabinet.method.MethodLicense();
                        x.setTherapistId(therapistId);
                        x.setMethodId(m.getId());
                        return x;
                    });
            l.setStatus("granted");
            licences.save(l);
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int connect(Long therapistId) {
        if (apps.app(CODE).filter(a -> a.ready()).isEmpty()) return 0;
        licence(therapistId);
        int done = 0;
        for (var c : clients.findAllByTherapistIdAndArchivedAtIsNull(therapistId)) {
            Integer days = WITH_APP.get(c.getName());
            if (days == null) continue;
            try {
                // a demonstration space, so the app will let a past be written into it — a real
                // client's never will, because `/demo` clears everything before it writes
                var link = apps.connect(therapistId, c.getId(), CODE, c.getName(),
                        Map.of("programs", true, "goals", true, "metrics", true),
                        Map.of("start_program", true, "length_days", 21), true);
                apps.fillDemoHistory(link, days);
                done += 1;
            } catch (Exception e) {
                log.warn("demo: {} was not connected to {}: {}", c.getName(), CODE, e.toString());
            }
        }
        return done;
    }
}
