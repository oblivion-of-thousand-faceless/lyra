package app.lyra.kabinet.config;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;

/**
 * The main page of the practice app, the standalone client page and the fallback for
 * React Router routes (/clients/12 and so on): any path without a dot and outside /api, /c,
 * /actuator serves index.html. Files with an extension (/assets/x.js) are static assets.
 */
@RestController
public class SpaController {
    private final Path frontend;

    public SpaController(AppProperties props) {
        this.frontend = Path.of(props.frontendDir()).toAbsolutePath().normalize();
    }

    @GetMapping(value = {"/", "/index.html", "/{path:^(?!api$|c$|actuator$|assets$)[^.]*}", "/{path:^(?!api$|c$|actuator$|assets$)[^.]*}/{rest:[^.]*}", "/{path:^(?!api$|c$|actuator$|assets$)[^.]*}/{rest:[^.]*}/{more:[^.]*}", "/{path:^(?!api$|c$|actuator$|assets$)[^.]*}/{rest:[^.]*}/{more:[^.]*}/{last:[^.]*}"},
            produces = MediaType.TEXT_HTML_VALUE)
    Resource index() {
        return new FileSystemResource(frontend.resolve("index.html"));
    }

    /** The client page: it does not even contain code that knows how to call /api/clients. */
    @GetMapping(value = "/c/{token}", produces = MediaType.TEXT_HTML_VALUE)
    Resource portal() {
        return new FileSystemResource(frontend.resolve("portal.html"));
    }
}
