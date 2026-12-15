package app.lyra.kabinet.task;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The therapist's own to-do. Small on purpose: a line, a day, done or not. Anything about a client
 * belongs in that client's card, and anything about a session is the session.
 */
@RestController
@RequestMapping("/api/tasks")
public class TherapistTaskController {
    public record TaskOut(Long id, String text, LocalDate dueOn, Instant doneAt, Instant createdAt) {
        static TaskOut of(TherapistTask t) { return new TaskOut(t.getId(), t.getText(), t.getDueOn(), t.getDoneAt(), t.getCreatedAt()); }
    }
    public record TaskIn(String text, LocalDate due_on) {}

    private final TherapistTaskRepository repo;
    private final CurrentTherapist current;

    public TherapistTaskController(TherapistTaskRepository repo, CurrentTherapist current) {
        this.repo = repo; this.current = current;
    }

    /** Open tasks and those closed in the last two weeks — enough to see the list is working. */
    @GetMapping
    List<TaskOut> list() {
        return repo.current(current.id(), Instant.now().minus(Duration.ofDays(14))).stream().map(TaskOut::of).toList();
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    TaskOut add(@RequestBody TaskIn in) {
        var t = new TherapistTask();
        t.setTherapistId(current.id());
        t.setText(text(in));
        t.setDueOn(in.due_on());
        return TaskOut.of(repo.save(t));
    }

    @PatchMapping("/{id}")
    TaskOut edit(@PathVariable Long id, @RequestBody TaskIn in) {
        var t = mine(id);
        if (in.text() != null) t.setText(text(in));
        t.setDueOn(in.due_on());
        return TaskOut.of(repo.save(t));
    }

    @PostMapping("/{id}/toggle")
    TaskOut toggle(@PathVariable Long id) {
        var t = mine(id);
        t.setDoneAt(t.getDoneAt() == null ? Instant.now() : null);
        return TaskOut.of(repo.save(t));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable Long id) {
        repo.delete(mine(id));
        return ResponseEntity.noContent().build();
    }

    private TherapistTask mine(Long id) {
        return repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("task"));
    }

    private static String text(TaskIn in) {
        String s = in == null || in.text() == null ? "" : in.text().strip();
        if (s.isEmpty() || s.length() > 400) throw ApiException.unprocessable("text");
        return s;
    }
}
