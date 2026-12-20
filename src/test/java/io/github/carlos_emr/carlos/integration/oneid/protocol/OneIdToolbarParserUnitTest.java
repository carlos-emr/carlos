/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading the {@code toolbar} member of a ONE ID token response ({@link OneIdToolbarParser}) and
 * looking its values up ({@link OneIdLaunchParameters}).
 *
 * <p>The fixtures are the two layouts Ontario Health publishes: the developer guide's flat
 * object and the OIDC specification's service list. Nothing in a toolbar may fail a sign-in, so
 * every malformed input here must come back as "no entries".</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@DisplayName("ONE ID toolbar parsing")
class OneIdToolbarParserUnitTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** The developer guide's example, key for key. */
    private static final String FLAT = "{"
            + "\"hub.url\":\"https://cms.ontariohealth.on.ca/fhir4/cms\","
            + "\"pcoi_url\":\"https://pcoi.viewlet.ehealthontario.ca\","
            + "\"FHIR_iss\":\"https://providergateway.ehelthontario.ca\"}";

    /** The OIDC specification's example, key for key. */
    private static final String SERVICE_LIST = "{\"toolbar\":["
            + "{ \"service\": \"service1\", \"id\": \"2.169:160082454499\" },"
            + "{ \"service\": \"service2\", \"id\": \"2.169:160065063408\" } ] }";

    @Test
    @DisplayName("should read the developer guide's flat object, in the order received")
    void shouldReadFlatObject_whenToolbarIsBase64Json() {
        Map<String, String> entries = OneIdToolbarParser.parse(base64(FLAT));

        assertThat(entries).containsExactly(
                Map.entry("hub.url", "https://cms.ontariohealth.on.ca/fhir4/cms"),
                Map.entry("pcoi_url", "https://pcoi.viewlet.ehealthontario.ca"),
                Map.entry("FHIR_iss", "https://providergateway.ehelthontario.ca"));
    }

    @Test
    @DisplayName("should read the OIDC specification's service list as service name to id")
    void shouldReadServiceList_whenToolbarWrapsAList() {
        Map<String, String> entries = OneIdToolbarParser.parse(base64(SERVICE_LIST));

        assertThat(entries).containsExactly(
                Map.entry("service1", "2.169:160082454499"),
                Map.entry("service2", "2.169:160065063408"));
    }

    @Test
    @DisplayName("should read a wrapper around a flat object and keep the first value for a repeated key")
    void shouldReadWrappedObject_whenWrapperHoldsAnObject() {
        String wrapped = "{\"FHIR_iss\":\"https://first.example\","
                + "\"toolbar\":{\"FHIR_iss\":\"https://second.example\",\"pcoi_url\":\"https://pcoi.example\"}}";

        Map<String, String> entries = OneIdToolbarParser.parse(base64(wrapped));

        assertThat(entries).containsExactly(
                Map.entry("FHIR_iss", "https://first.example"),
                Map.entry("pcoi_url", "https://pcoi.example"));
    }

    @Test
    @DisplayName("should read URL-safe and unpadded Base64, surrounding whitespace, and a toolbar sent as a JSON object")
    void shouldReadToolbar_whenEncodingVaries() throws Exception {
        // ">>>???" starts on a three-byte boundary and encodes to "Pj4+Pz8/", so the standard and
        // URL-safe alphabets differ for this text.
        String json = "{\"k\":\">>>???\"}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        String urlSafe = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String standard = Base64.getEncoder().encodeToString(bytes);
        assertThat(urlSafe).isNotEqualTo(standard.replace("=", ""));

        assertThat(OneIdToolbarParser.parse(new TextNode(urlSafe))).containsOnlyKeys("k");
        assertThat(OneIdToolbarParser.parse(new TextNode("  " + standard + "\n"))).containsOnlyKeys("k");
        assertThat(OneIdToolbarParser.parse(MAPPER.readTree(FLAT))).hasSize(3);
    }

    @Test
    @DisplayName("should return no entries for an absent, null, non-text or non-object toolbar")
    void shouldReturnNoEntries_whenToolbarIsAbsentOrOfAnotherType() {
        assertThat(OneIdToolbarParser.parse(null)).isEmpty();
        assertThat(OneIdToolbarParser.parse(JsonNodeFactory.instance.nullNode())).isEmpty();
        assertThat(OneIdToolbarParser.parse(JsonNodeFactory.instance.numberNode(7))).isEmpty();
        assertThat(OneIdToolbarParser.parse(JsonNodeFactory.instance.arrayNode().add("x"))).isEmpty();
        assertThat(OneIdToolbarParser.parse(new TextNode("   "))).isEmpty();
    }

    @Test
    @DisplayName("should return no entries for text that is not Base64, not JSON, not an object, or has a duplicate key")
    void shouldReturnNoEntries_whenToolbarCannotBeRead() {
        assertThat(OneIdToolbarParser.parse(new TextNode("%%% not base64 %%%"))).isEmpty();
        assertThat(OneIdToolbarParser.parse(base64("not json"))).isEmpty();
        assertThat(OneIdToolbarParser.parse(base64("[\"a\",\"b\"]"))).isEmpty();
        assertThat(OneIdToolbarParser.parse(base64("{\"a\":\"1\",\"a\":\"2\"}"))).isEmpty();
        assertThat(OneIdToolbarParser.parse(base64("{\"a\":\"1\"} trailing"))).isEmpty();
        assertThat(OneIdToolbarParser.parse(base64("{}"))).isEmpty();
    }

    @Test
    @DisplayName("should ignore a toolbar longer than the limit")
    void shouldReturnNoEntries_whenToolbarIsTooLong() {
        String longValue = "x".repeat(OneIdToolbarParser.MAX_TOOLBAR_CHARS);

        assertThat(OneIdToolbarParser.parse(base64("{\"k\":\"" + longValue + "\"}"))).isEmpty();
    }

    @Test
    @DisplayName("should drop entries that are not text, are blank, are too long or hold control characters, and keep the rest")
    void shouldDropUnfitEntries_whenToolbarMixesGoodAndBad() {
        String json = "{"
                + "\"good\":\" https://ok.example \","
                + "\"number\":5,"
                + "\"object\":{\"x\":\"y\"},"
                + "\"blank\":\"   \","
                + "\"newline\":\"https://a.example\\nX-Injected: 1\","
                + "\"tab\":\"a\\tb\","
                + "\"" + "k".repeat(OneIdToolbarParser.MAX_KEY_CHARS + 1) + "\":\"v\","
                + "\"long\":\"" + "v".repeat(OneIdToolbarParser.MAX_VALUE_CHARS + 1) + "\","
                + "\"edge\":\"" + "v".repeat(OneIdToolbarParser.MAX_VALUE_CHARS) + "\"}";

        Map<String, String> entries = OneIdToolbarParser.parse(base64(json));

        assertThat(entries).containsOnlyKeys("good", "edge");
        assertThat(entries.get("good")).isEqualTo("https://ok.example");
        assertThat(entries.get("edge")).hasSize(OneIdToolbarParser.MAX_VALUE_CHARS);
    }

    @Test
    @DisplayName("should keep no more than the entry limit")
    void shouldCapEntries_whenToolbarHoldsTooMany() {
        StringBuilder json = new StringBuilder("{");
        for (int i = 0; i < OneIdToolbarParser.MAX_ENTRIES + 10; i++) {
            json.append(i == 0 ? "" : ",").append("\"k").append(i).append("\":\"v\"");
        }
        json.append('}');

        Map<String, String> entries = OneIdToolbarParser.parse(base64(json.toString()));

        assertThat(entries).hasSize(OneIdToolbarParser.MAX_ENTRIES).containsKey("k0")
                .doesNotContainKey("k" + OneIdToolbarParser.MAX_ENTRIES);
    }

    @Test
    @DisplayName("should skip service-list entries without a text service and id")
    void shouldSkipIncompleteServices_whenListEntriesAreMalformed() {
        String json = "{\"toolbar\":[\"text\",{\"service\":\"only-name\"},{\"id\":\"only-id\"},"
                + "{\"service\":7,\"id\":\"x\"},{\"service\":\"ok\",\"id\":\"1\"}]}";

        assertThat(OneIdToolbarParser.parse(base64(json))).containsExactly(Map.entry("ok", "1"));
    }

    @Test
    @DisplayName("should clean a single value: trimmed, and null when blank, too long or holding a control character")
    void shouldCleanValue_forInheritanceIdentifier() {
        assertThat(OneIdToolbarParser.cleanValue("  abc-123  ")).isEqualTo("abc-123");
        assertThat(OneIdToolbarParser.cleanValue(null)).isNull();
        assertThat(OneIdToolbarParser.cleanValue("  ")).isNull();
        assertThat(OneIdToolbarParser.cleanValue("a\r\nb")).isNull();
        assertThat(OneIdToolbarParser.cleanValue("v".repeat(OneIdToolbarParser.MAX_VALUE_CHARS + 1))).isNull();
    }

    // ---- looking values up ----

    @Test
    @DisplayName("should find a toolbar value by exact key first and otherwise ignoring case")
    void shouldFindToolbarValue_byConfiguredKey() {
        Map<String, String> toolbar = new LinkedHashMap<>();
        toolbar.put("pcoi_url", "https://pcoi.example");
        toolbar.put("FHIR_iss", "https://gateway.example");
        OneIdLaunchParameters parameters = new OneIdLaunchParameters(toolbar, null, null);

        // OntarioMD writes PCOI_url; the developer guide writes pcoi_url.
        assertThat(parameters.toolbarValue("PCOI_url")).contains("https://pcoi.example");
        assertThat(parameters.toolbarValue("pcoi_url")).contains("https://pcoi.example");
        assertThat(parameters.toolbarValue(" fhir_ISS ")).contains("https://gateway.example");
        assertThat(parameters.toolbarValue("hub.url")).isEmpty();
        assertThat(parameters.toolbarValue(null)).isEmpty();
        assertThat(parameters.toolbarValue(" ")).isEmpty();
    }

    @Test
    @DisplayName("should prefer the exact key, and answer nothing when keys differing only by case hold different values")
    void shouldAnswerNothing_whenCaseInsensitiveMatchIsAmbiguous() {
        Map<String, String> toolbar = new LinkedHashMap<>();
        toolbar.put("PCOI_url", "https://one.example");
        toolbar.put("pcoi_url", "https://two.example");
        toolbar.put("Hub.Url", "https://same.example");
        toolbar.put("hub.url", "https://same.example");
        OneIdLaunchParameters parameters = new OneIdLaunchParameters(toolbar, null, null);

        assertThat(parameters.toolbarValue("PCOI_url")).contains("https://one.example");
        assertThat(parameters.toolbarValue("pcoi_url")).contains("https://two.example");
        assertThat(parameters.toolbarValue("PCOI_URL")).isEmpty();
        assertThat(parameters.toolbarValue("HUB.URL")).contains("https://same.example");
    }

    @Test
    @DisplayName("should show no stored value in toString and normalise empty input")
    void shouldRedactToString_forLaunchParameters() {
        OneIdLaunchParameters parameters = new OneIdLaunchParameters(
                Map.of("FHIR_iss", "https://gateway.example"), "authz-secret-1", List.of("URP"));

        assertThat(parameters.toString())
                .doesNotContain("gateway.example").doesNotContain("authz-secret-1").doesNotContain("URP")
                .contains("toolbarEntries=1").contains("hasAuthzid=true").contains("ridCount=1");
        assertThat(parameters.isEmpty()).isFalse();
        assertThat(new OneIdLaunchParameters(null, "  ", null)).isEqualTo(OneIdLaunchParameters.EMPTY);
        assertThat(OneIdLaunchParameters.EMPTY.isEmpty()).isTrue();
        assertThat(OneIdLaunchParameters.EMPTY.withAuthzidIfAbsent("fallback").authzid()).isEqualTo("fallback");
        assertThat(parameters.withAuthzidIfAbsent("fallback").authzid()).isEqualTo("authz-secret-1");
        assertThat(parameters.withRid(List.of("a", "b")).rid()).containsExactly("a", "b");
    }

    private static JsonNode base64(String json) {
        return new TextNode(Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
    }
}
