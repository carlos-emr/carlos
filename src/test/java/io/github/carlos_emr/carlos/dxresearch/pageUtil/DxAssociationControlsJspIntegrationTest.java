/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.Dispatcher;
import org.apache.struts2.inject.Container;
import org.apache.struts2.ognl.ThreadAllowlist;
import org.apache.struts2.util.ValueStackFactory;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Checks the controls and default CSV submission rendered by the real Struts tags. */
@Tag("integration")
@Tag("dxresearch")
class DxAssociationControlsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchSelectAssociations.jsp";
    private static final LoggedInInfo CLINICIAN = new LoggedInInfo();
    private static final LoggedInInfo ADMIN = new LoggedInInfo();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Dispatcher struts;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        for (LoggedInInfo actor : new LoggedInInfo[] {CLINICIAN, ADMIN}) {
            when(security.hasPrivilege(actor, "_dxresearch", "w", null)).thenReturn(true);
            when(security.hasPrivilege(actor, "_dxresearch", "u", null)).thenReturn(true);
        }
        when(security.hasPrivilege(ADMIN, "_admin", "w", null)).thenReturn(true);
        struts = new Dispatcher(new MockServletContext(), Map.of("config", "struts-default.xml", "struts.devMode", "false"));
        struts.init();
        Dispatcher.clearInstance();
        try (InputStream tags = ActionSupport.class.getResourceAsStream("/META-INF/struts-tags.tld")) {
            server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x", security)
                    .bean(DxDao.class, mock(DxDao.class))
                    .file("/WEB-INF/struts-tags.tld", new String(tags.readAllBytes(), StandardCharsets.UTF_8))
                    .start();
        }
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (struts != null) {
            struts.cleanup();
        }
        Dispatcher.clearInstance();
    }

    private static Document page(LoggedInInfo actor) throws Exception {
        return server.render(PAGE, request -> {
            Container container = struts.getContainer();
            container.getInstance(ThreadAllowlist.class).allowClassHierarchy(dxResearchLoadAssociations2Action.class);
            var stack = container.getInstance(ValueStackFactory.class).createValueStack();
            stack.getActionContext().withContainer(container).withValueStack(stack).withServletRequest(request)
                    .withServletContext(request.getServletContext()).bind();
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
            stack.push(new dxResearchLoadAssociations2Action());
            request.setAttribute(ServletActionContext.STRUTS_VALUESTACK_KEY, stack);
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
