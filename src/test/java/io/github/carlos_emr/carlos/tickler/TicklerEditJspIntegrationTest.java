/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.tickler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Date;
import java.util.Locale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditViewModel;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("integration")
@Tag("tickler")
class TicklerEditJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/tickler/ticklerEdit.jsp";

    @Test
    void shouldMatchChartCell_whenNumberChangesAndIsCleared(@TempDir Path directory) throws Exception {
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        Demographic patient = new Demographic(42, "Synthetic", "Patient");
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographicWithExt(login, 42)).thenReturn(patient);
        TicklerEditViewModelAssembler assembler = new TicklerEditViewModelAssembler(
                demographics, mock(ProviderDao.class), mock(TicklerTextSuggestDao.class),
                mock(TicklerAttachmentService.class));

        try (var server = JspRenderServer.builder(directory).jsp(PAGE).start()) {
            // Legacy rows arrive in ascending creation time and id order.
            var old = new DemographicExt(1, "999998", 42, "demo_cell", "416-555-0100");
            var current = new DemographicExt(2, "999998", 42, "demo_cell", "416-555-0101");
            old.setDateCreated(new Date(1000));
            current.setDateCreated(new Date(2000));
            patient.setExtras(new DemographicExt[]{old, current});
            assertThat(EchartHeaderViewModelAssembler.patientPhones(patient).cell()).isEqualTo("416-555-0101");
            assertThat(renderCell(server, assembler, login)).isEqualTo("(C) 416-555-0101");

            var cleared = new DemographicExt(3, "999998", 42, "demo_cell", "");
            cleared.setDateCreated(current.getDateCreated());
            patient.setExtras(new DemographicExt[]{old, current, cleared});
            assertThat(EchartHeaderViewModelAssembler.patientPhones(patient).cell()).isEmpty();
            assertThat(renderCell(server, assembler, login)).isEqualTo("(C)");
        }
    }

    private static String renderCell(JspRenderServer server, TicklerEditViewModelAssembler assembler,
            LoggedInInfo login) throws Exception {
        Tickler tickler = new Tickler();
        tickler.setId(7);
        tickler.setDemographicNo(42);
        tickler.setCreateDate(new Date());
        TicklerEditViewModel model = assembler.assemble(login, tickler, "", Locale.ENGLISH, JspRenderServer.CONTEXT_PATH);
        var page = server.request(PAGE).parameter("tickler_no", "7").render(request -> {
            request.setAttribute("page", model);
        }).assertOk().document();
        return page.select(".demo-card .demo-value:containsOwn((C))").text();
    }
}
