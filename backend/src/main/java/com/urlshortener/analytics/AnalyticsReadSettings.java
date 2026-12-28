package com.urlshortener.analytics;

import spark.utils.StringUtils;

import java.util.Map;

import static com.urlshortener.constants.ConfigConstants.ANALYTICS_ADMIN_PASSWORD;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_ADMIN_USERNAME;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_DB_URL;

public record AnalyticsReadSettings(String dbUrl, String adminUsername, String adminPassword) {

    private static final String POSTGRES_URL_PREFIX = "jdbc:postgresql:";

    public AnalyticsReadSettings {
        if (StringUtils.isBlank(dbUrl) || !dbUrl.trim().startsWith(POSTGRES_URL_PREFIX)) {
            throw new IllegalArgumentException(
                    "Environment variable " + ANALYTICS_DB_URL + " is required and must be a jdbc:postgresql URL");
        }
        dbUrl = dbUrl.trim();
        requireText(ANALYTICS_ADMIN_USERNAME, adminUsername);
        requireText(ANALYTICS_ADMIN_PASSWORD, adminPassword);
    }

    public static AnalyticsReadSettings fromMap(Map<String, String> environment) {
        return new AnalyticsReadSettings(
                environment.get(ANALYTICS_DB_URL),
                environment.get(ANALYTICS_ADMIN_USERNAME),
                environment.get(ANALYTICS_ADMIN_PASSWORD));
    }

    private static void requireText(String name, String value) {
        if (StringUtils.isBlank(value)) {
            throw new IllegalArgumentException("Environment variable " + name + " is required");
        }
    }
}
