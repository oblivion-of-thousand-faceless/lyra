package app.lyra.kabinet.habit;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.habit.HabitDtos.HabitIn;
import app.lyra.kabinet.habit.HabitDtos.HabitOut;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Habits from the therapist's side: assign, see completion, archive. Only the client ticks them off (in the portal). */
@RestController
@RequestMapping("/api")
@Transactional
public class HabitController {
    private final HabitRepository habits;
    private final HabitService service;
    private final ClientService clients;
    private final SettingsService settings;
    private final CurrentTherapist current;

    public HabitController(HabitRepository habits, HabitService service, ClientService clients, SettingsService settings, CurrentTherapist current) {
        this.habits = habits;
        this.service = service;
        this.clients = clients;
        this.settings = settings;
        this.current = current;
    }

    private LocalDate today() {
        return LocalDate.now(ZoneId.of(String.valueOf(settings.read(current.get()).getOrDefault("timezone", "Europe/Kyiv"))));
    }

    @GetMapping("/clients/{clientId}/habits")
    List<HabitOut> list(@PathVariable Long clientId, @RequestParam(defaultValue = "false") boolean archived) {
        clients.getOwned(current.id(), clientId);
        return service.forClient(clientId, today(), archived);
    }

    @PostMapping("/clients/{clientId}/habits")
    @ResponseStatus(HttpStatus.CREATED)
    HabitOut create(@PathVariable Long clientId, @Valid @RequestBody HabitIn in) {
        clients.getOwned(current.id(), clientId);
        var h = new Habit();
        h.setTherapistId(current.id());
        h.setClientId(clientId);
        h.setTitle(in.title().strip());
        h.setIcon(in.icon() == null ? "" : in.icon().strip());
        h.setDaysPerWeek(in.daysPerWeek() == null ? 7 : in.daysPerWeek());
        h.setCreatedBy("therapist");
        return service.out(habits.save(h), today());
    }

    @PatchMapping("/habits/{id}")
    HabitOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var h = habits.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("habit"));
        apply(h, body);
        return service.out(habits.save(h), today());
    }

    /** PATCH logic shared by the therapist and the portal. */
    public static void apply(Habit h, Map<String, Object> body) {
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "title" -> {
                    String t = v == null ? "" : String.valueOf(v).strip();
                    if (t.isEmpty()) throw ApiException.unprocessable("title must not be blank");
                    h.setTitle(t);
                }
                case "icon" -> h.setIcon(v == null ? "" : String.valueOf(v).strip());
                case "days_per_week" -> {
                    int d = v == null ? 7 : ((Number) v).intValue();
                    if (d < 1 || d > 7) throw ApiException.unprocessable("days_per_week: 1..7");
                    h.setDaysPerWeek(d);
                }
                case "archived" -> h.setArchivedAt(Boolean.TRUE.equals(v) ? Instant.now() : null);
                default -> { }
            }
        }
    }

    @DeleteMapping("/habits/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        habits.delete(habits.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("habit")));
    }
}
