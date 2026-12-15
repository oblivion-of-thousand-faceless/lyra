package app.lyra.kabinet.therapist;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 10, max = 200, message = "at_least_10_characters") String password,
            @Size(max = 200) String name,
            @Pattern(regexp = "uk|en") String lang
    ) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record MePatch(@Size(max = 200) String name, @Pattern(regexp = "uk|en") String lang) {}

    public record TherapistOut(Long id, String email, String name, String lang, boolean totpEnabled) {
        public static TherapistOut of(Therapist t) {
            return new TherapistOut(t.getId(), t.getEmail(), t.getName(), t.getLang(), t.isTotpEnabled());
        }
    }
}
