package com.urlshortener.analytics;

import com.urlshortener.controller.AnalyticsController;
import com.urlshortener.interceptors.AuthFilter;
import com.zaxxer.hikari.HikariDataSource;

public record AnalyticsReadApi(
        AnalyticsController controller,
        AuthFilter adminAuthFilter,
        HikariDataSource dataSource
) implements AutoCloseable {

    @Override
    public void close() {
        dataSource.close();
    }
}
