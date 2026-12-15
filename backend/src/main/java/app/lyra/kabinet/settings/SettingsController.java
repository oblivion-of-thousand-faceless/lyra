package app.lyra.kabinet.settings;

import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/settings")
@Transactional
public class SettingsController {
    private final SettingsService service;
    private final CurrentTherapist current;

    public SettingsController(SettingsService service, CurrentTherapist current) {
        this.service = service;
        this.current = current;
    }

    @GetMapping
    Map<String, Object> read() {
        return service.read(current.get());
    }

    @PutMapping
    Map<String, Object> update(@RequestBody Map<String, Object> patch) {
        return service.merge(current.get(), patch);
    }
}
