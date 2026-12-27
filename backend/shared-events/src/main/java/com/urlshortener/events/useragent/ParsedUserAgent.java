package com.urlshortener.events.useragent;

import com.urlshortener.events.model.DeviceType;
import com.urlshortener.events.model.OsType;

public record ParsedUserAgent(DeviceType deviceType, OsType osType, String browser) {
}
