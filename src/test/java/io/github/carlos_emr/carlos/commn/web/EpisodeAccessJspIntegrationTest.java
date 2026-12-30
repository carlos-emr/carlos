/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.StrutsRouteServlet;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

/** Who reaches the episode pages: the real privilege rules over the rows that the seeds give each role. */
@Tag("integration")
@Tag("security")
class EpisodeAccessJspIntegrationTest {
    private static final String ROUTE = "/WEB-INF/jsp/test-route.jsp";

    /** Seeded rights of the roles on the two objects; none of them holds {@code _admin}. */
    private static final Map<String, Map<String, String>> SEEDED = Map.of(
            "doctor", Map.of("_demographic", "x", "_eChart", "x"),
            "receptionist", Map.of("_demographic", "x"),
            "FAKE-reader", Map.of("_demographic", "r", "_eChart", "r"));

    private static final EpisodeDao episodes = mock(EpisodeDao.class);
    private static String role;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(any())).thenAnswer(call -> call.<Collection<String>>getArgument(0).stream()
                .filter(SEEDED.get(role)::containsKey).map(EpisodeAccessJspIntegrationTest::row).toList());
        SecuserroleDao roles = mock(SecuserroleDao.class);
        when(roles.findActiveByProviderNo("999997")).thenAnswer(call -> {
            Secuserrole held = new Secuserrole();
            held.setRoleName(role);
            return List.of(held);
        });
        SecurityInfoManagerImpl security = new SecurityInfoManagerImpl();
        ReflectionTestUtils.setField(security, "secUserRoleDao", roles);
        ReflectionTestUtils.setField(security, "secRoleDao", mock(SecRoleDao.class));

        server = JspRenderServer.builder(directory)
                .jsp(StrutsRouteServlet.results("struts-scheduling.xml", "Episode").values().toArray(String[]::new))
                .file(ROUTE, "<% pageContext.forward(\"/Episode\"); %>")
                .servlet("/Episode", new StrutsRouteServlet("struts-scheduling.xml", "Episode", () -> {
                    Episode2Action action = new Episode2Action();
                    if ("save".equals(ServletActionContext.getRequest().getParameter("method"))) {
                        action.setEpisode(submitted());
                    }
                    return action;
                }))
                .bean(EpisodeDao.class, episodes)
                .bean(SecurityInfoManager.class, security)
                .bean(SecObjPrivilegeDao.class, privileges)
                .bean(SecobjprivilegeDao.class, mock(SecobjprivilegeDao.class))
                .start();
    }

    private static SecObjPrivilege row(String object) {
        SecObjPrivilege row = new SecObjPrivilege();
        row.setId(new SecObjPrivilegePrimaryKey(role, object));
        row.setPrivilege(SEEDED.get(role).get(object));
        row.setPriority(0);
        return row;
    }

    private static Episode submitted() {
        Episode episode = new Episode();
        episode.setDemographicNo(10);
        episode.setDescription("FAKE episode");
        episode.setStatus("Current");
        episode.setStartDateStr("2026-01-02");
        return episode;
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetEarlierCalls() {
        clearInvocations(episodes);
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.parameter("demographicNo", "10").render(setup -> {
            setup.getSession().setAttribute("userrole", role);
            setup.getSession().setAttribute("user", "999997");
            LoggedInInfo login = new LoggedInInfo();
            Provider provider = new Provider();
            provider.setProviderNo("999997");
            login.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
        });
    }

    private static JspRenderServer.RenderedPage open(String method) throws Exception {
        return send(server.request(ROUTE).parameter("method", method));
    }

    private static JspRenderServer.RenderedPage save() throws Exception {
        return send(server.request(ROUTE).post().parameter("method", "save"));
    }

    private static void assertRefused(JspRenderServer.RenderedPage page) {
        assertThat(page.failure()).get().extracting(failure -> root(failure))
                .isInstanceOf(SecurityException.class).extracting(Throwable::getMessage)
                .isEqualTo("missing required sec object (_eChart)");
    }

    private static Throwable root(Throwable failure) {
        return failure.getCause() == null ? failure : root(failure.getCause());
    }

    @Test
    void shouldOpenAndSaveAnEpisode_forADoctorWithoutAdministratorRights() throws Exception {
        role = "doctor";

        assertThat(open("list").assertOk().document().title()).isEqualTo("Episode List");
        assertThat(open("edit").assertOk().document().title()).isEqualTo("Episode Form");
        save().assertOk();

        verify(episodes).persist(any(Episode.class));
    }

    @Test
    void shouldRefuseTheEpisodes_forAReceptionistWithoutChartRights() throws Exception {
        role = "receptionist";

        assertRefused(open("list"));
        assertRefused(open("edit"));
        assertRefused(save());

        verifyNoInteractions(episodes);
    }

    @Test
    void shouldShowButNotSaveAnEpisode_forAReaderOfTheChart() throws Exception {
        role = "FAKE-reader";

        open("list").assertOk();
        open("edit").assertOk();
        clearInvocations(episodes);
        assertThat(save().failure()).get().extracting(failure -> root(failure)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(episodes);
    }
}
