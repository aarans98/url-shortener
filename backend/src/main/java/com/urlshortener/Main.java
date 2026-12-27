package com.urlshortener;

import com.urlshortener.factory.ServerFactory;

public final class Main {

    public static void main(String[] args) {
        start(AppConfig.fromEnvironment());
    }

    static Server start(AppConfig config) {
        Server server = ServerFactory.create(config);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "url-shortener-shutdown"));
        server.start();
        return server;
    }
}
