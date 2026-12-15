package app.lyra.kabinet.therapist;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class TherapistUserDetailsService implements UserDetailsService {
    private final TherapistRepository repo;

    public TherapistUserDetailsService(TherapistRepository repo) {
        this.repo = repo;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return repo.findByEmailIgnoreCase(email.strip())
                .map(t -> new TherapistPrincipal(t.getId(), t.getEmail(), t.getPasswordHash()))
                .orElseThrow(() -> new UsernameNotFoundException("no such therapist"));
    }
}
