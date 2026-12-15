package app.lyra.kabinet.habit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HabitCheckRepository extends JpaRepository<HabitCheck, Long> {
    List<HabitCheck> findAllByHabitIdAndDayGreaterThanEqualOrderByDayAsc(Long habitId, LocalDate since);
    Optional<HabitCheck> findByHabitIdAndDay(Long habitId, LocalDate day);
    long countByHabitId(Long habitId);
}
