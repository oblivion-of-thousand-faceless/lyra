package app.lyra.kabinet.homework;

import app.lyra.kabinet.common.ApiException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

@Service
public class HomeworkService {
    private final HomeworkRepository repo;

    public HomeworkService(HomeworkRepository repo) {
        this.repo = repo;
    }

    public Homework getOwned(Long therapistId, Long id) {
        return repo.findByIdAndTherapistId(id, therapistId).orElseThrow(() -> ApiException.notFound("homework"));
    }

    /**
     * Open items on top (nearest due date first, those without a due date at the end of the open ones),
     * completed ones below, fresher ones higher: before a session it matters to see what is NOT done.
     */
    public static List<Homework> ordered(List<Homework> rows) {
        Comparator<Homework> cmp = Comparator
                .comparing((Homework h) -> h.getDoneAt() != null)
                .thenComparing(h -> h.getDoneAt() == null ? (h.getDueOn() == null ? LocalDate.MAX : h.getDueOn()) : LocalDate.MIN)
                .thenComparing(h -> h.getDoneAt() == null ? 0L : -h.getDoneAt().toEpochMilli())
                .thenComparing(Homework::getId);
        return rows.stream().sorted(cmp).toList();
    }
}
