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
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/** What the list of injections beside the Rh immune globulin form says about an entry of the chart. */
@Tag("integration")
@Tag("prevention")
class RhInjectionDisplayJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/form/RhInjectionDisplay.jsp";
    private static final Prevention INJECTION = new Prevention();
    private static JspRenderServer server;

    @BeforeAll
    static void start(@TempDir Path directory) throws Exception {
        ReflectionTestUtils.setField(INJECTION, "id", 7);
        INJECTION.setDemographicId(1001);
        INJECTION.setPreventionType("RH");
        INJECTION.setProviderNo("999998");
        INJECTION.setCreatorProviderNo("999998");
        INJECTION.setPreventionDate(Date.from(LocalDate.of(2026, 3, 11).atStartOfDay(ZoneId.systemDefault()).toInstant()));

        var workflow = extension("workflowId", "12");
        var extensions = mock(PreventionExtDao.class);
        when(extensions.findByKeyAndValue("workflowId", "12")).thenReturn(List.of(workflow));
        when(extensions.findByPreventionId(7)).thenReturn(List.of(workflow, extension("lot", "FAKE-LOT")));
        var preventions = mock(PreventionDao.class);
        when(preventions.find((Object) 7)).thenReturn(INJECTION);
        var provider = new ProviderData();
        provider.setFirstName("FAKE");
        provider.setLastName("Nurse");
        var providers = mock(ProviderDataDao.class);
        when(providers.findByProviderNo(anyString())).thenReturn(provider);
        // The class keeps its data access in static fields, so the page gets one of its own.
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x").isolateClass(PreventionData.class)
                .bean(PreventionDao.class, preventions).bean(PreventionExtDao.class, extensions).bean(PartialDateDao.class, mock(PartialDateDao.class))
                .bean(ProviderDataDao.class, providers).bean(DHIRSubmissionManager.class, mock(DHIRSubmissionManager.class)).start();
    }

    private static PreventionExt extension(String key, String value) {
        var extension = new PreventionExt();
        extension.setPreventionId(7);
        extension.setKeyval(key);
        extension.setVal(value);
        return extension;
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", textBlock = """
            0,    Given By: FAKE Nurse
            2,    Ineligible Provider: FAKE Nurse
            3,    Completed externally Provider: FAKE Nurse
            ' ',  Status not known Provider: FAKE Nurse
            none, Status not known Provider: FAKE Nurse
            1,    Refused
            """)
    @DisplayName("COR-136: should call an injection given only when the entry says so")
    void shouldNameTheStateOfAnInjection_asTheChartHasIt(Character stored, String words) throws Exception {
        ReflectionTestUtils.setField(INJECTION, "refused", stored);

        String shown = server.request(PAGE).parameter("id", "12").parameter("demographicNo", "1001").parameter("date", "2026-06-10").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document().text();

        assertThat(shown).contains("Weeks: 27 " + words);
        if (!words.startsWith("Given")) assertThat(shown).doesNotContain("Given");
        if (!words.equals("Refused")) assertThat(shown).contains("FAKE-LOT");
    }
}
