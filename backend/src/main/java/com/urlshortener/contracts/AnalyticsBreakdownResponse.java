package com.urlshortener.contracts;

import java.util.List;

public record AnalyticsBreakdownResponse(boolean success, Data data) {

    public record Data(String from, String to, String dim, List<Item> items) {
    }

    public record Item(String value, long clicks) {
    }
}
