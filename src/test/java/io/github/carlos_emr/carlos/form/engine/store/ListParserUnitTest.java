/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.store.ListParser.Property;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Lists that earlier programs have kept as JSON text. All medicines are FAKE. */
@Tag("unit")
class ListParserUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static Property text(String text) {
        return new Property(text, false);
    }

    private static Map<String, Property> row(Object... parts) {
        var row = new LinkedHashMap<String, Property>();
        for (int i = 0; i < parts.length; i += 2) row.put((String) parts[i], parts[i + 1] instanceof Property property ? property : text((String) parts[i + 1]));
        return row;
    }

    @Test
    void shouldKeepOrderAndEveryKind_ofProperties() {
        var content = ListParser.read("""
                [{"what":"FAKE b","how":"","why":null}, {"what":"é \\u4e2d \\"q\\" \\n","count":1.50,"big":12345678901234567890,"exp":1e3,"yes":true,"no":false},{}]""", null).orElseThrow();

        assertThat(content.around()).isEmpty();
        assertThat(content.rows()).containsExactly(row("what", "FAKE b", "how", "", "why", null),
                row("what", "é \u4e2d \"q\" \n", "count", "1.50", "big", "12345678901234567890", "exp", "1e3", "yes", "true", "no", "false"), Map.of());
        assertThat(content.rows().get(1).keySet()).containsExactly("what", "count", "big", "exp", "yes", "no");
    }

    /** The first form of the list of allergies has a date as an object with the time zone of that day. */
    @Test
    void shouldKeepStoredCharacters_ofObjectInProperty() {
        String date = "{ \"time\" : 1.0 , \"zone\":[ 1, \"]}\" ] }";
        // Longer than one buffer of the parser, so that places are counted across several of them.
        String filler = "x\u00e9\\n".repeat(20_000);
        var content = ListParser.read("[{\"a\":\"" + filler + "\",\"day\":  " + date + "  ,\"list\":[],\"b\":\"" + filler + "\"},{\"day\":" + date + "}]", null).orElseThrow();

        assertThat(content.rows()).containsExactly(row("a", "x\u00e9\n".repeat(20_000), "day", new Property(date, true), "list", new Property("[]", true), "b", "x\u00e9\n".repeat(20_000)),
                row("day", new Property(date, true)));
    }

    @Test
    void shouldReadList_insideObject() {
        var content = ListParser.read("{\"version\":1,\"providerNo\":\"007\",\"drugs\":[{\"what\":\"FAKE\"}],\"more\":{\"drugs\":[]}}", "drugs").orElseThrow();
        assertThat(content.rows()).containsExactly(row("what", "FAKE"));
        assertThat(content.around()).isEqualTo(row("version", "1", "providerNo", "007", "more", new Property("{\"drugs\":[]}", true)));
        assertThat(ListParser.read("[{\"what\":\"FAKE\"}]", "drugs").orElseThrow().rows()).isEqualTo(content.rows());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "[]", " [ ] ", "{\"drugs\":[]}"})
    void shouldHaveNoRows_forEmptyList(String stored) {
        assertThat(ListParser.read(stored, "drugs").orElseThrow().rows()).isEmpty();
    }

    /** Nothing of such a text may look like a shorter list. */
    @ParameterizedTest
    @ValueSource(strings = {" ", "null", "FAKE medicine", "{}", "{\"other\":[]}", "{\"drugs\":null}", "{\"drugs\":{}}", "\"[]\"", "7", "[null]", "[[]]", "[\"FAKE\"]", "[{\"what\":\"FAKE\"},7]",
            "[{\"what\":\"FAKE\"}", "[{\"what\":\"FAKE\"},", "[{\"what\":\"FAKE\"},]", "[{\"what\":\"FAKE\",}]", "[{\"what\":\"FAKE\"}]]", "[{\"what\":\"FAKE\"}] x", "[][]", "[{\"what\":\"FAKE\",\"what\":\"other\"}]",
            "{\"drugs\":[],\"drugs\":[]}", "[{what:\"FAKE\"}]", "[{'what':'FAKE'}]", "[{\"what\":NaN}]", "[{\"what\":01}]", "[{\"what\":\"a\tb\"}]", "[{\"what\":\"\\ud83d\"}]", "[{\"\\ud83d\":\"FAKE\"}]",
            "[{\"what\":\"\\x\"}]", "/* x */ []", "\ufeff[]", "[{\"what\":}]", "[{\"day\":{\"a\":1]}]"})
    void shouldRefuseWholeText_whenItIsNoSuchList(String stored) {
        assertThat(ListParser.read(stored, "drugs")).isEmpty();
    }

    @Test
    void shouldRefuseObject_whenPackageNamesNoProperty() {
        assertThat(ListParser.read("{\"drugs\":[]}", null)).isEmpty();
    }

    /** The columns of the known programs hold bytes. A clinic can have some that were written with another character set. */
    @Test
    void shouldReadOnlyUtf8_fromBytes() {
        assertThat(ListParser.read("[{\"what\":\"é \u4e2d\"}]".getBytes(StandardCharsets.UTF_8), null).orElseThrow().rows()).containsExactly(row("what", "é \u4e2d"));
        byte[] latin = "[{\"what\":\"é\"}]".getBytes(StandardCharsets.ISO_8859_1);
        assertThat(ListParser.read(latin, null)).isEmpty();
        assertThat(ListParser.printable(latin)).isEqualTo("[{\"what\":\"\\xE9\"}]");
        assertThat(ListParser.printable("é \u4e2d \ud83d\ude00".getBytes(StandardCharsets.UTF_8))).isEqualTo("é \u4e2d \ud83d\ude00");
        assertThat(ListParser.printable(new byte[] {(byte) 0xE4, (byte) 0xB8})).isEqualTo("\\xE4\\xB8");
        assertThat(ListParser.read(new byte[0], null).orElseThrow().rows()).isEmpty();
    }

    private static Stream<Arguments> storedLists() throws IOException {
        try (var input = ListParserUnitTest.class.getResourceAsStream("/native-forms/store/stored-lists.json")) {
            return JSON.readTree(input).get("rows").valueStream().flatMap(row -> Stream.of("drugs", "allergies")
                    .map(column -> Arguments.of(row.get("name").textValue(), column, row.get(column).get("base64").textValue(), row.get(column).get("expected").textValue())));
        }
    }

    /** Lists as OSCAR 19 and earlier releases of CARLOS wrote them, and the same ones damaged. A general JSON reader says what is in them. */
    @ParameterizedTest(name = "{0}, {1}")
    @MethodSource("storedLists")
    void shouldReadLists_ofTheKnownPrograms(String name, String column, String base64, String expected) throws IOException {
        byte[] stored = base64 == null ? null : Base64.getDecoder().decode(base64);
        String at = column.equals("drugs") ? "drugs" : null;

        var found = stored == null ? ListParser.read((String) null, at) : ListParser.read(stored, at);

        assertThat(found.isPresent()).isEqualTo(!expected.equals("unreadable"));
        if (found.isEmpty()) return;
        assertThat(found.get().rows().isEmpty()).isEqualTo(expected.equals("empty"));
        if (stored == null || stored.length == 0) return;
        JsonNode tree = JSON.readTree(stored);
        if (tree.isObject()) {
            JsonNode list = ((ObjectNode) tree).remove(at);
            assertSame(tree, found.get().around());
            tree = list;
        }
        assertThat(found.get().rows()).hasSize(tree.size());
        for (int i = 0; i < tree.size(); i++) assertSame(tree.get(i), found.get().rows().get(i));
    }

    private static void assertSame(JsonNode object, Map<String, Property> found) throws IOException {
        assertThat(found).containsOnlyKeys(object.properties().stream().map(Map.Entry::getKey).toList());
        for (var property : object.properties()) {
            var value = property.getValue();
            var read = found.get(property.getKey());
            assertThat(read.structure()).isEqualTo(value.isContainerNode());
            if (value.isTextual() || value.isNull()) assertThat(read.text()).isEqualTo(value.textValue());
            else assertThat(JSON.readTree(read.text())).isEqualTo(value);
        }
    }

    /** Neither depth nor length nor the number of parts may cost more than the limit. */
    @Test
    void shouldRefuse_beyondTheLimits() {
        int depth = ListParser.MAX_DEPTH - 2;
        assertThat(ListParser.read("[{\"a\":" + "[".repeat(depth) + "]".repeat(depth) + "}]", null)).isPresent();
        assertThat(ListParser.read("[{\"a\":" + "[".repeat(depth + 1) + "]".repeat(depth + 1) + "}]", null)).isEmpty();
        assertThat(ListParser.read("[{\"a\":" + "[".repeat(500_000), null)).isEmpty();
        assertThat(ListParser.read("[" + "{},".repeat(300_000) + "{}]", null)).isEmpty();
        String full = "[{\"a\":\"" + "x".repeat(ListParser.MAX_CHARACTERS - 10) + "\"}]";
        assertThat(full).hasSize(ListParser.MAX_CHARACTERS);
        assertThat(ListParser.read(full, null).orElseThrow().rows()).hasSize(1);
        assertThat(ListParser.read(full + " ", null)).isEmpty();
        assertThat(ListParser.read("[{\"a\":" + "1".repeat(2_000) + "}]", null)).isEmpty();
    }
}
