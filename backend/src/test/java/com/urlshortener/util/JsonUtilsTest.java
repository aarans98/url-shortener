package com.urlshortener.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.urlshortener.api.dto.HealthResponse;
import com.urlshortener.api.dto.ShortUrlData;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonUtilsTest {

    @Test
    void writesAndReadsRecords() throws Exception {
        String json = JsonUtils.write(new ShortUrlData("https://sho.rt/aB12Z9"));

        assertThat(json).isEqualTo("{\"short_url\":\"https://sho.rt/aB12Z9\"}");
        assertThat(JsonUtils.read("{\"short_url\":\"https://sho.rt/x\"}", ShortUrlData.class).shortUrl())
                .isEqualTo("https://sho.rt/x");
    }

    @Test
    void omitsNullsAndIgnoresUnknownProperties() throws Exception {
        String json = JsonUtils.write(new HealthResponse("UP", "UP", null));

        assertThat(json).isEqualTo("{\"status\":\"UP\",\"database\":\"UP\"}");
        assertThat(JsonUtils.read(
                "{\"status\":\"UP\",\"database\":\"UP\",\"cache\":\"UP\",\"extra\":\"ignored\"}",
                HealthResponse.class
        ).cache()).isEqualTo("UP");
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> JsonUtils.read("{not json", HealthResponse.class))
                .isInstanceOf(JsonProcessingException.class);
    }

    @Test
    void wrapsSerializationFailures() {
        Map<String, Object> recursive = new HashMap<>();
        recursive.put("self", recursive);

        assertThatThrownBy(() -> JsonUtils.write(recursive))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to serialize response");
    }
}
