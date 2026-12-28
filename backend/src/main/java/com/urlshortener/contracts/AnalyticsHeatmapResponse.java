package com.urlshortener.contracts;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public record AnalyticsHeatmapResponse(boolean success, Data data) {

    public record Data(String from, String to, String timezone, List<Cell> cells) {
    }

    public record Cell(@SerializedName("days_of_week") int daysOfWeek, int hour, long clicks) {
    }
}
