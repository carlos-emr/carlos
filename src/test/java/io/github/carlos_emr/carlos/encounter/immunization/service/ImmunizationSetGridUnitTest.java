/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.immunization.service;

import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetGrid.Row;
import io.github.carlos_emr.carlos.util.UtilXML;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prevention")
class ImmunizationSetGridUnitTest {

    @Test
    void shouldReadHeadingsRowsAndTicks_inTheOrderOfTheGrid() {
        ImmunizationSetGrid grid = ImmunizationSetGrid.of(Map.of(
                "heading0D2", " 4 mo ", "heading0D1", "2\nmo",
                "immunization2D0", "FAKE B", "immunization1D0", " FAKE A",
                "yearAge1D2", "on", "yearAge1D1", "on", "yearAge2D2", "on")::get);

        assertThat(grid).isEqualTo(new ImmunizationSetGrid(List.of("2<br>mo", "4 mo"),
                List.of(new Row("FAKE A", List.of(1, 2)), new Row("FAKE B", List.of(2)))));
    }

    @Test
    void shouldCountColumnsAsNumbers_whenThereAreMoreThanNine() {
        Map<String, String> fields = new HashMap<>(Map.of("immunization1D0", "FAKE A"));
        IntStream.rangeClosed(1, 11).forEach(column -> fields.put("heading0D" + column, "FAKE " + column));
        List.of(2, 10, 11).forEach(column -> fields.put("yearAge1D" + column, "on"));

        ImmunizationSetGrid grid = ImmunizationSetGrid.of(fields::get);

        assertThat(grid.headings()).hasSize(11).endsWith("FAKE 10", "FAKE 11");
        assertThat(grid.rows()).containsExactly(new Row("FAKE A", List.of(2, 10, 11)));
    }

    @Test
    void shouldLeaveOutWhatThePageDoesNotSend_withoutFailing() {
        assertThat(ImmunizationSetGrid.of(Map.of("heading0D2", "alone", "yearAge7D7", "on", "immunizationXDY", "?")::get))
                .isEqualTo(new ImmunizationSetGrid(List.of(), List.of()));
    }

    /** The schedules of patients hold copies of this text. */
    @Test
    void shouldWriteTheStoredForm_ofTheSet() {
        ImmunizationSetGrid grid = new ImmunizationSetGrid(List.of("2 mo", "4 mo"),
                List.of(new Row("FAKE A & B", List.of(1, 2)), new Row("", List.of())));

        assertThat(UtilXML.toXML(grid.toXml("FAKE \"set\""))).endsWith("<immunizationSet headers=\"true\""
                + " name=\"FAKE &#34;set&#34;\"><columnList><column name=\"2 mo\"/><column name=\"4 mo\"/></columnList>"
                + "<rowList><row name=\"FAKE A &amp; B\"><cell index=\"1\"/><cell index=\"2\"/></row><row name=\"\"/></rowList>"
                + "</immunizationSet>");
        assertThat(UtilXML.toXML(new ImmunizationSetGrid(List.of(), List.of()).toXml("FAKE")))
                .endsWith("<immunizationSet headers=\"false\" name=\"FAKE\"><rowList/></immunizationSet>");
    }
}
