package app.lyra.kabinet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Product configuration (the app.* prefix). Everything that depends on the environment
 * is read from KABINET_* environment variables — see application.yml.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String frontendDir,
        String storageDir,
        String publicBaseUrl,
        int accessTtlDays,
        boolean registrationOpen,
        boolean jobsEnabled,
        /** Where a client's "something is broken" goes. Blank: it is only recorded, never posted. */
        String feedbackEmail,
        Ai ai,
        Mail mail,
        Feed feed,
        java.util.List<ExternalApp> apps,
        /**
         * How many days a client keeps an app after the therapist closes access, before they have to
         * decide. Three is Taras's decision (2026-09-19); it is a setting because the research says a
         * longer window converts better and ends less abruptly, and that is a call to make with numbers.
         */
        Integer appGraceDays
) {
    /**
     * An external mini-application: a separate product that the therapist grants the client access to.
     * The registry lives in configuration for now — this is the seed of a marketplace (research note 7).
     */
    /** tab — what the app is called in the client's navigation: one word, it has to fit a phone. */
    /**
     * `summary` is the catalogue line the therapist reads while deciding; `clientSummary` is what the
     * person themselves sees in their portal. They are not the same sentence, and using one for both
     * put «Клієнт веде свій простір, ви бачите поступ» in front of the client — the therapist's copy,
     * in the therapist's voice, telling the client what somebody else can see.
     */
    public record ExternalApp(String code, String name, String tab, String summary, String clientSummary,
                              String baseUrl, String serviceKey) {
        public String tabLabel() {
            return tab != null && !tab.isBlank() ? tab : name;
        }

        public boolean ready() {
            return baseUrl != null && !baseUrl.isBlank() && serviceKey != null && !serviceKey.isBlank();
        }
    }

    public int graceDays() {
        return appGraceDays == null || appGraceDays < 1 ? 3 : Math.min(appGraceDays, 90);
    }

    public java.util.List<ExternalApp> appList() {
        return apps == null ? java.util.List.of() : apps;
    }

    public record Ai(String apiKey, String model, double monthlyCapUsd, int maxInputChars) {
        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    /**
     * Feed sources. An empty key or URL disables the source, just as with mail:
     * the product has to work locally without a single external service.
     */
    public record Feed(String alertsUrl, String alertsApiKey, String gdacsUrl,
                       boolean newsEnabled, java.util.List<String> newsSources) {
        public boolean alerts() {
            return alertsUrl != null && !alertsUrl.isBlank() && alertsApiKey != null && !alertsApiKey.isBlank();
        }
        public boolean gdacs() {
            return gdacsUrl != null && !gdacsUrl.isBlank();
        }
        public java.util.List<String> sources() {
            return newsSources == null ? java.util.List.of() : newsSources;
        }
    }

    public record Mail(String host, int port, String username, String password, String from) {
        public boolean smtp() {
            return host != null && !host.isBlank();
        }
    }
}
