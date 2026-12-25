/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Presses the button that the immunization set list shows in each language, and hands what the
 * browser would send to the action behind it.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("prevention")
class ImmunizationSetListJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/encounter/immunization/config/AdministrateImmunizationSets.jsp";
    private static final int ACTIVE = 0;
    private static final int DELETED = 2;

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static ConfigImmunization set;

    @BeforeAll
    static void startServer() throws Exception {
        ConfigImmunizationDao dao = mock(ConfigImmunizationDao.class);
        when(dao.find(41)).thenAnswer(call -> set);
        when(dao.findByArchived(anyInt(), anyBoolean())).thenAnswer(call ->
                set.getArchived() == (int) call.getArgument(0) ? List.of(set) : List.of());
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x", security)
                .bean(ConfigImmunizationDao.class, dao)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneSet() {
        set = new ConfigImmunization();
        set.setId(41);
        set.setName("FAKE infant schedule");
        set.setCreateDate(new Date(0));
    }

    @AfterEach
    void clearRequest() {
        ActionContext.clear();
    }

    @ParameterizedTest
    @CsvSource({"en, Delete", "fr-CA, Supprimer", "es, Borrar", "pl, Usu\u0119", "pt-BR, Deletar", "de, Delete"})
    void shouldDeleteTheTickedSet_inEveryLanguage(String language, String label) throws Exception {
        Element button = onlySubmitButton(language, ACTIVE);
        assertThat(label(button)).isEqualTo(label);

        MockHttpServletRequest request = press(button);

        assertThat(set.getArchived()).isEqualTo(DELETED);
        assertThat(request.getAttribute("stat")).as("the active list is shown again").isNull();
    }

    @ParameterizedTest
    @CsvSource({"en, Restore", "fr-CA, Restaurer", "es, Restablecer", "pl, Przywr\u00f3\u0107", "pt-BR, Restaurar"})
    void shouldRestoreTheTickedSet_inEveryLanguage(String language, String label) throws Exception {
        set.setArchived(DELETED);
        Element button = onlySubmitButton(language, DELETED);
        assertThat(label(button)).isEqualTo(label);

        MockHttpServletRequest request = press(button);

        assertThat(set.getArchived()).isEqualTo(ACTIVE);
        assertThat(request.getAttribute("stat")).as("the deleted list is shown again").isEqualTo("2");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "Supprimer", "Restore"})
    void shouldRefuseTheRequest_withAnUnknownOperation(String operation) throws Exception {
        set.setArchived(DELETED);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = submit("operation", operation, new MockHttpServletRequest("POST", "/"), response);

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(set.getArchived()).isEqualTo(DELETED);
    }

    private MockHttpServletRequest press(Element button) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
        assertThat(submit(button.attr("name"), button.attr("value"), request, new MockHttpServletResponse()))
                .isEqualTo(ActionSupport.SUCCESS);
        return request;
    }

    /** Sets the properties Struts sets from the posted form, which leaves unknown names out, then runs the action. */
    private static String submit(String name, String value, MockHttpServletRequest request,
            MockHttpServletResponse response) throws Exception {
        ActionContext.of().bind();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
        EctImmInitConfigDeleteImmuSet2Action action = new EctImmInitConfigDeleteImmuSet2Action();
        BeanWrapperImpl form = new BeanWrapperImpl(action);
        form.setPropertyValue("chkSetId", new String[]{"41"});
        if (form.isWritableProperty(name)) {
            form.setPropertyValue(name, value);
        }
        return action.execute();
    }

    private Element onlySubmitButton(String language, int stat) throws Exception {
        Document html = render(language, stat);
        assertThat(html.select("input[name=chkSetId]")).extracting(Element::val).containsExactly("41");
        assertThat(html.select("form [type=submit]")).hasSize(1);
        return html.selectFirst("form [type=submit]");
    }

    private static String label(Element button) {
        return "button".equals(button.tagName()) ? button.text() : button.val();
    }

    private Document render(String language, int stat) throws Exception {
        return server.request(PAGE)
                .header("Accept-Language", language)
                .parameter("stat", String.valueOf(stat))
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                })
                .assertOk()
                .document();
    }
}
