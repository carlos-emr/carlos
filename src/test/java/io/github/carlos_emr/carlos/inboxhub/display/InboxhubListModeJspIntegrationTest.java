/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.inboxhub.display;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the rows that the inbox list adds to its table. */
@Tag("integration")
@Tag("lab")
class InboxhubListModeJspIntegrationTest {

    private static final String LIST = "/WEB-INF/jsp/web/inboxhub/InboxhubListMode.jsp";
    private static final int DATE_COLUMN = 5;

    /** DataTables sorts by the attribute, and takes it for the whole column only when the first row has it. */
    @Test
    void shouldSortEveryRowByAFullDate_whenAHospitalReportShowsLess(@TempDir Path directory) throws Exception {
        List<LabResultData> rows = List.of(row("HRM", "Unknown date", "2026-12-23 20:46:18"),
                row("HL7", "2026-12-20 08:00:00", "2026-12-20 08:00:00"), row("HRM", "2018", "2018-01-01 00:00:00"));

        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(LIST).start()) {
            Document page = Document.createShell("");
            page.body().append("<table><tbody>" + server.render(LIST, request -> {
                request.setAttribute("page", 2);
                request.setAttribute("labDocs", rows);
                request.setAttribute("unreadMarkers", List.of("*", "", "*"));
                request.setAttribute("labLinks", List.of("/a", "/b", "/c"));
            }).assertOk().body() + "</tbody></table>");

            assertThat(page.select("tr td:nth-child(2) a")).extracting(Element::text)
                    .containsExactly("*FAKE-HRM", "FAKE-HL7", "*FAKE-HRM");
            List<Element> dates = page.select("tr").stream().map(row -> row.child(DATE_COLUMN)).toList();
            assertThat(dates).extracting(Element::text).containsExactly("Unknown date", "2026-12-20 08:00:00", "2018");
            assertThat(dates).extracting(cell -> cell.attr("data-order"))
                    .containsExactly("2026-12-23 20:46:18", "2026-12-20 08:00:00", "2018-01-01 00:00:00");
        }
    }

    private static LabResultData row(String type, String shown, String order) {
        LabResultData row = mock(LabResultData.class);
        row.labType = type;
        when(row.getLabType()).thenReturn(type);
        when(row.getPatientName()).thenReturn("FAKE-" + type);
        when(row.getDateTime()).thenReturn(shown);
        when(row.getDateTimeOrder()).thenReturn(order);
        return row;
    }
}
