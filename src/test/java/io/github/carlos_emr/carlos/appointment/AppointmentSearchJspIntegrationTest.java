/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.web.AppointmentSearchController;
import io.github.carlos_emr.carlos.appointment.web.NextAppointmentSearchHelper;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("integration")
@Tag("appointment")
@DisplayName("Window that searches for a free time")
class AppointmentSearchJspIntegrationTest {
    private static final LocalDate DAY = LocalDate.now().plusDays(3);

    private static JspRenderServer server;

    @BeforeAll
    static void startServer(@TempDir Path directory) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        Provider provider = new Provider("101");
        provider.setLastName("FAKE-O'Doc<b>");
        provider.setFirstName("Dana");
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of(provider));
        when(providers.getProvider("101")).thenReturn(provider);
        ScheduleTemplateCode code = new ScheduleTemplateCode();
        code.setCode('A');
        code.setDescription("Visit <i>");
        code.setDuration("30");
        ScheduleTemplateCodeDao codes = mock(ScheduleTemplateCodeDao.class);
        when(codes.findAll()).thenReturn(List.of(code));
        when(codes.getByCode('A')).thenReturn(code);
        ScheduleDate schedule = new ScheduleDate();
        schedule.setHour("fixture");
        ScheduleDateDao schedules = mock(ScheduleDateDao.class);
        when(schedules.findByProviderNoAndDate(anyString(), argThat(AppointmentSearchJspIntegrationTest::isTheDay)))
                .thenReturn(schedule);
        ScheduleTemplate template = new ScheduleTemplate();
        template.setTimecode("_".repeat(36) + "A".repeat(4) + "_".repeat(56)); // 09:00 to 10:00
        ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
        when(templates.find(any())).thenReturn(template);
        NextAppointmentSearchHelper search = new NextAppointmentSearchHelper(providers, schedules, templates, codes,
                mock(OscarAppointmentDao.class));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/appointment/appointmentsearch.jsp")
                .grantRole("doctor", "x", rights)
                .controller(AppointmentSearchController.class, () -> new AppointmentSearchController(providers, codes, search))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static boolean isTheDay(Date date) {
        return date != null && date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().equals(DAY);
    }

    @Test
    void shouldOfferTheProviderOfTheSchedule_whenTheWindowOpens() throws Exception {
        Document page = server.open("/appointment/appointmentsearch").parameter("provider_no", "101").render(request -> { }).assertOk()
                .document();

        assertThat(page.select("option[selected]").eachAttr("value")).containsExactly("101", "daily", "9", "17", "3");
        assertThat(page.select("#provider_no option").eachText()).contains("FAKE-O'Doc<b>, Dana");
        assertThat(page.select("#code option[value=A]").text()).isEqualTo("A - Visit <i>");
        assertThat(page.select("#startTime option").eachText()).hasSize(24).startsWith("00:00", "01:00").endsWith("23:00");
        assertThat(page.select("#endTime option").eachText()).hasSize(24).startsWith("01:00").endsWith("24:00");
        assertThat(page.select("table")).isEmpty();
    }

    @Test
    void shouldListTheFreeTimes_whenTheFormIsSent() throws Exception {
        Document form = server.open("/appointment/appointmentsearch").parameter("provider_no", "101").render(request -> { }).assertOk()
                .document();
        form.selectFirst("#dayOfWeek").select("option").removeAttr("selected");
        form.selectFirst("#dayOfWeek option[value=" + (DAY.getDayOfWeek().getValue() % 7 + 1) + "]").attr("selected", "");
        form.selectFirst("#numberOfResults").select("option").removeAttr("selected");
        form.selectFirst("#numberOfResults option[value=2]").attr("selected", "");

        Document page = server.press(form.selectFirst("button[type=submit]")).render(request -> { }).assertOk().document();

        assertThat(page.select("script[src*='/js/appointment/appointmentsearch.js'][integrity][defer]")).hasSize(1);
        assertThat(page.selectFirst("table[data-add-url]").attr("data-add-url"))
                .isEqualTo("/carlos/appointment/addappointment");
        assertThat(page.select("tr[data-on-click='appointmentsearch.selectSlot']").eachText())
                .containsExactly(DAY + " 09:00 FAKE-O'Doc<b>, Dana", DAY + " 09:15 FAKE-O'Doc<b>, Dana");
        var firstSlot = page.selectFirst("tr[data-on-click='appointmentsearch.selectSlot']");
        assertThat(firstSlot.attr("data-provider-no")).isEqualTo("101");
        assertThat(firstSlot.attr("data-year")).isEqualTo("%1$tY".formatted(DAY));
        assertThat(firstSlot.attr("data-month")).isEqualTo("%1$tm".formatted(DAY));
        assertThat(firstSlot.attr("data-day")).isEqualTo("%1$td".formatted(DAY));
        assertThat(firstSlot.attr("data-start-time")).isEqualTo("09:00");
        assertThat(firstSlot.attr("data-end-time")).isEqualTo("09:29");
        assertThat(firstSlot.attr("data-duration")).isEqualTo("30");
        assertThat(page.select("#dayOfWeek option[selected]").attr("value")).isEqualTo(String.valueOf(DAY.getDayOfWeek().getValue() % 7 + 1));
        assertThat(page.select("#numberOfResults option[selected]").attr("value")).isEqualTo("2");
    }
}
