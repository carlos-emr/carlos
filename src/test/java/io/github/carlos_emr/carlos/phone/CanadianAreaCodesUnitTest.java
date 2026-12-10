/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The list of Canadian area codes that fix L compares, {@code phone/canadian-area-codes.json}. */
@Tag("unit")
@DisplayName("CanadianAreaCodes")
class CanadianAreaCodesUnitTest {

    @Test
    void shouldKnowEveryCanadianAreaCode_fromTheNumberingAdministrator() throws IOException {
        JsonNode file;
        try (InputStream in = CanadianAreaCodes.class.getResourceAsStream("/phone/canadian-area-codes.json")) {
            assertThat(in).as("the list is on the class path").isNotNull();
            file = new ObjectMapper().readTree(in);
        }
        assertThat(file.path("source").asText()).contains("Canadian Numbering Administrator");
        assertThat(file.path("sourceUrl").asText()).startsWith("https://www.cnac.ca/");
        assertThat(file.path("checked").asText()).matches("\\d{4}-\\d{2}-\\d{2}");

        for (String code : new String[] {"604", "778", "236", "672", "250"}) {
            assertThat(CanadianAreaCodes.provinceOf(code)).as(code).isEqualTo("BC");
        }
        for (String code : new String[] {"416", "905", "647"}) {
            assertThat(CanadianAreaCodes.provinceOf(code)).as(code).isEqualTo("ON");
        }

        Map<String, String> seen = new HashMap<>();
        int count = 0;
        for (Map.Entry<String, JsonNode> province : file.path("provinces").properties()) {
            assertThat(province.getKey()).matches("[A-Z]{2}");
            for (JsonNode code : province.getValue()) {
                String previous = seen.put(code.asText(), province.getKey());
                assertThat(previous).as(code.asText() + " maps to one province only").isNull();
                assertThat(CanadianAreaCodes.provinceOf(code.asText())).isEqualTo(province.getKey());
                count++;
            }
        }
        for (Map.Entry<String, JsonNode> shared : file.path("shared").properties()) {
            String code = shared.getKey();
            assertThat(seen).as(code + " is shared, so it is under no single province").doesNotContainKey(code);
            assertThat(CanadianAreaCodes.provinceOf(code)).as(code).isNull();
            count++;
        }
        // The 55 distinct codes the relief history of 29 May 2026 shows in service.
        assertThat(count).isEqualTo(55);

        assertThat(CanadianAreaCodes.provinceOf("212")).as("a United States code").isNull();
        assertThat(CanadianAreaCodes.provinceOf("800")).as("a toll-free code").isNull();
        assertThat(CanadianAreaCodes.provinceOf(null)).isNull();
    }

    @Test
    void shouldRefuseTheList_whenASharedCodeIsAlsoUnderAProvince() throws IOException {
        JsonNode file = new ObjectMapper().readTree(
                "{\"provinces\": {\"NS\": [\"902\"]}, \"shared\": {\"902\": [\"NS\", \"PE\"]}}");

        assertThatThrownBy(() -> CanadianAreaCodes.parse(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("902");
    }

    @Test
    void shouldRefuseTheList_whenACodeIsUnderTwoProvinces() throws IOException {
        JsonNode file = new ObjectMapper().readTree(
                "{\"provinces\": {\"ON\": [\"416\"], \"QC\": [\"416\"]}, \"shared\": {}}");

        assertThatThrownBy(() -> CanadianAreaCodes.parse(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("416");
    }
}
