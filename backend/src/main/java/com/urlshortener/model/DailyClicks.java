package com.urlshortener.model;

import java.time.LocalDate;

public record DailyClicks(LocalDate statDate, long clicks) {
}
