/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the shared vectors of {@code mycarlos-send/1} (patient to clinic, myCarlos #282), the
 * contract approved on 14 Dec 2026 in carlos-portal ({@code docs/architecture/mycarlos-send.md}).
 *
 * <p>The fixture is carlos-portal's {@code tests/fixtures/send-contract-v1.json}, byte for byte;
 * myCarlos and the portal carry the same bytes under the same SHA-256. The receiving adapter (the
 * upload request service, the inbox key and the {@code upload-sync} job) runs its case lists
 * against this copy; until it exists this test only keeps the copy honest, so a drifted copy fails
 * before any adapter test reads it. Changing the contract means changing the portal's fixture
 * first, then every copy and this pin together.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendContractFixtureUnitTest {
    /** The SHA-256 of carlos-portal's fixture (added in fc1db5a, carlos-portal#103; unchanged at main 0e515b3). */
    private static final String FIXTURE_SHA =
            "931fea4110574fad981cb4a6b06c53af16f98341055c2e51c3f36b1d3c2ddb16";

    private static byte[] resource() throws IOException {
        try (var input = PortalMyCarlosSendContractFixtureUnitTest.class
                .getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IOException("shared send fixture is not installed");
            }
            return input.readAllBytes();
        }
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(item -> out.add(item.textValue()));
        return out;
    }

    @Test
    @DisplayName("should carry the shared send fixture byte for byte")
    void shouldMatchSharedBytes_forSendContractFixture() throws Exception {
        assertThat(sha(resource())).isEqualTo(FIXTURE_SHA);
    }

    @Test
    @DisplayName("should name the frozen contract, its signing domains and its refusal reasons")
    void shouldDescribeFrozenContract_forSendContractFixture() throws Exception {
        JsonNode root = new ObjectMapper().readTree(resource());
        assertThat(root.get("contract").textValue()).isEqualTo("mycarlos-send/1");
        // The clinic signs acknowledgements, inbox key statements and upload requests over these
        // framed prefixes (8-byte big-endian length, then the bytes), never over bare payloads.
        for (String[] domain : new String[][] {
            {"ack", "mycarlos-send/1 ack-signature"},
            {"inbox_key", "mycarlos-send/1 inbox-key-signature"},
            {"request", "mycarlos-send/1 request-signature"},
        }) {
            JsonNode encoded = root.at("/signing_domains/" + domain[0]);
            byte[] prefix = HexFormat.of().parseHex(encoded.get("hex").textValue());
            assertThat(new String(prefix, StandardCharsets.US_ASCII)).isEqualTo(domain[1]);
            assertThat(sha(prefix)).isEqualTo(encoded.get("sha256").textValue());
        }
        assertThat(texts(root.get("refusal_reasons")))
                .hasSize(20)
                .contains("scan_rejected", "scan_unavailable", "no_such_request", "request_required");
        assertThat(texts(root.get("refusals_that_close_the_request")))
                .containsExactly(
                        "expired",
                        "too_large",
                        "type_not_allowed",
                        "active_content",
                        "scan_rejected",
                        "scan_unavailable",
                        "chain_mismatch",
                        "hash_mismatch",
                        "request_limit_exceeded");
    }
}
