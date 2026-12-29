/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for the prepared-fax POST handoff helper in {@link AddEFormController}.
 *
 * <p>Both eForm fax branches (current and previous revision) route through the shared
 * {@code prepareFaxHandoff(...)} helper. These tests pin the security-relevant URL contract:
 * optional recipient parameters MUST be URL-encoded (a raw {@code &}/{@code #} would otherwise
 * split or truncate the form-action query string) and empty optional parameters MUST be omitted
 * rather than emitted as dangling {@code &recipient=} pairs.</p>
 *
 * @since 2026-06-06
 */
@DisplayName("AddEFormController prepared-fax POST handoff")
@Tag("unit")
@Tag("eform")
@Tag("security")
class AddEFormControllerFaxRedirectTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private AddEFormController action;

    @BeforeEach
    void setUp() {
        // AddEFormController resolves these managers from SpringUtils in its field initializers,
        // so they must be registered before the action is constructed (none are used by the
        // POST handoff helper under test — they only need to satisfy construction).
        registerMock(SecurityInfoManager.class, Mockito.mock(SecurityInfoManager.class));
        registerMock(EformDataManager.class, Mockito.mock(EformDataManager.class));
        registerMock(DocumentAttachmentManager.class, Mockito.mock(DocumentAttachmentManager.class));
        registerMock(EmailManager.class, Mockito.mock(EmailManager.class));

        mockRequest = new MockHttpServletRequest();
        mockRequest.setContextPath("/carlos");
        mockResponse = new MockHttpServletResponse();

        // AddEFormController reads request/response from CurrentRequest at field-init time,
        // so the static mock must be active before the action is constructed.
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        action = newController(AddEFormController.class);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    /** Returns the target of the narrow form, not a redirect that replays the saved body. */
    private String redirect(String fdid, String demoNo, String recipient, String faxNo, String letterhead)
            throws Exception {
        Method m = AddEFormController.class.getDeclaredMethod(
            "prepareFaxHandoff", String.class, String.class, String.class, String.class, String.class);
        m.setAccessible(true);
        m.invoke(action, fdid, demoNo, recipient, faxNo, letterhead);
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getHeader("Location")).isNull();
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        return (String) mockRequest.getAttribute("preparedFaxTarget");
    }

    @Test
    @DisplayName("should target a same-origin fax path with the mandatory params")
    void shouldIncludeMandatoryParams_onFaxRedirect() throws Exception {
        String url = redirect("67", "12345", null, null, null);
        assertThat(url)
            .startsWith("/carlos/fax/faxAction?method=prepareFax")
            .contains("&transactionId=67")
            .contains("&transactionType=EFORM")
            .contains("&demographicNo=12345");
    }

    @Test
    @DisplayName("should URL-encode a recipient containing query-significant characters")
    void shouldEncodeRecipient_whenContainsSpecialChars() throws Exception {
        String url = redirect("67", "12345", "Dr & Smith", null, null);
        assertThat(url)
            .contains("&recipient=Dr+%26+Smith")
            .doesNotContain("Dr & Smith");
    }

    @Test
    @DisplayName("should omit optional params when null or empty")
    void shouldOmitOptionalParams_whenNullOrEmpty() throws Exception {
        String url = redirect("67", "12345", "", null, "");
        assertThat(url)
            .doesNotContain("&recipient=")
            .doesNotContain("&recipientFaxNumber=")
            .doesNotContain("&letterheadFax=");
    }

    @Test
    @DisplayName("should encode every optional fax param when all are provided")
    void shouldEncodeAllOptionalParams_whenProvided() throws Exception {
        String url = redirect("67", "12345", "Smith", "555 1234", "Clinic#1");
        assertThat(url)
            .contains("&recipient=Smith")
            .contains("&recipientFaxNumber=555+1234")
            .contains("&letterheadFax=Clinic%231");
    }

    @Test
    void shouldRenderOnlyTheNarrowProtectedPostWithoutReplayingClinicalFields() throws Exception {
        String jsp = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/webapp/WEB-INF/jsp/eform/EFormFaxPreparation.jsp"));
        assertThat(jsp).contains("method=\"post\"", "<csrf:tokenname/>", "<csrf:tokenvalue/>",
                "${requestScope.preparedFaxTarget}", "context=\"htmlAttribute\"", "form.requestSubmit()");
        assertThat(jsp).doesNotContain("paramValues", "parameterMap", "carlos-image-link", "sendRedirect");
        assertThat(jsp.split("<input ", -1)).hasSize(2);
        assertThat(PageRoutes.of("/eform/addEForm").page("faxPreparation"))
                .isEqualTo("/WEB-INF/jsp/eform/EFormFaxPreparation.jsp");
    }
}
