package com.urlshortener.factory;

import com.urlshortener.AppConfig;
import com.urlshortener.Server;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.analytics.NoOpAnalyticsPublisher;
import com.urlshortener.controller.AnalyticsController;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.interceptors.AuthFilter;
import com.urlshortener.interceptors.RateLimitFilter;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.AnalyticsService;
import com.urlshortener.service.Base62ShortCodeGenerator;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.service.UrlService;
import com.urlshortener.validators.UrlValidator;
import com.zaxxer.hikari.HikariDataSource;

import java.time.Clock;

import static org.mockito.Mockito.mock;

public final class MockServerFactory {

    private MockServerFactory() {
    }

    public static Server create(AppConfig config,
                                UrlRepository persistence,
                                CacheStore cache,
                                MetricsRegistryFactory.MetricsRuntime metricsRuntime) {
        InstrumentationService instrumentation = new InstrumentationService(metricsRuntime.registry());
        UrlService urlService = new UrlService(
                persistence,
                cache,
                new Base62ShortCodeGenerator(config.shortCodeLength()),
                new UrlValidator(),
                config,
                Clock.systemUTC()
        );

        AnalyticsPublisher analytics = new NoOpAnalyticsPublisher();
        return new Server(
                config,
                new UrlController(urlService, config, analytics),
                new HealthController(persistence, cache),
                new AuthFilter(config, instrumentation),
                new RateLimitFilter(config, instrumentation),
                cache,
                mock(HikariDataSource.class),
                new ExpiredUrlCleanupJob(persistence, config, instrumentation),
                instrumentation,
                metricsRuntime,
                analytics,
                new AnalyticsReadApi(
                        new AnalyticsController(mock(AnalyticsService.class)),
                        new AuthFilter(config, instrumentation),
                        mock(HikariDataSource.class))
        );
    }
}
