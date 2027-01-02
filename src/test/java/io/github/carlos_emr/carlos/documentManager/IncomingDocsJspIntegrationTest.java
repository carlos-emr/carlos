/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.context.WebApplicationContext;

/** Exercises both filing modes with an inactive type between two selectable types. */
@Tag("integration")
@Tag("documentManager")
class IncomingDocsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/documentManager/incomingDocs.jsp";

    @Test
    void shouldExcludeRetiredTypesFromOptionsAndShortcuts_whenRenderingNormalAndFastModes(@TempDir Path directory)
            throws Exception {
        CtlDocTypeDao dao = mock(CtlDocTypeDao.class);
        List<CtlDocType> types = List.of(type("Lab", "A"), type("Retired", "I"), type("Other", "H"));
        when(dao.findByStatusAndModule(any(String[].class), eq("demographic"))).thenAnswer(call -> {
            List<String> statuses = Arrays.asList(call.getArgument(0, String[].class));
            return types.stream().filter(type -> statuses.contains(type.getStatus())).toList();
        });
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean(ProviderLabRoutingDao.class)).thenReturn(mock(ProviderLabRoutingDao.class));
        when(context.getBean(DemographicDao.class)).thenReturn(mock(DemographicDao.class));
        when(context.getBean(CtlDocClassDao.class)).thenReturn(mock(CtlDocClassDao.class));
        when(context.getBean(QueueDao.class)).thenReturn(mock(QueueDao.class));

        Files.createDirectories(directory.resolve("1/Fax"));
        CarlosProperties properties = CarlosProperties.getInstance();
        String previous = properties.getProperty("INCOMINGDOCUMENT_DIR");
        properties.setProperty("INCOMINGDOCUMENT_DIR", directory.toString());
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x", security)
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class)).bean(CtlDocTypeDao.class, dao).start()) {
            assertThat(EDocUtil.getDoctypes("demographic")).contains("Retired");
            for (String mode : List.of("Normal", "Fast")) {
                var page = server.request(PAGE).parameter("queueId", "1").parameter("entryMode", mode)
                        .render(request -> {
                            request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
                            request.getSession().setAttribute("userrole", "doctor");
                            request.getSession().setAttribute("user", "999998");
                            LoggedInInfo provider = new LoggedInInfo();
                            provider.setLoggedInProvider(new Provider("999998"));
                            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), provider);
                        }).assertOk().document();
                assertThat(page.select("#docType option").eachAttr("value")).as(mode).containsExactly("", "Lab", "Other");
                var shortcuts = page.select("input[onclick^=selectDocType]");
                if ("Fast".equals(mode)) {
                    assertThat(shortcuts.eachAttr("title")).containsExactly("Lab", "Other");
                    assertThat(shortcuts.eachAttr("onclick")).containsExactly("selectDocType(0+1);", "selectDocType(1+1);");
                } else {
                    assertThat(shortcuts).isEmpty();
                }
            }
        } finally {
            if (previous == null) properties.remove("INCOMINGDOCUMENT_DIR");
            else properties.setProperty("INCOMINGDOCUMENT_DIR", previous);
        }
    }

    private static CtlDocType type(String name, String status) {
        CtlDocType type = new CtlDocType();
        type.setDocType(name);
        type.setStatus(status);
        return type;
    }
}
