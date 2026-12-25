package com.urlshortener.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.StringReader;

/**
 * Single Gson configuration for the process. Using one instance keeps request
 * parsing and response serialization behaviour consistent.
 */
public final class JsonUtils {

    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private JsonUtils() {
    }

    public static String write(Object value) {
        return GSON.toJson(value);
    }

    public static <T> T read(String json, Class<T> type) {
        return GSON.fromJson(json, type);
    }

    /**
     * Strict parse: lenient Gson syntax (unquoted keys, single quotes) is rejected.
     */
    public static JsonElement readTree(String json) throws IOException {
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setLenient(false);
        return GSON.getAdapter(JsonElement.class).read(reader);
    }
}
