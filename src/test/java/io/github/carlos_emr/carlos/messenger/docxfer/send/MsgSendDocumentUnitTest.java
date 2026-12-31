/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.messenger.docxfer.send;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("messenger")
@DisplayName("Items of a chart that go out with a message")
class MsgSendDocumentUnitTest {

    private static String keep(String tables, String... ticked) {
        return MsgCommxml.toXML(new MsgSendDocument().keep("<root>" + tables + "</root>", Set.of(ticked)));
    }

    @Test
    void shouldRemoveAnItem_whoseNumberIsOnlyTheEndOfATickedOne() {
        String kept = keep("<table><item itemId=\"1\">FAKE a</item><item itemId=\"11\">FAKE b</item></table>", "11");

        assertThat(kept).contains("itemId=\"11\"").doesNotContain("itemId=\"1\"");
    }

    @Test
    void shouldRemoveEachTable_whenNoItemIsLeftInIt() {
        String kept = keep("<table name=\"a\"><item itemId=\"1\"/></table><table name=\"b\"><item itemId=\"2\"/></table>"
                + "<table name=\"c\"><item itemId=\"3\"/></table>", "3");

        assertThat(kept).contains("name=\"c\"").doesNotContain("name=\"a\"", "name=\"b\"");
    }

    @Test
    void shouldKeepAnItemThatCannotBeRemoved_whenItIsNotTicked() {
        assertThat(keep("<table><item itemId=\"1\" removable=\"false\"/><item itemId=\"2\" removable=\"true\"/></table>"))
                .contains("itemId=\"1\"").doesNotContain("itemId=\"2\"");
    }
}
