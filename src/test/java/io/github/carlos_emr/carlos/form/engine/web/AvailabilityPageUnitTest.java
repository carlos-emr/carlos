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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Kind;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Line;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReportLoader;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.web.AvailabilityPage.Column;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** {@code form/nativeHandlers} and {@code form/nativeHandlersExport}: who may read the report, which lines it shows, and the CSV file. */
@Tag("unit")
class AvailabilityPageUnitTest {
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 1, 2, 3, 4, 5);
    private final AvailabilityReportLoader reports = mock(AvailabilityReportLoader.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private Exchange exchange;

    private static Line line(Kind kind, String label, String state, boolean attention, Long records, LocalDateTime saved) {
        return new Line(kind, label, label.toLowerCase(Locale.ROOT), kind == Kind.FORM ? "1.0.0" : null, kind == Kind.FORM ? "active" : null, false, state,
                attention, records, saved, null, null);
    }

    @BeforeEach
    void setUp() {
        lines(line(Kind.SOURCE, "Beta", "MISSING", true, 7L, CREATED), line(Kind.SYSTEM, "Delta", "STORAGE_UNAVAILABLE", true, null, null),
                line(Kind.FORM, "alpha", "AVAILABLE", false, 12L, CREATED.minusDays(1)), line(Kind.SOURCE, "Gamma", "EMPTY", false, 0L, null));
        when(security.hasPrivilege(WebFixture.USER, "_admin.eform", "r", null)).thenReturn(true);
    }

    private void lines(Line... lines) {
        when(reports.load(anyBoolean())).thenReturn(new AvailabilityReport("one", CREATED, List.of(lines)));
    }

    private String ask(String... parameters) throws Exception {
        return answer("/form/nativeHandlers", "show", parameters);
    }

    private String answer(String address, String handler, String... parameters) throws Exception {
        exchange = Exchange.get(address, parameters);
        return PageRequests.answer(new NativeHandlersController(reports), handler, security, exchange.request, exchange.response);
    }

    private AvailabilityPage page(String... parameters) throws Exception {
        assertThat(ask(parameters)).isEqualTo("form/engine/handlers");
        return (AvailabilityPage) exchange.request.getAttribute("page");
    }

    @Test
    void shouldAlwaysCountRecords_whenTheChartDoesNotShowThem() throws Exception {
        assertThat(page().notListed()).isZero();

        lines(line(Kind.SOURCE, "Beta", "MISSING", true, 7L, CREATED), line(Kind.SOURCE, "Old", "NOT_LISTED", false, 4L, CREATED),
                line(Kind.SOURCE, "Older", "NOT_LISTED", false, 5L, CREATED));

        assertThat(labels(page())).containsExactly("Beta");
        assertThat(page().notListed()).isEqualTo(9);
        assertThat(page().notListedUrl()).isEqualTo("/form/nativeHandlers?show=all&state=NOT_LISTED");
        assertThat(labels(page("show", "all", "state", "NOT_LISTED"))).containsExactly("Old", "Older");
    }

    private static List<String> labels(AvailabilityPage page) {
        return page.lines().stream().map(Line::label).toList();
    }

    @ParameterizedTest
    @CsvSource({"_admin,r,true", "_admin.eform,r,true", "_admin,w,false", "_form,r,false", "_admin.reporting,r,false"})
    void shouldNeedTheRightsOfTheMenu_toReadTheReport(String object, String right, boolean allowed) throws Exception {
        when(security.hasPrivilege(WebFixture.USER, "_admin.eform", "r", null)).thenReturn(false);
        when(security.hasPrivilege(WebFixture.USER, object, right, null)).thenReturn(true);

        if (allowed) {
            assertThat(ask()).isEqualTo("form/engine/handlers");
            assertThat(answer("/form/nativeHandlersExport", "export")).isNull();
            assertThat(exchange.response.getContentAsByteArray()).isNotEmpty();
        } else {
            assertThatThrownBy(this::ask).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_admin)");
            assertThatThrownBy(() -> answer("/form/nativeHandlersExport", "export")).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            verifyNoInteractions(reports);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldRefuseOtherMethods_withoutReading(String method) throws Exception {
        for (String handler : List.of("show", "export")) {
            exchange = Exchange.get("/form/x");
            exchange.request.setMethod(method);

            DeclaredMethods.refuse(new NativeHandlersController(reports), handler, exchange.request, exchange.response);
            assertThat(exchange.response.getStatus()).isEqualTo(405);
        }
        verifyNoInteractions(reports, security);
    }

    @Test
    void shouldStartWithWhatNeedsAttention_whenNothingIsChosen() throws Exception {
        AvailabilityPage page = page();

        assertThat(labels(page)).containsExactly("Beta", "Delta");
        assertThat(page.attention()).isEqualTo(2);
        assertThat(page.created()).isEqualTo("2026-01-02 03:04");
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(exchange.response.getHeader("Content-Security-Policy")).contains("script-src 'self'").doesNotContain("unsafe-inline");
    }

    @Test
    void shouldShowEverything_whenNothingNeedsAttention() throws Exception {
        lines(line(Kind.FORM, "alpha", "AVAILABLE", false, 1L, CREATED));

        assertThat(labels(page())).containsExactly("alpha");
        assertThat(labels(page("show", "attention"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"SOURCE,-,-,Beta;Gamma", "-,EMPTY,-,Gamma", "-,-,aLPHA,alpha", "-,-,1.0,alpha", "SOURCE,MISSING,bet,Beta", "FORM,MISSING,-,''",
            "nonsense,-,-,Beta;Delta;alpha;Gamma", "-,<script>,-,''"})
    void shouldChooseLines_byKindStateAndText(String kind, String state, String text, String expected) throws Exception {
        var parameters = new ArrayList<>(List.of("show", "all"));
        if (kind != null) parameters.addAll(List.of("kind", kind));
        if (state != null) parameters.addAll(List.of("state", state));
        if (text != null) parameters.addAll(List.of("text", text));

        assertThat(String.join(";", labels(page(parameters.toArray(String[]::new))))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"LABEL,asc,alpha;Beta;Delta;Gamma", "LABEL,desc,Gamma;Delta;Beta;alpha", "RECORDS,desc,alpha;Beta;Gamma;Delta", "RECORDS,asc,Delta;Gamma;Beta;alpha",
            "LAST_SAVED,desc,Beta;alpha;Delta;Gamma", "KIND,asc,alpha;Beta;Gamma;Delta", "nonsense,asc,Beta;Delta;alpha;Gamma"})
    void shouldSortLines_byColumn(String column, String order, String expected) throws Exception {
        assertThat(String.join(";", labels(page("show", "all", "sort", column, "order", order)))).isEqualTo(expected);
    }

    @Test
    void shouldKeepTheChoice_inEveryAddress() throws Exception {
        AvailabilityPage page = page("show", "all", "kind", "SOURCE", "state", "MISSING", "text", " a&b=\"é ", "sort", "RECORDS", "order", "desc");
        String chosen = "&kind=SOURCE&state=MISSING&text=a%26b%3D%22%C3%A9";

        assertThat(page.sortUrl(Column.RECORDS)).isEqualTo("/form/nativeHandlers?show=all" + chosen + "&sort=RECORDS&order=asc");
        assertThat(page.sortUrl(Column.LABEL)).isEqualTo("/form/nativeHandlers?show=all" + chosen + "&sort=LABEL&order=asc");
        assertThat(page.sortUrl(Column.LAST_SAVED)).endsWith("&sort=LAST_SAVED&order=desc");
        assertThat(page.showUrl(false)).isEqualTo("/form/nativeHandlers?show=attention" + chosen + "&sort=RECORDS&order=desc");
        assertThat(page.csvUrl()).isEqualTo("/form/nativeHandlersExport?show=all" + chosen + "&sort=RECORDS&order=desc");
        assertThat(page.sorted(Column.RECORDS)).isEqualTo("descending");
        assertThat(page.sorted(Column.LABEL)).isEqualTo("none");
    }

    @Test
    void shouldCountAgain_onlyWhenAsked() throws Exception {
        page("again", "false");
        verify(reports, never()).load(true);
        assertThat(page().againUrl()).endsWith("&again=true");
        page("again", "true");
        verify(reports).load(true);
    }

    @Test
    void shouldSendTheChosenLines_asCsv() throws Exception {
        lines(new Line(Kind.FORM, "=HYPERLINK(\"x\")", "one, \"two\"", "1.0.0", "history", true, "INVALID", true, 3L, CREATED, null, "line\nbreak"),
                line(Kind.FORM, "alpha", "AVAILABLE", false, null, null));

        assertThat(answer("/form/nativeHandlersExport", "export", "show", "attention")).isNull();

        byte[] sent = exchange.response.getContentAsByteArray();
        assertThat(exchange.response.getContentType()).isEqualTo("text/csv;charset=UTF-8");
        assertThat(exchange.response.getContentLength()).isEqualTo(sent.length);
        assertThat(exchange.response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"forms-2026-01-02.csv\"");
        String text = new String(sent, StandardCharsets.UTF_8);
        assertThat(text).startsWith("\uFEFFKind,Name,Key,Release,Use,Required,State,Needs attention,Saved records,Last saved,Opened by,Detail,What to do\r\n");
        var rows = CSVFormat.EXCEL.parse(new StringReader(text)).getRecords();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(1).toList()).containsExactly("Installed form", "\t=HYPERLINK(\"x\")", "one, \"two\"", "1.0.0", "Saved records only", "Yes", "Faulty package",
                "Yes", "3", "2026-01-02 03:04", "", "line\nbreak", "Install a corrected release of this form. Saved records of this release are kept and open again when the new release is installed for them (--opens)."
                        + " The command \"carlos-ctl forms status\" names the release and the whole command.");
    }

    /** A missing text would break the CSV file and show a key on the page. */
    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    void shouldHaveATextInEveryLanguage_forEveryStateAndColumn(String language) throws Exception {
        var texts = PageTexts.bundle(Locale.forLanguageTag(language));
        assertThat(texts.getLocale().toLanguageTag()).isEqualTo(language);
        var states = new ArrayList<>(List.of("UNUSED", "EMPTY", "BUILT_IN", "UNDESCRIBED", "NOT_PRESENT", "NOT_APPLIED", "NOT_LISTED", "SHOWN_AGAIN", "PENDING", "SENT", "FAILED"));
        for (HandlerState state : HandlerState.values()) states.add(state.name());
        var lines = new ArrayList<Line>();
        for (String state : states) lines.add(new Line(Kind.SOURCE, "a", "a", null, "active", false, state, true, 1L, null, null, null));
        for (Kind kind : Kind.values()) lines.add(new Line(kind, "a", "a", null, "revoked", true, "MISSING", true, 1L, null, null, null));
        lines(lines.toArray(Line[]::new));

        AvailabilityPage page = page("show", "all");
        String csv = page.csv(texts);

        assertThat(CSVFormat.EXCEL.parse(new StringReader(csv)).getRecords()).hasSize(lines.size() + 1).allSatisfy(row -> assertThat(row.size()).isEqualTo(13));
        for (Column column : Column.values()) assertThat(texts.getString("form.engine.report.column." + column)).isNotBlank();
    }
}
