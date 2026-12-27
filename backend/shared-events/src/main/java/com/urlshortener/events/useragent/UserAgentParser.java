package com.urlshortener.events.useragent;

import com.urlshortener.events.model.DeviceType;
import com.urlshortener.events.model.OsType;

public final class UserAgentParser {

    private static final String UNKNOWN = "unknown";
    private static final String OTHER = "other";

    private UserAgentParser() {
    }

    public static ParsedUserAgent parse(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return new ParsedUserAgent(DeviceType.UNKNOWN, OsType.UNKNOWN, UNKNOWN);
        }
        return new ParsedUserAgent(parseDevice(userAgent), parseOs(userAgent), parseBrowser(userAgent));
    }

    private static DeviceType parseDevice(String ua) {
        if (ua.contains("iPad") || ua.contains("Tablet") || (ua.contains("Android") && !ua.contains("Mobi"))) {
            return DeviceType.TABLET;
        }
        if (ua.contains("Mobi") || ua.contains("iPhone") || ua.contains("iPod")) {
            return DeviceType.MOBILE;
        }
        if (ua.contains("Windows") || ua.contains("Macintosh") || ua.contains("Linux") || ua.contains("X11")) {
            return DeviceType.DESKTOP;
        }
        return DeviceType.UNKNOWN;
    }

    private static OsType parseOs(String ua) {
        if (ua.contains("Windows")) {
            return OsType.WINDOWS;
        }
        if (ua.contains("iPhone") || ua.contains("iPad") || ua.contains("iPod")) {
            return OsType.IOS;
        }
        if (ua.contains("Android")) {
            return OsType.ANDROID;
        }
        if (ua.contains("Macintosh") || ua.contains("Mac OS X")) {
            return OsType.MACOS;
        }
        if (ua.contains("Linux") || ua.contains("X11")) {
            return OsType.LINUX;
        }
        return OsType.OTHER;
    }

    private static String parseBrowser(String ua) {
        if (ua.contains("Edg")) {
            return "edge";
        }
        if (ua.contains("OPR/") || ua.contains("Opera")) {
            return "opera";
        }
        if (ua.contains("Firefox") || ua.contains("FxiOS")) {
            return "firefox";
        }
        if (ua.contains("Chrome") || ua.contains("CriOS") || ua.contains("Chromium")) {
            return "chrome";
        }
        if (ua.contains("Safari")) {
            return "safari";
        }
        return OTHER;
    }
}
