package com.urlshortener.server.filter;

import com.urlshortener.api.dto.ErrorResponse;
import com.urlshortener.config.AppConfig;
import com.urlshortener.util.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Filter;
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

    public AuthFilter(AppConfig config) {
        this.expectedCredentials = Base64.getEncoder().encodeToString(
                (config.basicAuthUsername() + ":" + config.basicAuthPassword())
                        .getBytes(StandardCharsets.UTF_8)
        );
    }

    @Override
    public void handle(Request request, Response response) {
        if ("OPTIONS".equalsIgnoreCase(request.requestMethod())) {
            return;
        }

        String authorization = request.headers("Authorization");
        if (authorization == null
                || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            unauthorized(request, response);
            return;
        }

        String provided = authorization.substring(6).trim();
        boolean matches = MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8),
                expectedCredentials.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            unauthorized(request, response);
        }
    }

    private static void unauthorized(Request request, Response response) {
        LOGGER.warn("Rejected unauthenticated request from {} to {}", request.ip(), request.pathInfo());
        response.type("application/json");
        response.header("WWW-Authenticate", "Basic realm=\"url-shortener\"");
        halt(401, Json.write(ErrorResponse.of("900401", "auth", "Unauthorized")));
    }
}
