/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.calendar;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@DisplayName("Calendar window")
class CalendarPopupJspIntegrationTest {

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/calendar/oscarCalendarPopup.jsp")
                .controller(CalendarPopupController.class, CalendarPopupController::new)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldShowTheNextMonth_whenItsLinkIsFollowed() throws Exception {
        Document december = open("?year=2026&month=12&type=caisi&openerForm=fakeForm&openerElement=fake.day");
        Document january = open(december.select("a[href*='delta=1&']").attr("href").replaceFirst("^[^?]*", ""));

        assertThat(january.select("span.title").text()).isEqualTo("2027-1");
        assertThat(january.select("table[border=1] tr").get(1).children()).extracting(Element::text).as("Sunday to Saturday")
                .containsExactly("", "", "", "", "", "1", "2");
        assertThat(january.select("table[border=1] a")).hasSize(31);
        assertThat(january.select("table[border=1] a").last().attr("onclick"))
                .isEqualTo("typeCaisiDate('fakeForm','fake.day',2027,1,31)");
    }

    /** The type says which field gets the day. One that is unknown or missing means the service date. */
    @ParameterizedTest
    @CsvSource({"'&type=admission',typeInDate", "'&type=other',typeSrvDate", "'',typeSrvDate"})
    void shouldPutTheDay_intoTheFieldOfItsType(String type, String function) throws Exception {
        assertThat(open("?year=2026&month=2" + type).select("table[border=1] a").first().attr("onclick"))
                .isEqualTo(function + "(2026,2,1)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?year=2026", "?month=2", "?year=2026&month=February", "?year=2026&month=2&delta=x"})
    void shouldAnswer400_whenTheMonthIsMissingOrUnreadable(String query) throws Exception {
        assertThat(server.open("/calendar/oscarCalendarPopup" + query).render(request -> { }).status()).isEqualTo(400);
    }

    private static Document open(String query) throws Exception {
        return server.open("/calendar/oscarCalendarPopup" + query).render(request -> { }).assertOk().document();
    }
}
