package com.urlshortener;

import com.urlshortener.config.AppConfig;
import com.urlshortener.server.ServerFactory;

/**
 * Application entry point.
 *
 * <pre>
 * App -> ServerFactory (builds dependencies) -> Server (routes)
 * </pre>
 */
public final class App {

    public static void main(String[] args) {
        start(AppConfig.fromEnvironment());
    }

    /**
     * Composition entry point used by {@link #main(String[])} and by the
     * end-to-end test. Returns the started server so callers can close it.
     */
    static Server start(AppConfig config) {
        Server server = ServerFactory.create(config);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "url-shortener-shutdown"));
        server.start();
        return server;
    }
}
