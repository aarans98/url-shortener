package com.urlshortener.contracts;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public record AnalyticsLinksResponse(boolean success, Data data) {

    public record Data(String from, String to, int page, int size, long total, List<Item> items) {
    }

    public record Item(
            @SerializedName("short_code") String shortCode,
            long clicks,
            @SerializedName("last_clicked_at") String lastClickedAt
    ) {
    }
}
