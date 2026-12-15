package app.lyra.kabinet.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

/**
 * A frontend without a build step: the frontend/ directory is served as is. no-cache so that an edit
 * in the JS shows up after F5; the offline shell is held by the service worker, not by the HTTP cache.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AppProperties props;

    public WebConfig(AppProperties props) {
        this.props = props;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Path.of(props.frontendDir()).toAbsolutePath().normalize().toUri().toString();
        registry.addResourceHandler("/**")
                .addResourceLocations(location)
                .setCacheControl(CacheControl.noCache().mustRevalidate());
    }
}
