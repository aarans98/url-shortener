package com.urlshortener.interceptors;

import com.urlshortener.AppConfig;
import com.urlshortener.instrumentation.HttpRoutes;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.exception.ApiException;
import com.urlshortener.utils.ErrorUtils;
import com.urlshortener.utils.ErrorWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Filter;
import spark.HaltException;
import spark.Request;
import spark.Response;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import static spark.Spark.halt;

/**
 * HTTP Basic authentication for the write endpoint. The redirect endpoint is
 * public because a browser click cannot attach an Authorization header.
 */
public final class AuthFilter implements Filter {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuthFilter.class);

    private final String expectedCredentials;
    private final InstrumentationService instrumentation;

    public AuthFilter(AppConfig config) {
        this(config, InstrumentationService.noop());
    }

    public AuthFilter(AppConfig config, InstrumentationService instrumentation) {
        this.expectedCredentials = Base64.getEncoder().encodeToString(
                (config.basicAuthUsername() + ":" + config.basicAuthPassword())
                        .getBytes(StandardCharsets.UTF_8)
        );
        this.instrumentation = instrumentation;
    }

    @Override
    public void handle(Request request, Response response) {
        if ("OPTIONS".equalsIgnoreCase(request.requestMethod())) {
            return;
        }

        String authorization = request.headers("Authorization");
        if (authorization == null
                || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            throw unauthorized(request, response);
        }

        String provided = authorization.substring(6).trim();
        boolean matches = MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8),
                expectedCredentials.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            throw unauthorized(request, response);
        }
    }

    private HaltException unauthorized(Request request, Response response) {
        LOGGER.warn("Rejected unauthenticated request route={}", HttpRoutes.normalize(request.pathInfo()));
        ApiException error = ErrorUtils.unauthorized();
        instrumentation.httpRequestFailed(
                request.requestMethod(),
                HttpRoutes.normalize(request.pathInfo()),
                error.status(),
                error.code(),
                error.entity(),
                error.reason()
        );
        response.type("application/json");
        response.header("WWW-Authenticate", "Basic realm=\"url-shortener\"");
        return halt(error.status(), ErrorWriter.body(error));
    }
}
