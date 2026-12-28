package com.urlshortener.constants;

public final class ConfigConstants {

    public static final String PORT = "PORT";
    public static final String DB_URL = "DB_URL";
    public static final String DB_USER = "DB_USER";
    public static final String DB_PASSWORD = "DB_PASSWORD";
    public static final String DB_POOL_SIZE = "DB_POOL_SIZE";
    public static final String REDIS_HOST = "REDIS_HOST";
    public static final String REDIS_PORT = "REDIS_PORT";
    public static final String REDIS_PASSWORD = "REDIS_PASSWORD";
    public static final String REDIS_TIMEOUT_MS = "REDIS_TIMEOUT_MS";
    public static final String BASIC_AUTH_USERNAME = "BASIC_AUTH_USERNAME";
    public static final String BASIC_AUTH_PASSWORD = "BASIC_AUTH_PASSWORD";
    public static final String PUBLIC_BASE_URL = "PUBLIC_BASE_URL";
    public static final String URL_TTL_DAYS = "URL_TTL_DAYS";
    public static final String CORS_ALLOWED_ORIGIN = "CORS_ALLOWED_ORIGIN";
    public static final String CLEANUP_ENABLED = "CLEANUP_ENABLED";
    public static final String CLEANUP_INTERVAL_MINUTES = "CLEANUP_INTERVAL_MINUTES";
    public static final String CLEANUP_BATCH_SIZE = "CLEANUP_BATCH_SIZE";
    public static final String SHORT_CODE_LENGTH = "SHORT_CODE_LENGTH";
    public static final String SHORT_CODE_MAX_ATTEMPTS = "SHORT_CODE_MAX_ATTEMPTS";
    public static final String RATE_LIMIT_ENABLED = "RATE_LIMIT_ENABLED";
    public static final String RATE_LIMIT_GENERATE_REQUESTS = "RATE_LIMIT_GENERATE_REQUESTS";
    public static final String RATE_LIMIT_WINDOW_SECONDS = "RATE_LIMIT_WINDOW_SECONDS";
    public static final String MAX_REQUEST_BODY_BYTES = "MAX_REQUEST_BODY_BYTES";
    public static final String ANALYTICS_KAFKA_BOOTSTRAP = "ANALYTICS_KAFKA_BOOTSTRAP";
    public static final String ANALYTICS_KAFKA_TOPIC = "ANALYTICS_KAFKA_TOPIC";
    public static final String ANALYTICS_KAFKA_DLQ_TOPIC = "ANALYTICS_KAFKA_DLQ_TOPIC";
    public static final String ANALYTICS_KAFKA_ACKS = "ANALYTICS_KAFKA_ACKS";
    public static final String ANALYTICS_KAFKA_SECURITY_PROTOCOL = "ANALYTICS_KAFKA_SECURITY_PROTOCOL";
    public static final String ANALYTICS_ENABLED = "ANALYTICS_ENABLED";
    public static final String ANALYTICS_QUEUE_CAPACITY = "ANALYTICS_QUEUE_CAPACITY";
    public static final String ANALYTICS_VISITOR_HASH_SECRET = "ANALYTICS_VISITOR_HASH_SECRET";
    public static final String ANALYTICS_DB_URL = "ANALYTICS_DB_URL";
    public static final String ANALYTICS_ADMIN_USERNAME = "ANALYTICS_ADMIN_USERNAME";
    public static final String ANALYTICS_ADMIN_PASSWORD = "ANALYTICS_ADMIN_PASSWORD";

    private ConfigConstants() {
    }
}
