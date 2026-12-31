/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.GroupAccessRestrictionService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page Access Control of the schedules")
class GroupAccessJspIntegrationTest {

    private static final String GROUP = "FAKE \"North\" & <b>";
    private static final List<MyGroupAccessRestriction> STORED = new ArrayList<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final OscarLogDao AUDIT = mock(OscarLogDao.class);
    private static Object previousLogDao;

    @BeforeAll
    static void startServer() throws Exception {
        previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", AUDIT);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        MyGroupDao groups = mock(MyGroupDao.class);
        when(groups.getGroups()).thenReturn(List.of(GROUP, "FAKE South"));
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of(provider("101", "FAKE-Adams"), provider("102", "FAKE-<b>Baker")));
        MyGroupAccessRestrictionDao restrictions = mock(MyGroupAccessRestrictionDao.class);
        when(restrictions.findByGroupId(anyString())).thenAnswer(call ->
                STORED.stream().filter(row -> row.getMyGroupNo().equals(call.getArgument(0))).toList());
        when(restrictions.remove(any(Object.class))).thenAnswer(call ->
                STORED.removeIf(row -> row.getId().equals(call.getArgument(0))));
        doAnswer(call -> STORED.add(call.getArgument(0))).when(restrictions).persist(any(MyGroupAccessRestriction.class));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/groupnoacl.jsp")
                .controller(GroupAccessController.class,
                        () -> new GroupAccessController(new GroupAccessRestrictionService(groups, providers, restrictions)))
                .bean(SecurityInfoManager.class, rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void restrictOneProvider() {
        STORED.clear();
        MyGroupAccessRestriction row = new MyGroupAccessRestriction();
        row.setId(7);
        row.setMyGroupNo(GROUP);
        row.setProviderNo("102");
        STORED.add(row);
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(lastName);
        provider.setFirstName("Provider");
        return provider;
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();
    }

    private static Document open(String schedule) throws Exception {
        return answer(server.open("/admin/GroupNoAcl?chosen_group=" + URLEncoder.encode(schedule, StandardCharsets.UTF_8)));
    }

    private static List<String> ticked(Document page) {
        return page.select("[name=data][checked]").eachAttr("value");
    }

    @Test
    void shouldOfferEverySchedule_andStoreNothingBeforeOneIsChosen() throws Exception {
        Document page = answer(server.open("/admin/GroupNoAcl"));

        assertThat(page.select("#chosen_group option").eachText())
                .containsExactly(GROUP, "FAKE South", "FAKE-Adams, Provider", "FAKE-<b>Baker, Provider");
        assertThat(page.select("#chosen_group option").eachAttr("value")).containsExactly("", GROUP, "FAKE South", "101", "102");
        assertThat(ticked(page)).isEmpty();
        assertThat(page.select("[name=Submit][disabled]")).hasSize(1);
        assertThat(page.expectFirst("#chooseGroup").attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/admin/GroupNoAcl");
        assertThat(page.expectFirst("#chosen_group").attr("form")).isEqualTo("chooseGroup");
    }

    @Test
    void shouldTickTheRestrictedProviders_ofTheChosenGroup() throws Exception {
        Document page = open(GROUP);

        assertThat(page.expectFirst("#chosen_group option[selected]").val()).isEqualTo(GROUP);
        assertThat(page.select("[name=data]").eachAttr("value")).containsExactly("101", "102");
        assertThat(ticked(page)).containsExactly("102");
        assertThat(ticked(open("FAKE South"))).isEmpty();
    }

    @Test
    void shouldSaveTheTicks_forTheGroupThatIsShown() throws Exception {
        Document page = open(GROUP);
        page.select("[name=data][value=101]").attr("checked", "checked");
        page.select("[name=data][value=102]").removeAttr("checked");
        // A browser leaves the list out of this form: its attribute names another one.
        page.select("[form=chooseGroup]").attr("disabled", "disabled");

        JspRenderServer.RenderedPage saved = server.press(page.expectFirst("[name=Submit]"))
                .render(setup -> PageServletFixture.signIn(setup.getSession()));
        assertThat(saved.status()).as(saved.body()).isEqualTo(302);
        String next = saved.header("Location").orElseThrow();

        assertThat(STORED).singleElement().satisfies(row -> {
            assertThat(row.getMyGroupNo()).isEqualTo(GROUP);
            assertThat(row.getProviderNo()).isEqualTo("101");
            assertThat(row.getLastUpdateUser()).isEqualTo("999998");
        });
        verify(AUDIT).persist(argThat((OscarLog entry) -> entry.getContentId().equals(GROUP)
                && entry.getProviderNo().equals("999998") && entry.getData().equals("closed to: 101; before: 102")));
        assertThat(ticked(answer(server.open(next.substring(JspRenderServer.CONTEXT_PATH.length()))))).containsExactly("101");
    }
}
