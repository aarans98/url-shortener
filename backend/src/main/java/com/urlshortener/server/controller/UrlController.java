package com.urlshortener.server.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.urlshortener.api.dto.GenerateUrlRequest;
import com.urlshortener.api.dto.GenerateUrlResponse;
import com.urlshortener.exception.ApiException;
import com.urlshortener.service.UrlService;
import com.urlshortener.util.Json;
import spark.Request;
import spark.Response;

import java.util.Optional;

public final class UrlController {

    private final UrlService urlService;

    public UrlController(UrlService urlService) {
        this.urlService = urlService;
    }

    public Object generate(Request request, Response response) {
        response.type("application/json");

        String body = request.body();
        if (body == null || body.isBlank()) {
            throw new ApiException(400, "901400", "url", "Missing mandatory field");
        }

        GenerateUrlRequest payload;
        try {
            payload = Json.read(body, GenerateUrlRequest.class);
        } catch (JsonProcessingException exception) {
            throw new ApiException(400, "900400", "url", "Invalid url format");
        }

        if (payload == null || payload.url() == null || payload.url().isBlank()) {
            throw new ApiException(400, "901400", "url", "Missing mandatory field");
        }

        String shortUrl = urlService.generate(payload.url());
        return Json.write(GenerateUrlResponse.of(shortUrl));
    }

    public Object redirect(Request request, Response response) {
        String shortCode = request.params(":id");
        Optional<String> destination = urlService.resolve(shortCode);

        if (destination.isEmpty()) {
            response.status(404);
            response.type("application/json");
            response.header("Cache-Control", "no-store");
            return Json.write(
                    com.urlshortener.api.dto.ErrorResponse.of(
                            "900404",
                            "url",
                            "Short url not found or expired"
                    )
            );
        }

        response.status(302);
        response.header("Location", destination.get());
        // A browser must revalidate so an expired link cannot be used forever
        // from a local cache.
        response.header("Cache-Control", "no-store");
        return "";
    }
}
