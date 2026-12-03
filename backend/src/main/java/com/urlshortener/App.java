package com.urlshortener;

import com.urlshortener.config.AppConfig;
import com.urlshortener.server.Server;
import com.urlshortener.server.ServerFactory;

/**
 * Application entry point.
 *
 * <pre>
 * App -> Server (routes) -> ServerFactory (builds dependencies)
 * </pre>
 */
public final class App {

    public static void main(String[] args) {
        AppConfig config = AppConfig.fromEnvironment();
        Server server = ServerFactory.create(config);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "url-shortener-shutdown"));
        server.start();
    }
}
