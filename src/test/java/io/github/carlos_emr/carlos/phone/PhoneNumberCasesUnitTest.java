/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Runs the shared phone number case file, {@code scripts/fixtures/phone/phone-number-cases.json}, which
 * the browser script's test also reads. A case with {@code since} needs a later task (a typo fix, or
 * taking out what is not the number): until then the reader alone must refuse it, so no case is skipped.
 */
@Tag("unit")
@DisplayName("phone number case file")
class PhoneNumberCasesUnitTest {

    private static final Path CASE_FILE = Path.of("scripts", "fixtures", "phone", "phone-number-cases.json");

    @Test
    @DisplayName("every case reads as the case file says")
    void shouldReadEveryCase_asTheCaseFileSays() throws IOException {
        JsonNode cases = loadCases();
        assertThat(cases).isNotEmpty();
        SoftAssertions softly = new SoftAssertions();
        Set<String> names = new HashSet<>();
        for (JsonNode c : cases) {
            String name = c.get("name").asText();
            softly.assertThat(names.add(name)).as("unique name: " + name).isTrue();
            if (c.hasNonNull("since")) {
                assertPendingCase(softly, c, name);
            } else if ("extension".equals(operation(c))) {
                assertExtensionCase(softly, c, name);
            } else {
                assertNumberCase(softly, c, name);
            }
        }
        softly.assertAll();
    }

    @Test
    @DisplayName("the case file has the shape the browser test reads")
    void shouldHoldEveryKey_forEveryCase() throws IOException {
        String[] keys = {"name", "value", "kind", "route", "country", "prefix", "areaCode", "outcome", "stored",
            "shown", "preferred", "fix", "leftover", "moved", "refusal", "browser"};
        for (JsonNode c : loadCases()) {
            for (String key : keys) {
                assertThat(c.has(key)).as(c.path("name").asText() + " has " + key).isTrue();
            }
            assertThat(c.get("outcome").asText()).isIn("number", "empty", "refused");
            assertThat(operation(c)).isIn("read", "takeOut", "extension");
            if (c.hasNonNull("since")) {
                assertThat(c.get("since").asText()).isIn("B3", "B4");
            }
        }
    }

    private static void assertPendingCase(SoftAssertions softly, JsonNode c, String name) {
        PhoneReadContext context = context(c);
        String outcome;
        if ("extension".equals(operation(c))) {
            outcome = PhoneNumberParser.readExtension(c.get("value").asText(), context.route()).outcome().name();
        } else {
            outcome = PhoneNumberParser.read(c.get("value").asText(), context).outcome().name();
        }
        softly.assertThat(outcome).as(name + " (until " + c.get("since").asText() + ")").isEqualTo("REFUSED");
    }

    private static void assertExtensionCase(SoftAssertions softly, JsonNode c, String name) {
        ExtensionReading r = PhoneNumberParser.readExtension(c.get("value").asText(), context(c).route());
        softly.assertThat(r.outcome().name()).as(name + ": outcome").isEqualTo(upper(c.get("outcome").asText()));
        if (!"refused".equals(c.get("outcome").asText())) {
            softly.assertThat(r.digits()).as(name + ": stored").isEqualTo(c.get("stored").asText());
        } else {
            softly.assertThat(c.get("refusal").asText()).as(name + ": refusal")
                    .isEqualTo(suffix(PhoneRefusal.EXTENSION_NOT_DIGITS));
        }
        softly.assertThat(fixName(r.fix())).as(name + ": fix").isEqualTo(text(c, "fix"));
        softly.assertThat(r.movedText()).as(name + ": moved").isEqualTo(text(c, "moved"));
    }

    private static void assertNumberCase(SoftAssertions softly, JsonNode c, String name) {
        PhoneReadContext context = context(c);
        String value = c.get("value").asText();
        PhoneReading r = "takeOut".equals(operation(c))
                ? PhoneNumberParser.takeOut(value, context)
                : PhoneNumberParser.read(value, context);
        softly.assertThat(r.outcome().name()).as(name + ": outcome").isEqualTo(upper(c.get("outcome").asText()));
        if ("refused".equals(c.get("outcome").asText())) {
            softly.assertThat(r.refusal() == null ? null : suffix(r.refusal())).as(name + ": refusal")
                    .isEqualTo(text(c, "refusal"));
        } else {
            softly.assertThat(r.number().stored()).as(name + ": stored").isEqualTo(c.get("stored").asText());
            softly.assertThat(r.number().toString()).as(name + ": shown").isEqualTo(c.get("shown").asText());
            softly.assertThat(r.refusal()).as(name + ": refusal").isNull();
        }
        softly.assertThat(r.markedPreferred()).as(name + ": preferred").isEqualTo(c.get("preferred").asBoolean());
        softly.assertThat(fixName(r.fix())).as(name + ": fix").isEqualTo(text(c, "fix"));
        softly.assertThat(r.leftoverDropped()).as(name + ": leftover").isEqualTo(c.get("leftover").asBoolean());
        softly.assertThat(r.movedText()).as(name + ": moved").isEqualTo(text(c, "moved"));
    }

    private static PhoneReadContext context(JsonNode c) {
        return new PhoneReadContext(
                PhoneFieldKind.valueOf(upper(c.get("kind").asText())),
                PhoneRoute.valueOf(upper(c.get("route").asText())),
                text(c, "country"), text(c, "prefix"), text(c, "areaCode"));
    }

    private static String operation(JsonNode c) {
        return c.hasNonNull("operation") ? c.get("operation").asText() : "read";
    }

    /** {@code add-patient-form} to {@code ADD_PATIENT_FORM}. */
    private static String upper(String text) {
        return text.replace('-', '_').toUpperCase(Locale.ROOT);
    }

    private static String suffix(PhoneRefusal refusal) {
        return refusal.messageKey().substring("phone.error.".length());
    }

    private static String fixName(PhoneFix fix) {
        return fix == null ? null : fix.name();
    }

    private static String text(JsonNode c, String key) {
        return c.hasNonNull(key) ? c.get(key).asText() : null;
    }

    static JsonNode loadCases() throws IOException {
        return new ObjectMapper().readTree(Files.readString(resolveProjectPath(CASE_FILE), StandardCharsets.UTF_8))
                .get("cases");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return relativePath;
    }
}
