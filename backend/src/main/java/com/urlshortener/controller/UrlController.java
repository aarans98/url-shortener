package com.urlshortener.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.urlshortener.api.dto.GenerateUrlRequest;
import com.urlshortener.api.dto.GenerateUrlResponse;
import com.urlshortener.service.UrlService;
import com.urlshortener.util.ErrorUtils;
import com.urlshortener.util.Json;
import spark.Request;
import spark.Response;
import spark.utils.StringUtils;

import java.util.Optional;

public final class UrlController {

    private final UrlService urlService;

    public UrlController(UrlService urlService) {
        this.urlService = urlService;
    }

    public Object generate(Request request, Response response) {
        response.type("application/json");

        String body = request.body();
        if (StringUtils.isBlank(body)) {
            throw ErrorUtils.missingMandatoryField();
        }

        GenerateUrlRequest payload;
        try {
            payload = Json.read(body, GenerateUrlRequest.class);
        } catch (JsonProcessingException exception) {
            throw ErrorUtils.invalidUrlFormat(exception);
        }

        if (payload == null || StringUtils.isBlank(payload.url())) {
            throw ErrorUtils.missingMandatoryField();
        }

        String shortUrl = urlService.generate(payload.url());
        return Json.write(GenerateUrlResponse.of(shortUrl));
    }

    public Object redirect(Request request, Response response) {
        String shortCode = request.params(":id");
        Optional<String> destination = urlService.resolve(shortCode);

        if (destination.isEmpty()) {
            response.header("Cache-Control", "no-store");
            throw ErrorUtils.shortUrlNotFound();
        }

        response.status(302);
        response.header("Location", destination.get());
        // A browser must revalidate so an expired link cannot be used forever
        // from a local cache.
        response.header("Cache-Control", "no-store");
        return "";
    }
}
