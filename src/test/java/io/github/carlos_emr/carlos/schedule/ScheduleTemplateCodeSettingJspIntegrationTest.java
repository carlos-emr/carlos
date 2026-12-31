/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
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
        server = JspRenderServer.builder(directory).jsp(PAGE).bean(ScheduleTemplateCodeDao.class, codes).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document open(String... values) throws Exception {
        JspRenderServer.Request request = server.request(PAGE).header("Accept-Language", "en");
        for (int i = 0; i < values.length; i += 2) {
            request.parameter(values[i], values[i + 1]);
        }
        return request.render(setup -> setup.getSession().setAttribute("user", "999998")).assertOk().document();
    }

    /** Of several checked buttons of one group a browser takes the last one. */
    @Test
    void shouldChooseNoLimit_forANewCode() throws Exception {
        assertThat(open().select("input[name=confirm][checked]").eachAttr("value")).containsExactly("No");
    }

    @Test
    void shouldShowTheStoredValues_whenACodeIsOpened() throws Exception {
        Document page = open("dboperation", "Edit", "code", "Q");

        assertThat(page.select("form[name=addtemplatecode] input[type=text]").eachAttr("value"))
                .containsExactly("Q", "FAKE <quick>", "15", "#EED2EE", "3");
        assertThat(page.select("input[name=confirm][checked]").eachAttr("value")).containsExactly("Wk");
    }
}
