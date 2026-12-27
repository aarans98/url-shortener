package com.urlshortener.events.codec;

import com.google.gson.Gson;
import com.urlshortener.events.model.LinkEvent;

public final class LinkEventCodec {

    static final Gson GSON = new Gson();

    private LinkEventCodec() {
    }

    public static String toJson(LinkEvent event) {
        return GSON.toJson(event);
    }
}
