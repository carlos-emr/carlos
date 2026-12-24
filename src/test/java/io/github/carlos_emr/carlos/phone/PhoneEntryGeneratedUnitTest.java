/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PhoneEntryGeneratedUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path FILE = Path.of("scripts/fixtures/phone/phone-entry-generated.json");

    @Test
    void shouldAgreeWithTheCheckedInAnswers_forEveryGeneratedEntry() throws Exception {
        if (Boolean.getBoolean("carlos.phoneEntries.write")) {
            Process tool = new ProcessBuilder("node", "scripts/generate-phone-entries.js").start();
            JsonNode inputs = JSON.readTree(tool.getInputStream());
            assertThat(tool.waitFor()).isZero();
            List<String> lines = new ArrayList<>();
            for (JsonNode input : inputs) {
                ObjectNode row = input.deepCopy();
                row.set("answer", answer(row));
                lines.add("  " + JSON.writeValueAsString(row));
            }
            Files.writeString(FILE, "[\n" + String.join(",\n", lines) + "\n]\n");
        }
        JsonNode rows = JSON.readTree(FILE.toFile());
        assertThat(rows.size()).isEqualTo(5000);
        for (JsonNode row : rows) {
            assertThat(row.get("answer")).isEqualTo(answer(row));
        }
    }

    private ObjectNode answer(JsonNode row) {
        String value = row.get("value").asText();
        PhoneFieldKind kind = switch (row.get("kind").asText()) {
            case "phone" -> PhoneFieldKind.PHONE;
            case "patient" -> PhoneFieldKind.PATIENT_PHONE;
            case "ext" -> PhoneFieldKind.EXTENSION;
            case "fax" -> PhoneFieldKind.FAX;
            default -> throw new IllegalArgumentException("Unexpected phone entry kind");
        };
        ObjectNode result = JSON.createObjectNode();
        if (kind == PhoneFieldKind.EXTENSION) {
            ExtensionReading reading = PhoneNumberParser.readExtension(value, PhoneRoute.FORM);
            result.put("outcome", reading.outcome().name().toLowerCase(Locale.ROOT));
            result.put("shown", reading.digits());
            result.put("stored", reading.digits());
            result.put("readBack", PhoneNumberParser.readExtension(reading.digits(), PhoneRoute.FORM).digits());
            result.put("preferred", false);
            result.put("fix", reading.fix() == null ? null : reading.fix().name());
            result.put("refusal", reading.outcome() == PhoneReading.Outcome.REFUSED
                    ? PhoneRefusal.EXTENSION_NOT_DIGITS.messageKey() : null);
            return result;
        }
        PhoneReadContext context = PhoneReadContext.of(kind, PhoneRoute.FORM);
        PhoneReading reading = PhoneNumberParser.read(value, context);
        result.put("outcome", reading.outcome().name().toLowerCase(Locale.ROOT));
        result.put("stored", reading.number().stored());
        result.put("shown", reading.number().toString());
        result.put("readBack", PhoneNumberParser.read(reading.number().toString(), context).number().stored());
        result.put("preferred", reading.markedPreferred());
        result.put("extension", reading.number().extension());
        result.put("fix", reading.fix() == null ? null : reading.fix().name());
        result.put("refusal", reading.refusal() == null ? null : reading.refusal().messageKey());
        result.put("digitCount", reading.digitCount());
        return result;
    }
}
