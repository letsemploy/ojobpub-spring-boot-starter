package org.letsemploy.ojobpub;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SchemaAssertTest {

    private static final String VALID = """
            {"version":"1.0","lastUpdated":"2026-12-17T10:00:00Z","employer":{"name":"Acme","location":{}},"jobs":[]}""";

    @Test
    void acceptsMinimalFeed() {
        assertThat(SchemaAssert.errors(VALID.getBytes(StandardCharsets.UTF_8))).isEmpty();
    }

    @Test
    void checksFormats() {
        String bad = VALID.replace("2026-12-17T10:00:00Z", "yesterday");
        assertThat(SchemaAssert.errors(bad.getBytes(StandardCharsets.UTF_8))).isNotEmpty();
    }
}
