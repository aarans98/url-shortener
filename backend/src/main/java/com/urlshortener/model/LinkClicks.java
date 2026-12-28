package com.urlshortener.model;

import java.time.Instant;

public record LinkClicks(String shortCode, long clicks, Instant lastClickedAt) {
}
