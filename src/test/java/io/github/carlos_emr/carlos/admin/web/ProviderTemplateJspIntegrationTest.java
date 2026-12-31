/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.admin.service.EncounterTemplateService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page for the text templates of chart notes")
class ProviderTemplateJspIntegrationTest {
    private static final String NAME = "FAKE \"head\" & <b>";
    private static final String FAILING = "FAKE failing";
    private static final Map<String, EncounterTemplate> STORED = new TreeMap<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        EncounterTemplateDao templates = mock(EncounterTemplateDao.class);
        when(templates.findAll()).thenAnswer(_ -> List.copyOf(STORED.values()));
        when(templates.find(any(Object.class))).thenAnswer(call -> STORED.get(call.<String>getArgument(0)));
        when(templates.remove(any(Object.class))).thenAnswer(call -> {
            failFor(call.getArgument(0));
            return STORED.remove(call.<String>getArgument(0)) != null;
        });
        doAnswer(call -> {
            EncounterTemplate template = call.getArgument(0);
            failFor(template.getId());
            return STORED.put(template.getId(), template);
        }).when(templates).persist(any(EncounterTemplate.class));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/providertemplate.jsp")
                .grantRole("doctor", "x", rights)
                .controller(ProviderTemplateController.class,
                        () -> new ProviderTemplateController(templates, new EncounterTemplateService(templates)))
                .start();
    }

    private static void failFor(String name) {
        if (FAILING.equals(name)) {
            throw new IllegalStateException("FAKE failure");
        }
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneTemplate() {
        STORED.clear();
        EncounterTemplate template = new EncounterTemplate();
        template.setEncounterTemplateName(NAME);
        template.setEncounterTemplateValue("FAKE text </textarea> & more");
        STORED.put(NAME, template);
    }

    private static Document answer(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        })
                .assertOk().document();
    }

    private static Document open() throws Exception {
        return answer(server.open("/admin/ProviderTemplate"), "en");
    }

    private static Element form(Document page) {
        return page.expectFirst("form[name=template]");
    }

    @Test
    void shouldOpenTheChosenTemplate_whenEditIsPressed() throws Exception {
        Document page = open();
        assertThat(page.select("select[name=name] option").eachAttr("value")).containsExactly(NAME);
        assertThat(form(page).expectFirst("[name=name]").val()).isEmpty();
        assertThat(page.select("#template-result")).isEmpty();

        Document opened = answer(server.press(page.expectFirst("form[name=edittemplate] [type=submit]")), "en");

        assertThat(form(opened).expectFirst("[name=name]").val()).isEqualTo(NAME);
        assertThat(form(opened).expectFirst("[name=value]").wholeText()).isEqualTo("FAKE text </textarea> & more");
    }

    /** The first button of a form is the one that Enter presses. */
    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "pl"})
    void shouldSaveTheTemplate_whenEnterOrSaveIsPressed(String language) throws Exception {
        Element form = form(open());
        form.expectFirst("[name=name]").val("FAKE new");
        form.expectFirst("[name=value]").text("FAKE new text");

        Document saved = answer(server.press(form.expectFirst("[type=submit]")), language);

        assertThat(STORED).containsOnlyKeys(NAME, "FAKE new");
        assertThat(STORED.get("FAKE new").getEncounterTemplateValue()).isEqualTo("FAKE new text");
        assertThat(saved.expectFirst("#template-result").text())
                .isEqualTo(Map.of("en", "Template saved.", "fr", "Modèle enregistré.", "pl", "Szablon zapisany.").get(language));
        assertThat(saved.select("select[name=name] option")).hasSize(2);
    }

    /** The name of this template is one that the DAO of this test cannot store. */
    @ParameterizedTest
    @CsvSource({"[type=submit], Failed to save template.", "[formaction$=Delete], Failed to delete template."})
    void shouldKeepWhatWasTyped_whenTheChangeFails(String button, String reason) throws Exception {
        Element form = form(open());
        form.expectFirst("[name=name]").val(FAILING);
        form.expectFirst("[name=value]").text("FAKE </textarea> text");

        Document page = answer(server.press(form.expectFirst(button)), "en");

        assertThat(page.expectFirst("#template-result").text()).isEqualTo(reason);
        assertThat(form(page).expectFirst("[name=name]").val()).isEqualTo(FAILING);
        assertThat(form(page).expectFirst("[name=value]").wholeText()).isEqualTo("FAKE </textarea> text");
        assertThat(STORED).containsOnlyKeys(NAME);
    }

    @Test
    void shouldRemoveTheTemplate_whenDeleteIsPressed() throws Exception {
        Element form = form(open());
        form.expectFirst("[name=name]").val(NAME);

        Document page = answer(server.press(form.expectFirst("[formaction$=Delete]")), "en");

        assertThat(STORED).isEmpty();
        assertThat(page.expectFirst("#template-result").text()).isEqualTo("Template deleted.");
        assertThat(page.select("select[name=name] option")).isEmpty();
    }
}
