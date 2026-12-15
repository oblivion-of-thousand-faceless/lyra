package app.lyra.kabinet.app;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.config.AppProperties.ExternalApp;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Everything it takes to put one request through to a companion app, in one place.
 *
 * There are two doors into an app now — the client's portal, and the therapist's preview of what that
 * portal will look like — and they differ in exactly two things: who is allowed through, and the
 * prefix a redirect has to be rewritten to. Everything else is identical, and everything else is the
 * part that must not be written twice: the block list matched against both spellings, the `..` refusal,
 * the five-minute claim, the header allow-list, the bounded body. A second copy of a lock is how one
 * of the copies quietly stops locking.
 *
 * <p>Who is allowed through stays with each caller, because the two answers have nothing in common: a
 * magic link that must be throttled per client, and a therapist's own session.
 */
@Component
public class AppForwarder {
    /** What a caller may reach through a proxy. The service API of the app is not on this list. */
    static final Set<String> BLOCKED = Set.of("api/spaces", "s/");
    /** A body forwarded under our own claim: bounded like anything else that arrives from outside. */
    static final int MAX_BODY = 2 * 1024 * 1024;
    private static final Set<String> PASS = Set.of("content-type", "content-length", "cache-control", "etag", "last-modified");

    // HTTP/1.1: uvicorn answers an HTTP/2 upgrade with 400
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();

    /**
     * @param raw       the path inside the app, exactly as it arrived — never rebuilt from a prefix
     * @param ownPrefix where a redirect is rewritten to, so the caller stays inside LYRA
     */
    ResponseEntity<byte[]> forward(ExternalApp app, String space, String raw, String ownPrefix,
                                   HttpServletRequest request, byte[] body) {
        // The block list is matched against both spellings, because the app routes on the decoded one:
        // `%61pi/spaces` reaches uvicorn as `/api/spaces`, and a lock that only sees the raw form is not
        // a lock. `URLDecoder` is the wrong decoder here — it is form decoding, so it turns `+` into a
        // space and the two sides stop agreeing on the string. The real lock is the service key, which
        // no proxy forwards; this one exists to be the first, so it has to actually hold.
        String path = decodePath(raw);
        if (BLOCKED.stream().anyMatch(b -> raw.startsWith(b) || path.startsWith(b))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "not available here");
        }
        // `..` never, and no extra leading slash: `//api/spaces` normalises to `spaces` here while the
        // target is still built from the raw spelling, and what the app routes is what matters.
        if (path.contains("..") || raw.startsWith("/")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "not available here");
        }
        String query = request.getQueryString() == null ? "" : "?" + request.getQueryString();

        // built from the raw path, so a space or a hash in a filename does not throw out of URI.create
        var target = URI.create(app.baseUrl().replaceAll("/+$", "") + "/" + raw.replace(" ", "%20") + query);
        var out = HttpRequest.newBuilder(target)
                .timeout(Duration.ofSeconds(15))
                // the space is identified here, on the server: the browser never sees any of it, and
                // the claim we sign is worth five minutes rather than a year
                .header("X-Polaris-Auth", claim(app.serviceKey(), space))
                .header("Accept", request.getHeader("Accept") == null ? "*/*" : request.getHeader("Accept"))
                .header("Content-Type", request.getContentType() == null ? MediaType.APPLICATION_JSON_VALUE : request.getContentType())
                .method(request.getMethod(), body == null || body.length == 0
                        ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        HttpResponse<byte[]> res;
        try {
            res = http.send(out, HttpResponse.BodyHandlers.ofByteArray());
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        }
        var headers = new HttpHeaders();
        res.headers().map().forEach((k, v) -> { if (PASS.contains(k.toLowerCase())) headers.put(k, List.copyOf(v)); });
        headers.set("Content-Security-Policy", policy(request, ownPrefix));
        // a redirect without its Location is a blank frame with nothing in the console, and the app issues
        // them: Starlette redirects `/foo` to `/foo/` on its own. Rewritten back through the proxy, because
        // an address on the app's own origin would take the caller out of LYRA.
        res.headers().firstValue("location").ifPresent(loc ->
                headers.set("Location", loc.startsWith("/") ? ownPrefix + loc.substring(1) : loc));
        return ResponseEntity.status(res.statusCode()).headers(headers).body(res.body());
    }

    /**
     * What the framed app may reach from inside our origin.
     *
     * Serving a companion app through LYRA's own origin is what makes the tab work — first-party
     * cookie, no CSP hole, the space token never in the browser — and it has a cost that the comment
     * on the proxy never named: the app's JavaScript runs *as LYRA*. Same-origin `fetch` from that
     * frame carries the therapist's session, and `XSRF-TOKEN` is deliberately readable by script, so
     * an app that wanted to could read and write every client, note and protocol in the practice.
     *
     * A sandbox without `allow-same-origin` would give the frame an opaque origin and break every
     * relative call it makes, so the containment is here instead: `connect-src` scoped to this app's
     * own prefix. The app fetches through `document.baseURI`, so everything it legitimately does is
     * inside that prefix, and nothing else is reachable — not `/api/clients`, not `/api/portal`, not
     * another app's proxy. `form-action` and `base-uri` close the two ways around it.
     *
     * This is the marketplace's actual boundary. Today there is one app and we wrote it; the first
     * one we did not write is the reason to have this before it arrives.
     */
    private static String policy(HttpServletRequest request, String ownPrefix) {
        String host = request.getHeader("Host");
        String origin = host == null ? "" : request.getScheme() + "://" + host;
        String own = origin + ownPrefix;
        return "default-src 'self'; "
                + "script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data: blob:; font-src 'self' data:; media-src 'self' data:; "
                + "connect-src " + own + "; form-action " + own + "; base-uri " + own + "; "
                + "object-src 'none'; frame-ancestors 'self'";
    }

    /**
     * The remainder of the request path after the `/app/` marker.
     *
     * Cut at the marker rather than by the length of a rebuilt prefix: those path variables arrive
     * decoded, and one percent-escape in `code` made the offset short by two characters, so the
     * forwarded path was silently corrupted into an unexplainable 404.
     */
    static String after(String uri, String marker) {
        int at = uri.indexOf(marker);
        String rest = at < 0 ? "" : uri.substring(at + marker.length());
        int slash = rest.indexOf('/');
        return slash < 0 ? "" : rest.substring(slash + 1);
    }

    /**
     * The path as the app will route it: percent-escapes resolved, `.`/`..` segments collapsed, and no
     * leading slash — so it can be compared with the block list, whose entries have none.
     *
     * An earlier version returned `URI.getPath()` straight, which keeps the leading slash, so
     * `startsWith("api/spaces")` was false for every input and only the raw spelling was ever checked.
     * The bypass this method exists to close — `%61pi/spaces`, which reaches uvicorn as `/api/spaces` —
     * was still open, and `foo/../s/x` with it. Not `URLDecoder`: that is form decoding, and it eats `+`.
     */
    static String decodePath(String raw) {
        String decoded;
        try {
            decoded = URI.create("/" + raw).normalize().getPath();
        } catch (Exception e) {
            return raw;   // not a path we can parse; the raw spelling is still checked against the list
        }
        if (decoded == null) return raw;
        int at = 0;
        while (at < decoded.length() && decoded.charAt(at) == '/') at += 1;
        return decoded.substring(at);
    }

    /** At most `MAX_BODY`, and nothing at all for a verb that carries none. */
    static byte[] readBounded(HttpServletRequest request) throws IOException {
        if ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod())) return null;
        try (var in = request.getInputStream()) {
            byte[] read = in.readNBytes(MAX_BODY + 1);
            if (read.length > MAX_BODY) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too large");
            return read.length == 0 ? null : read;
        }
    }

    /**
     * "&lt;space&gt;.&lt;expiry&gt;.&lt;signature&gt;" — the proof that we speak for this space, signed
     * with the key both sides share. It cannot be minted without the key and it stops working in five
     * minutes.
     */
    private String claim(String key, String space) {
        String exp = String.valueOf(Instant.now().plusSeconds(300).getEpochSecond());
        String payload = space + "." + exp;
        try {
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            var sig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            var hex = new StringBuilder(sig.length * 2);
            for (byte b : sig) hex.append(String.format("%02x", b));
            return payload + "." + hex;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "cannot sign the app request");
        }
    }
}
