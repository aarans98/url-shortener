package com.urlshortener.events.useragent;

import com.urlshortener.events.model.DeviceType;
import com.urlshortener.events.model.OsType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class UserAgentParserTest {

    @Test
    void parse_mapsWindowsChromeToDesktopWindowsChrome() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/120.0.0.0 Safari/537.36"))
                .isEqualTo(new ParsedUserAgent(DeviceType.DESKTOP, OsType.WINDOWS, "chrome"));
    }

    @Test
    void parse_mapsMacSafariToDesktopMacosSafari() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                        + "Version/17.0 Safari/605.1.15"))
                .isEqualTo(new ParsedUserAgent(DeviceType.DESKTOP, OsType.MACOS, "safari"));
    }

    @Test
    void parse_mapsIphoneSafariToMobileIosSafari() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                        + "Version/17.0 Mobile/15E148 Safari/604.1"))
                .isEqualTo(new ParsedUserAgent(DeviceType.MOBILE, OsType.IOS, "safari"));
    }

    @Test
    void parse_mapsAndroidChromePhoneToMobileAndroidChrome() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/120.0.0.0 Mobile Safari/537.36"))
                .isEqualTo(new ParsedUserAgent(DeviceType.MOBILE, OsType.ANDROID, "chrome"));
    }

    @Test
    void parse_mapsIpadToTabletIosSafari() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                        + "Version/17.0 Mobile/15E148 Safari/604.1"))
                .isEqualTo(new ParsedUserAgent(DeviceType.TABLET, OsType.IOS, "safari"));
    }

    @Test
    void parse_mapsEdgeOnWindowsToEdgeBrowser() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0"))
                .isEqualTo(new ParsedUserAgent(DeviceType.DESKTOP, OsType.WINDOWS, "edge"));
    }

    @Test
    void parse_mapsFirefoxOnLinuxToDesktopLinuxFirefox() {
        assertThat(UserAgentParser.parse(
                "Mozilla/5.0 (X11; Linux x86_64; rv:121.0) Gecko/20100101 Firefox/121.0"))
                .isEqualTo(new ParsedUserAgent(DeviceType.DESKTOP, OsType.LINUX, "firefox"));
    }

    @Test
    void parse_fallsBackToUnknownAndOther_whenAgentIsUnrecognized() {
        assertThat(UserAgentParser.parse("curl/8.4.0"))
                .isEqualTo(new ParsedUserAgent(DeviceType.UNKNOWN, OsType.OTHER, "other"));
    }

    @Test
    void parse_returnsAllUnknown_whenAgentIsMissing() {
        ParsedUserAgent expected = new ParsedUserAgent(DeviceType.UNKNOWN, OsType.UNKNOWN, "unknown");

        assertThat(UserAgentParser.parse(null)).isEqualTo(expected);
        assertThat(UserAgentParser.parse("   ")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Mozilla/5.0 (Linux; Tablet; rv:120.0) Gecko/120.0 Firefox/120.0 | TABLET | LINUX | firefox",
            "Mozilla/5.0 (Linux; Android 13; SM-X700) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 | TABLET | ANDROID | chrome",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Safari/604.1 | MOBILE | IOS | safari",
            "Mozilla/5.0 (iPod; CPU OS 15_0 like Mac OS X) Safari/604.1 | MOBILE | IOS | safari",
            "Mozilla/5.0 (X11; FreeBSD amd64; rv:121.0) Gecko/20100101 Firefox/121.0 | DESKTOP | LINUX | firefox",
            "Mozilla/5.0 (Intel Mac OS X 10_15_7) Safari/605.1.15 | UNKNOWN | MACOS | safari",
            "Mozilla/5.0 (Windows NT 10.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 OPR/106.0.0.0 | DESKTOP | WINDOWS | opera",
            "Opera/9.80 (Windows NT 6.1) Presto/2.12.388 Version/12.16 | DESKTOP | WINDOWS | opera",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) FxiOS/120.0 Safari/605.1.15 | MOBILE | IOS | firefox",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) CriOS/120.0.6099.119 Safari/604.1 | MOBILE | IOS | chrome",
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chromium/120.0.0.0 Safari/537.36 | DESKTOP | LINUX | chrome"
    })
    void parse_mapsEachKeywordVariant(String userAgent, DeviceType device, OsType os, String browser) {
        assertThat(UserAgentParser.parse(userAgent)).isEqualTo(new ParsedUserAgent(device, os, browser));
    }
}
