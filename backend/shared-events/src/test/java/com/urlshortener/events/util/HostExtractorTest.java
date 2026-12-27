package com.urlshortener.events.util;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class HostExtractorTest {

    @Test
    void hostOf_returnsLowercaseHostWithoutPathOrQuery() {
        assertThat(HostExtractor.hostOf("https://Example.COM/path/page?utm=1#frag")).contains("example.com");
    }

    @Test
    void hostOf_returnsEmpty_whenUrlHasNoHost() {
        assertThat(HostExtractor.hostOf("example.com")).isEqualTo(Optional.empty());
    }

    @Test
    void hostOf_returnsEmpty_whenUrlIsInvalid() {
        assertThat(HostExtractor.hostOf("https://exa mple.com")).isEqualTo(Optional.empty());
    }

    @Test
    void isHostOnly_acceptsBareHost() {
        assertThat(HostExtractor.isHostOnly("example.com")).isTrue();
    }

    @Test
    void isHostOnly_rejectsPathQueryPortOrBlank() {
        assertThat(HostExtractor.isHostOnly("example.com/path")).isFalse();
        assertThat(HostExtractor.isHostOnly("example.com?x=1")).isFalse();
        assertThat(HostExtractor.isHostOnly("example.com:8080")).isFalse();
        assertThat(HostExtractor.isHostOnly(" ")).isFalse();
        assertThat(HostExtractor.isHostOnly(null)).isFalse();
    }
}
