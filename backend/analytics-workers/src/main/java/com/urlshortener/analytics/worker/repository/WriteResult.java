package com.urlshortener.analytics.worker.repository;

public record WriteResult(int inserted, int conflicts) {
}
