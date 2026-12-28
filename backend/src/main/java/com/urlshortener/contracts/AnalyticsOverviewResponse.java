package com.urlshortener.contracts;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public record AnalyticsOverviewResponse(boolean success, Data data) {

    public record Data(String from, String to, Kpis kpis, List<TrendPoint> trend) {
    }

    public record Kpis(
            long clicks,
            @SerializedName("links_created") long linksCreated,
            @SerializedName("active_links") long activeLinks
    ) {
    }

    public record TrendPoint(String date, long clicks) {
    }
}
