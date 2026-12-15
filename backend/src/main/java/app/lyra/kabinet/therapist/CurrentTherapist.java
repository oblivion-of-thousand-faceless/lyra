package app.lyra.kabinet.therapist;

import app.lyra.kabinet.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Who is working in the practice app right now. The only place that knows about SecurityContext:
 * controllers ask for an id instead of unpacking Authentication themselves.
 */
@Component
public class CurrentTherapist {
    private final TherapistRepository repo;

    public CurrentTherapist(TherapistRepository repo) {
        this.repo = repo;
    }

    public Long id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof TherapistPrincipal p) {
            return p.id();
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized");
    }

    public Therapist get() {
        return repo.findById(id()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized"));
    }
}
