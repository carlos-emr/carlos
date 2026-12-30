/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildService;
import org.springframework.transaction.PlatformTransactionManager;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Checks the real page controls and default CSV submission through the Spring handler. */
@Tag("integration")
@Tag("dxresearch")
class DxAssociationControlsJspIntegrationTest {
    private static final String ADDRESS = "/oscarResearch/oscarDxResearch/dxResearchLoadAssociations";
    private static final LoggedInInfo CLINICIAN = new LoggedInInfo();
    private static final LoggedInInfo ADMIN = new LoggedInInfo();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        for (LoggedInInfo actor : new LoggedInInfo[] {CLINICIAN, ADMIN}) {
            when(security.hasPrivilege(actor, "_dxresearch", "r", null)).thenReturn(true);
            when(security.hasPrivilege(actor, "_dxresearch", "w", null)).thenReturn(true);
            when(security.hasPrivilege(actor, "_dxresearch", "u", null)).thenReturn(true);
        }
        when(security.hasPrivilege(ADMIN, "_admin", "w", null)).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(DxResearchLoadAssociationsController.class, () -> newController(DxResearchLoadAssociationsController.class))
                .grantRole("doctor", "x", security)
                .bean(DxDao.class, mock(DxDao.class))
                .bean(DxAssociationRebuildService.class, mock(DxAssociationRebuildService.class))
                .bean(PlatformTransactionManager.class, mock(PlatformTransactionManager.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document page(LoggedInInfo actor) throws Exception {
        return server.open(ADDRESS).render(request -> {
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    @Test
    void shouldOfferOnlyAppendAndExport_whenClinicianHasOrdinaryDxRights() throws Exception {
        Document page = page(CLINICIAN);
        assertThat(page.select("#replaceRadio, #clear_list, #automatch")).isEmpty();
        assertThat(page.select("#appendRadio[checked][value=false], #export")).hasSize(2);
    }

    @Test
    void shouldOfferBulkControlsAndDefaultToAppend_whenAdminAlsoHasDxRights() throws Exception {
        Document page = page(ADMIN);
        assertThat(page.select("#replaceRadio, #clear_list, #automatch")).hasSize(3);
        assertThat(page.select("input[name=replace][checked]").eachAttr("value")).containsExactly("false");
    }
}
