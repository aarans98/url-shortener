package com.urlshortener.analytics;

public final class NoOpAnalyticsPublisher implements AnalyticsPublisher {

    @Override
    public void linkCreated(String shortCode, String owner, String destinationUrl) {
    }

    @Override
    public void linkRedirected(String shortCode, String destinationUrl, String ip, String userAgent) {
    }

    @Override
    public void linkNotFound(String shortCode) {
    }

    @Override
    public void close() {
    }
}
