package org.letsemploy.ojobpub;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Validates documents against ../schema/v1/ojobpub.json if that repo is cloned next to this one, else the bundled copy. */
public final class SchemaAssert {

    private static final Path SIBLING = Path.of("../schema/v1/ojobpub.json");
    private static final Schema SCHEMA = load();

    private SchemaAssert() {}

    public static void assertValid(byte[] json) {
        assertThat(errors(json)).as("schema errors for %s", new String(json, StandardCharsets.UTF_8)).isEmpty();
    }

    public static List<Error> errors(byte[] json) {
        return SCHEMA.validate(new String(json, StandardCharsets.UTF_8), InputFormat.JSON,
                ctx -> ctx.executionConfig(c -> c.formatAssertionsEnabled(true)));
    }

    private static Schema load() {
        try (InputStream in = Files.exists(SIBLING) ? Files.newInputStream(SIBLING)
                : SchemaAssert.class.getResourceAsStream("/ojobpub.schema.json")) {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
