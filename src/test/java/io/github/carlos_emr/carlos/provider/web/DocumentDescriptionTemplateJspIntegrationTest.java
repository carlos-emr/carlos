/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDescriptionTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.DocumentDescriptionTemplateService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("web")
@Tag("admin")
@DisplayName("Page of the document description templates")
class DocumentDescriptionTemplateJspIntegrationTest {

    private static final String PAGE = "/admin/DisplayDocumentDescriptionTemplate";

    @TempDir
    static Path directory;
    private static JspRenderServer writer;
    private static JspRenderServer reader;

    @BeforeAll
    static void startServers() throws Exception {
        writer = server("writer", "w");
        reader = server("reader", "r");
    }

    /** Everyone may change their own list; {@code clinic} is the right on the list of the clinic. */
    private static JspRenderServer server(String name, String clinic) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_pref"), anyString(), nullable(String.class))).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_admin.document"), anyString(), nullable(String.class)))
                .thenAnswer(call -> "w".equals(clinic) || "r".equals(call.getArgument(2)));
        CtlDocTypeDao types = mock(CtlDocTypeDao.class);
        List<CtlDocType> stored = Stream.of("lab", "FAKE \"R&D\" <b>").map(type -> {
            CtlDocType row = new CtlDocType();
            row.setDocType(type);
            return row;
        }).toList();
        when(types.findByStatusAndModule(List.of("A", "H", "I"), "demographic")).thenReturn(stored);
        DocumentDescriptionTemplateService templates = new DocumentDescriptionTemplateService(
                mock(DocumentDescriptionTemplateDao.class), mock(UserPropertyDAO.class), types);
        return JspRenderServer.builder(Files.createDirectory(directory.resolve(name)))
                .jsp("/WEB-INF/jsp/admin/displayDocumentDescriptionTemplate.jsp")
                .bean(SecurityInfoManager.class, rights)
                .controller(DocumentDescriptionTemplateController.class,
                        () -> new DocumentDescriptionTemplateController(templates, rights))
                .start();
    }

    @AfterAll
    static void stopServers() throws Exception {
        for (JspRenderServer started : new JspRenderServer[]{writer, reader}) {
            if (started != null) {
                started.close();
            }
        }
    }

    private static Document open(JspRenderServer server, String address) throws Exception {
        return server.open(address).render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();
    }

    @Test
    void shouldOfferTheChoiceOfTheList_onThePageOfTheProvider() throws Exception {
        Document page = open(writer, PAGE);

        assertThat(page.expectFirst("[name=providerNo]").val()).isEqualTo("999998");
        assertThat(page.expectFirst("#usefault").attr("style")).isEmpty();
        assertThat(page.expectFirst("#useclinicdefault").hasAttr("checked")).isTrue();
        assertThat(page.select("#docType option").eachAttr("value")).containsExactly("", "lab", "FAKE \"R&D\" <b>");
        assertThat(page.select("#docType option").last().text()).isEqualTo("FAKE \"R&D\" <b>");
        assertThat(page.select("[readonly]")).isEmpty();
        assertThat(page.expectFirst("form[name=docDescriptionForm]").attr("data-templates-editable")).isEqualTo("true");
    }

    @Test
    void shouldOfferNoChoice_onThePageOfTheClinic() throws Exception {
        Document page = open(writer, PAGE + "?setDefault=true");

        assertThat(page.expectFirst("[name=providerNo]").val()).isEqualTo("null");
        assertThat(page.expectFirst("#usefault").attr("style")).isEqualTo("visibility:hidden");
        assertThat(page.expectFirst("form[name=docDescriptionForm]").attr("data-templates-editable")).isEqualTo("true");
    }

    @Test
    void shouldLetAReaderChangeNothing_onThePageOfTheClinic() throws Exception {
        Document page = open(reader, PAGE + "?setDefault=true");

        assertThat(page.select("[readonly]").eachAttr("id")).containsExactly("docDescriptionShortcut", "docDescription");
        assertThat(page.expectFirst("form[name=docDescriptionForm]").attr("data-templates-editable")).isEqualTo("false");
    }

    @Test
    void shouldPostToAddressesThatAnswer_forEachOperation() throws Exception {
        var form = open(writer, PAGE).expectFirst("form[name=docDescriptionForm]");
        List<String> posted = List.of(
                form.attr("data-add-url"),
                form.attr("data-update-url"),
                form.attr("data-delete-url"),
                form.attr("data-by-doc-type-url"),
                form.attr("data-by-id-url"),
                form.attr("data-save-preference-url"))
                .stream()
                .map(url -> url.replaceFirst("^/carlos", ""))
                .toList();

        assertThat(posted).containsExactly("/DocumentDescriptionTemplateAdd", "/DocumentDescriptionTemplateUpdate",
                "/DocumentDescriptionTemplateDelete", "/DocumentDescriptionTemplateByDocType", "/DocumentDescriptionTemplateById",
                "/DocumentDescriptionTemplateSavePreference")
                .allMatch(PageRoutes::has);
    }
}
