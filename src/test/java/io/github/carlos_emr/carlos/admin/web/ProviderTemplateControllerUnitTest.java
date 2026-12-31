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

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.admin.service.EncounterTemplateService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Text templates for chart notes")
@Tag("unit")
@Tag("admin")
class ProviderTemplateControllerUnitTest extends CarlosUnitTestBase {
    private static final String PAGE = "/WEB-INF/jsp/admin/providertemplate.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EncounterTemplateDao templates = mock(EncounterTemplateDao.class);
    private final EncounterTemplate stored = template("FAKE stored", "text before");
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.templates"), eq("w"), isNull())).thenReturn(true);
        when(templates.findAll()).thenReturn(List.of(stored));
        when(templates.find("FAKE stored")).thenReturn(stored);
        servlet = PageServletFixture.with(rights, ProviderTemplateController.class,
                () -> new ProviderTemplateController(templates, new EncounterTemplateService(templates)));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private static EncounterTemplate template(String name, String text) {
        EncounterTemplate template = new EncounterTemplate();
        template.setEncounterTemplateName(name);
        template.setEncounterTemplateValue(text);
        template.setCreatorProviderNo("101");
        return template;
    }

    private MockHttpServletRequest request(String method, String operation, String name, String text) {
        MockHttpServletRequest request = servlet.signedIn(method, "/admin/ProviderTemplate" + operation);
        request.setRemoteAddr("192.0.2.1");
        if (name != null) {
            request.setParameter("name", name);
        }
        if (text != null) {
            request.setParameter("value", text);
        }
        return request;
    }

    private MockHttpServletRequest answered(MockHttpServletRequest request) throws Exception {
        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);
        return request;
    }

    @ParameterizedTest
    @CsvSource({"GET,''", "GET,Edit", "POST,Edit", "POST,Save", "POST,Delete"})
    void shouldRefuseEverybody_withoutTheRightToWrite(String method, String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.templates"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.templates"), eq("r"), isNull())).thenReturn(true);

        assertThat(servlet.send(request(method, operation, "FAKE stored", "text")).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates);
    }

    @ParameterizedTest
    @CsvSource({"GET,Save", "HEAD,Save", "PUT,Save", "GET,Delete", "HEAD,Delete", "DELETE,Delete", "POST,''"})
    void shouldChangeNothing_byAnotherMethod(String method, String operation) throws Exception {
        assertThat(servlet.send(request(method, operation, "FAKE stored", "text")).getStatus()).isEqualTo(405);
        verifyNoInteractions(templates);
    }

    @ParameterizedTest
    @ValueSource(strings = {" Save ", "Delete", "Edit"})
    void shouldRefuseAnOperation_atTheAddressOfThePage(String operation) throws Exception {
        MockHttpServletRequest request = request("GET", "", "FAKE stored", null);
        request.setParameter("dboperation", operation);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(templates);
    }

    @Test
    void shouldListTheTemplates_whenThePageOpens() throws Exception {
        MockHttpServletRequest page = answered(request("GET", "", null, null));

        assertThat(page.getAttribute("allTemplates")).isEqualTo(List.of(stored));
        assertThat(page.getAttribute("editTemplate")).isNull();
        assertThat(page.getAttribute("result")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldOpenTheChosenTemplate_onEdit(String method) throws Exception {
        assertThat(answered(request(method, "Edit", "FAKE stored", null)).getAttribute("editTemplate")).isSameAs(stored);
    }

    /** The list has no entry before the first template is stored, so the form sends no name. */
    @Test
    void shouldShowAnEmptyForm_whenThereIsNothingToEdit() throws Exception {
        when(templates.findAll()).thenReturn(List.of());

        assertThat(answered(request("POST", "Edit", null, null)).getAttribute("editTemplate")).isNull();
    }

    @Test
    void shouldAddATemplateOfTheProvider_whenTheNameIsNew() throws Exception {
        MockHttpServletRequest page = answered(request("POST", "Save", "FAKE new", "FAKE text"));

        ArgumentCaptor<EncounterTemplate> added = ArgumentCaptor.captor();
        verify(templates).persist(added.capture());
        assertThat(added.getValue()).extracting(EncounterTemplate::getEncounterTemplateName,
                        EncounterTemplate::getEncounterTemplateValue, EncounterTemplate::getCreatorProviderNo)
                .containsExactly("FAKE new", "FAKE text", "999998");
        assertThat(added.getValue().getCreatedDate()).isNotNull();
        assertThat(page.getAttribute("result")).isEqualTo("admin.providertemplate.msgSaved");
        logActionMock.verify(() -> LogAction.addLog("999998", "update", "encounterTemplate", "FAKE new", "192.0.2.1"));
    }

    @Test
    void shouldChangeOnlyTheText_whenTheTemplateExists() throws Exception {
        answered(request("POST", "Save", "FAKE stored", "text after"));

        verify(templates).merge(stored);
        assertThat(stored.getEncounterTemplateValue()).isEqualTo("text after");
        assertThat(stored.getCreatorProviderNo()).isEqualTo("101");
    }

    @ParameterizedTest
    @CsvSource({"Save,", "Save,'  '", "Delete,", "Delete,''"})
    void shouldAskForTheName_whenItIsMissing(String operation, String name) throws Exception {
        MockHttpServletRequest page = answered(request("POST", operation, name, "FAKE text"));

        assertThat(page.getAttribute("result")).isEqualTo("admin.providertemplate.msgNameRequired");
        verify(templates).findAll();
        verifyNoMoreInteractions(templates);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"true, admin.providertemplate.msgDeleted", "false, admin.providertemplate.msgNotFound"})
    void shouldTellWhetherItDeleted_onDelete(boolean exists, String result) throws Exception {
        when(templates.remove("FAKE stored")).thenReturn(exists);

        assertThat(answered(request("POST", "Delete", "FAKE stored", "text")).getAttribute("result")).isEqualTo(result);
        if (exists) {
            logActionMock.verify(() -> LogAction.addLog("999998", "delete", "encounterTemplate", "FAKE stored", "192.0.2.1"));
        }
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @CsvSource({"Save, admin.providertemplate.msgSaveFailed", "Delete, admin.providertemplate.msgDeleteFailed"})
    void shouldSayWhatFailedAndKeepTheText_whenTheDatabaseFails(String operation, String reason) throws Exception {
        doThrow(new IllegalStateException("FAKE private detail")).when(templates).persist(any());
        when(templates.remove("FAKE new")).thenThrow(new IllegalStateException("FAKE private detail"));

        try (LogCapture log = LogCapture.forLogger(ProviderTemplateController.class)) {
            MockHttpServletRequest page = answered(request("POST", operation, "FAKE new", "FAKE text"));

            assertThat(page.getAttribute("result")).isEqualTo(reason);
            assertThat((EncounterTemplate) page.getAttribute("editTemplate"))
                    .extracting(EncounterTemplate::getEncounterTemplateName, EncounterTemplate::getEncounterTemplateValue)
                    .containsExactly("FAKE new", "FAKE text");
            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException")
                    .doesNotContain("FAKE private detail", "FAKE text");
        }
        logActionMock.verifyNoInteractions();
    }
}
