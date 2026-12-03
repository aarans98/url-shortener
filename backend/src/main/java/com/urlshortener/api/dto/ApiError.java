package com.urlshortener.api.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

@JsonPropertyOrder({"code", "entity", "cause"})
public record ApiError(
        String code,
        String entity,
        String cause
) {
}
