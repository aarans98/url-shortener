package com.urlshortener.analytics;

public interface AnalyticsPublisher extends AutoCloseable {

    void linkCreated(String shortCode, String owner, String destinationUrl);

    void linkRedirected(String shortCode, String destinationUrl, String ip, String userAgent);

    void linkNotFound(String shortCode);

    @Override
    void close();
}
