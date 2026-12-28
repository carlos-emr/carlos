/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the parts of {@code ConsultationFormRequest.jsp} that meet a stored reference whose record
 * is gone: the eForm and document lists, and the list of practitioners. The page itself is too large
 * to render here, so the parts are cut out of the real file.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationUnavailableAttachmentsJspIntegrationTest {
    private static final String FOLDER = "/WEB-INF/jsp/encounter/oscarConsultationRequest/";
    private static final String LISTS = FOLDER + "attachmentLists.jsp";
    private static final String PRACTITIONERS = FOLDER + "practitioners.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        String form = Files.readString(Path.of("src/main/webapp" + FOLDER + "ConsultationFormRequest.jsp"));
        String documents = "<table id=\"attachedDocumentsTable\">";
        server = JspRenderServer.builder(directory)
                .file(LISTS, """
                        <%@ page contentType="text/html; charset=UTF-8" %>
                        <%@ taglib uri="jakarta.tags.core" prefix="c" %>
                        <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                        <%@ taglib uri="carlos" prefix="carlos" %>
                        <fmt:setBundle basename="oscarResources"/>
                        """ + cut(form, "<table id=\"attachedEFormsTable\">", "</table>") + "</table>"
                        + cut(form, documents, "</table>") + "</table>")
                .file(PRACTITIONERS, """
                        <%@ page contentType="text/html; charset=UTF-8" import="java.util.*,
                            io.github.carlos_emr.carlos.prescript.data.RxProviderData,
                            io.github.carlos_emr.carlos.prescript.data.RxProviderData.Provider" %>
                        <%! private static final class StoredRequest { String providerNo; } %>
                        <%
                            RxProviderData rx = (RxProviderData) request.getAttribute("rx");
                            List<Provider> prList = new ArrayList<>();
                            StoredRequest consultUtil = new StoredRequest();
                            consultUtil.providerNo = request.getParameter("stored");
                        """ + cut(form, "Boolean isProviderActive = false;", "UserPropertyDAO userPropertyDAO")
                        + " for (Provider listed : prList) { %><p><%= listed.getProviderNo().trim() %></p><% } %><b><%= consultUtil.providerNo %></b>")
                .start();
    }

    private static String cut(String page, String from, String to) {
        int start = page.indexOf(from);
        assertThat(start).as(from).isPositive();
        return page.substring(start, page.indexOf(to, start));
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldPostEachUnavailableRecordAgain_untilStaffRemoveItsRow() throws Exception {
        EDoc live = new EDoc();
        live.setDocId("11");
        live.setDescription("FAKE letter");

        var page = server.request(LISTS).header("Accept-Language", "en").render(setup -> {
            setup.setAttribute("attachedDocuments", List.of(live));
            setup.setAttribute("attachedEForms", List.of());
            setup.setAttribute("unavailableDocuments", Map.of(12, "FAKE deleted <scan>"));
            setup.setAttribute("unavailableEForms", Map.of(22, ""));
        }).assertOk().document();

        assertThat(page.select("#attachedDocumentsTable input[name=docNo]").eachAttr("value")).containsExactly("11", "12");
        assertThat(page.select("#attachedEFormsTable input[name=eFormNo]").eachAttr("value")).containsExactly("22");
        assertThat(page.select("#entry_docNo11 button")).isEmpty();
        for (String row : List.of("docNo12", "eFormNo22")) {
            assertThat(page.select("#entry_" + row + " #delegate_" + row + ".delegateAttachment")).hasSize(1);
            assertThat(page.select("#entry_" + row).text()).contains("Attachment unavailable");
            assertThat(page.select("#entry_" + row + " button[type=button]").attr("onclick")).isEqualTo("this.closest('tr').remove()");
        }
        assertThat(page.select("#entry_docNo12").text()).contains("FAKE deleted <scan>");
    }

    /** {@code RxProviderData} answers an unknown number with a practitioner who has none. */
    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE-gone"})
    void shouldOpenTheFormAsWithoutPractitioner_whenTheStoredOneIsUnknown(String stored) throws Exception {
        RxProviderData providers = mock(RxProviderData.class);
        RxProviderData.Provider unknown = mock(RxProviderData.Provider.class);
        when(providers.getProvider(anyString())).thenReturn(unknown);

        var page = server.request(PRACTITIONERS).parameter("stored", stored)
                .render(setup -> setup.setAttribute("rx", providers)).assertOk().document();

        assertThat(page.select("p")).isEmpty();
        assertThat(page.select("b").text()).isEqualTo("null");
    }

    @Test
    void shouldListAnInactivePractitioner_whenTheConsultationNamesOne() throws Exception {
        RxProviderData providers = mock(RxProviderData.class);
        RxProviderData.Provider inactive = mock(RxProviderData.Provider.class);
        when(inactive.getProviderNo()).thenReturn("FAKE-7");
        when(providers.getProvider("FAKE-7")).thenReturn(inactive);

        var page = server.request(PRACTITIONERS).parameter("stored", "FAKE-7")
                .render(setup -> setup.setAttribute("rx", providers)).assertOk().document();

        assertThat(page.select("p").eachText()).containsExactly("FAKE-7");
        assertThat(page.select("b").text()).isEqualTo("FAKE-7");
    }
}
