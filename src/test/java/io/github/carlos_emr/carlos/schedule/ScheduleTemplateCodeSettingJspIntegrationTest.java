/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule;

import static io.github.carlos_emr.carlos.test.web.JspRenderServer.CONTEXT_PATH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateCodeService;
import io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateCodeSettingController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The window for the letters that stand for a kind of appointment in the day templates. */
@Tag("integration")
@Tag("schedule")
@DisplayName("Template code window")
class ScheduleTemplateCodeSettingJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/schedule/scheduletemplatecodesetting.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        ScheduleTemplateCode code = new ScheduleTemplateCode();
        code.setCode('Q');
        code.setDescription("FAKE <quick>");
        code.setDuration("15");
        code.setColor("EED2EE");
        code.setConfirm("Wk");
        code.setBookinglimit(3);
        ScheduleTemplateCodeDao codes = mock(ScheduleTemplateCodeDao.class);
        when(codes.findAll()).thenAnswer(_ -> new ArrayList<>(List.of(code)));
        when(codes.findByCode("Q")).thenReturn(code);
        server = JspRenderServer.builder(directory).jsp(PAGE).bean(SecurityInfoManager.class, rights)
                .controller(ScheduleTemplateCodeSettingController.class,
                        () -> new ScheduleTemplateCodeSettingController(codes, new ScheduleTemplateCodeService(codes)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document open(String address) throws Exception {
        return server.open(address).header("Accept-Language", "en").render(_ -> {}).assertOk().document();
    }

    /** Of several checked buttons of one group a browser takes the last one. */
    @Test
    void shouldChooseNoLimit_forANewCode() throws Exception {
        assertThat(open("/schedule/TemplateCodeSetting").select("input[name=confirm][checked]").eachAttr("value")).containsExactly("No");
    }

    @Test
    void shouldShowTheStoredValues_whenACodeIsOpened() throws Exception {
        Document page = open("/schedule/TemplateCodeSettingEdit?code=Q");

        assertThat(page.select("form[name=addtemplatecode] input[type=text]").eachAttr("value"))
                .containsExactly("Q", "FAKE <quick>", "15", "#EED2EE", "3");
        assertThat(page.select("input[name=confirm][checked]").eachAttr("value")).containsExactly("Wk");
    }

    @Test
    void shouldOfferEveryCode_withItsDescription() throws Exception {
        assertThat(open("/schedule/TemplateCodeSetting").select("select[name=code] option").eachText())
                .containsExactly("Q |FAKE <quick>");
    }

    /** Enter presses the first button of the form. */
    @Test
    void shouldSendTheForm_toTheAddressOfTheButton() throws Exception {
        Document page = open("/schedule/TemplateCodeSettingEdit?code=Q");

        assertThat(page.selectFirst("form[name=deletetemplatecode]").attr("action"))
                .isEqualTo(CONTEXT_PATH + "/schedule/TemplateCodeSettingEdit");
        assertThat(page.selectFirst("form[name=addtemplatecode]").attr("action"))
                .isEqualTo(CONTEXT_PATH + "/schedule/TemplateCodeSettingSave");
        assertThat(page.select("form[name=addtemplatecode] input[type=submit]").eachAttr("formaction"))
                .containsExactly(CONTEXT_PATH + "/schedule/TemplateCodeSettingDelete");
        assertThat(page.selectFirst("form[name=addtemplatecode] input[type=submit]").attr("value")).isEqualTo("Save");
    }

    @Test
    void shouldSayWhy_whenTheColourIsRefused() throws Exception {
        assertThat(server.open("/schedule/TemplateCodeSettingSave").post().parameter("code", "Q")
                .parameter("bookinglimit", "1").parameter("color", "url(x)").render(_ -> {}).document()
                .select("[role=alert]")).hasSize(1);
    }

    @Test
    void shouldShowMessageAndEnteredValues_whenBookingLimitIsUnreadable() throws Exception {
        JspRenderServer.RenderedPage page = server.open("/schedule/TemplateCodeSettingSave").post()
                .header("Accept-Language", "en")
                .parameter("code", "Q")
                .parameter("description", "FAKE quick")
                .parameter("duration", "15")
                .parameter("color", "#abc")
                .parameter("confirm", "Day")
                .parameter("bookinglimit", "two")
                .render(_ -> {});
        Document document = page.document();

        assertThat(page.status()).isEqualTo(400);
        assertThat(document.select("[role=alert]")).singleElement()
                .satisfies(alert -> assertThat(alert.text())
                        .contains("The value in the field \"Booking Limit\" could not be read."));
        assertThat(document.select("form[name=addtemplatecode] input[type=text]").eachAttr("value"))
                .containsExactly("Q", "FAKE quick", "15", "#abc", "");
        assertThat(document.selectFirst("#color").attr("style")).isEqualTo("background-color:white;");
        assertThat(document.select("input[name=confirm][checked]").eachAttr("value")).containsExactly("Day");
    }

    @Test
    void shouldShowMessageAndEnteredValue_whenBookingLimitIsNegative() throws Exception {
        JspRenderServer.RenderedPage page = server.open("/schedule/TemplateCodeSettingSave").post()
                .header("Accept-Language", "en")
                .parameter("code", "Q")
                .parameter("description", "FAKE quick")
                .parameter("duration", "15")
                .parameter("color", "#abc")
                .parameter("confirm", "Day")
                .parameter("bookinglimit", "-1")
                .render(_ -> {});
        Document document = page.document();

        assertThat(page.status()).isEqualTo(400);
        assertThat(document.select("[role=alert]")).singleElement()
                .satisfies(alert -> assertThat(alert.text()).contains("Booking Limit is invalid"));
        assertThat(document.selectFirst("#bookinglimit").attr("value")).isEqualTo("-1");
    }
}
