/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Rules for the reports of a package")
class ReportCompilerUnitTest {
    private static final String PLOT = "{'chart': {'x': {'type': '%s', 'min': %s, 'max': %s, 'from': 100, 'to': 300}, 'y': {'min': 0, 'max': 50, 'from': 400, 'to': 200},"
            + " 'outside': [{'area': [[%s, 0], [%s, 50], [%s, 50]]}], 'series': [{'points': [{'x': %s, 'y': 5}]}]}}";
    @TempDir
    private Path folder;

    private void compile(SamplePackage form) throws SpecException {
        form.write(folder);
        SamplePackage.compiler().compile(folder);
    }

    private SpecException refused(SamplePackage form) {
        return catchThrowableOfType(SpecException.class, () -> compile(form));
    }

    private static SamplePackage plot(String type, String min, String max, String corner) {
        String x = type.equals("date") ? "{'item': 'measuredOn'}" : "5";
        return SamplePackage.of("shape-map").set("reports", "/plots", PLOT.formatted(type, min, max, corner, corner, corner, x))
                .set("reports", "/reports/map/sheets/0/marks/-", "{'kind': 'plot', 'plot': 'chart'}");
    }

    @Test
    void shouldAcceptListedAnswer_withSheetsOfTheReport() throws Exception {
        compile(SamplePackage.of("shape-map").set("reports", "/reports/map/unplaced/0/sheets", "['front']"));
    }

    @Test
    void shouldRefuseListedAnswer_whenItsSheetIsUnknown() {
        // A misspelt sheet would hide the answer from every report.
        assertThat(refused(SamplePackage.of("shape-map").set("reports", "/reports/map/unplaced/0/sheets", "['frnt']"))).hasMessageContaining("frnt")
                .extracting(SpecException::pointer).isEqualTo("/reports/map/unplaced/0/sheets/0");
    }

    @Test
    void shouldRefuseDefaultSelection_thatTheReportDoesNotHave() {
        assertThat(refused(SamplePackage.of("shape-map").set("reports", "/reports/map/defaultSelection", "'frnt'"))).hasMessageContaining("frnt")
                .extracting(SpecException::pointer).isEqualTo("/reports/map/defaultSelection");
    }

    /** A row of the chart is no answer of the form, so nobody would miss its tick behind the form. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {
        "{'kind': 'mark', 'when': {'eq': [{'var': 'row', 'field': 'value'}, '1']}, 'x': 60, 'y': 50} | ",
        "{'kind': 'box', 'when': {'eq': [{'var': 'row', 'field': 'value'}, '1']}, 'x': 60, 'y': 50, 'width': 9, 'height': 9} | ",
        "{'kind': 'caption', 'text': 'high', 'when': {'eq': [{'var': 'row', 'field': 'value'}, '1']}, 'x': 60, 'y': 50} | accepted",
        "{'kind': 'line', 'x': 60, 'y': 50, 'x2': 69, 'y2': 50} | accepted",
    })
    void shouldRefuseTickOfARow_thatCanGoOnBehindTheForm(String mark, String accepted) throws Exception {
        String rows = "{'kind': 'rows', 'from': {'result': 'earlierLengths'}, 'step': 9, %s'marks': [{'kind': 'text', 'value': {'var': 'row', 'field': 'value'}, 'x': 9, 'y': 50}, " + mark + "]}";
        var goesOn = SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/0", rows.formatted(""));
        if (accepted == null) assertThat(refused(goesOn)).hasMessageContaining("overflow").extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/0/marks/1");
        else compile(goesOn);
        compile(SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/0", rows.formatted("'overflow': 'refuse', ")));
    }

    @Test
    void shouldAcceptDates_onADateAxis() throws Exception {
        compile(plot("date", "'2026-01-01'", "'2026-12-31'", "'2026-02-28'"));
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {
        "decimal | '2026-01-01' | 10 | 1 | /plots/chart/x/min",
        "decimal | 0 | 10 | '2026-01-01' | /plots/chart/outside/0/area/0/0",
        "date | '2026-01-01' | '2026-02-30' | 1 | /plots/chart/x/max",
        "date | '2026-01-01' | '2026-01-01' | 1 | /plots/chart/x",
    })
    void shouldRefuseAxis_withAnEndThatHasNoPlace(String type, String min, String max, String corner, String pointer) {
        assertThat(refused(plot(type, min, max, corner))).extracting(SpecException::pointer).isEqualTo(pointer);
    }
}
