package com.urlshortener.controller;

import com.urlshortener.model.ApiException;
import org.junit.jupiter.api.Test;
import spark.Request;
import spark.Response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlControllerTest {

    private final UrlController controller = new UrlController(null);

    @Test
    void rejectsNullAndBlankBodiesBeforeCallingTheService() {
        assertThatThrownBy(() -> controller.generate(new StubRequest(null), new StubResponse()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("901400");
                });

        assertThatThrownBy(() -> controller.generate(new StubRequest("   "), new StubResponse()))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("901400"));
    }

    private static final class StubRequest extends Request {

        private final String body;

        private StubRequest(String body) {
            this.body = body;
        }

        @Override
        public String body() {
            return body;
        }
    }

    private static final class StubResponse extends Response {

        @Override
        public void type(String contentType) {
        }
    }
}
