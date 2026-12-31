/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Loading the print preference in both prescription workspaces")
@Tag("unit")
@Tag("rx")
class PrescriberSettingControllerUnitTest {
    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);

    @ParameterizedTest
    @ValueSource(strings = {"/rx/GetRxPageSizeInfo", "/carlosrx/GetRxPageSizeInfo"})
    void shouldSetTheSignedInProvidersPageSize_withoutRenderingAPreview(String path) throws Exception {
        UserProperty size = new UserProperty();
        size.setName(UserProperty.RX_PAGE_SIZE);
        size.setValue("PageSize.A6");
        when(properties.getProp("999998", UserProperty.RX_PAGE_SIZE)).thenReturn(size);
        when(rights.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);

        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest request = load(pages, path);

            assertNoPreview(pages.send(request));

            verify(properties).getProp("999998", UserProperty.RX_PAGE_SIZE);
            assertThat(request.getSession().getAttribute("rxPageSize")).isEqualTo("PageSize.A6");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/GetRxPageSizeInfo", "/carlosrx/GetRxPageSizeInfo"})
    void shouldClearThePreviousSize_whenTheProviderHasNoPreference(String path) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);

        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest request = load(pages, path);

            assertNoPreview(pages.send(request));

            verify(properties).getProp("999998", UserProperty.RX_PAGE_SIZE);
            assertThat(request.getSession().getAttribute("rxPageSize")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/GetRxPageSizeInfo", "/carlosrx/GetRxPageSizeInfo"})
    void shouldKeepThePreviousSize_whenPrescriptionReadIsDenied(String path) throws Exception {
        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest request = load(pages, path);

            assertThat(pages.send(request).getStatus()).isEqualTo(403);

            verifyNoInteractions(properties);
            assertThat(request.getSession().getAttribute("rxPageSize")).isEqualTo("PageSize.LETTER");
        }
    }

    @ParameterizedTest
    @CsvSource({"/rx/ViewSetDefaultAddr, addr, 3, RX_ADDR, 3", "/carlosrx/ViewSetDefaultAddr, addr, 3, RX_ADDR, 3",
            "/rx/ViewUpdateHiddenResources, hiddenResources, '', hideResources, {}",
            "/carlosrx/ViewUpdateHiddenResources, hiddenResources, '', hideResources, {}",
            "/rx/ViewUpdateHiddenResources, hiddenResources, one, hideResources, before"})
    void shouldKeepTheChoiceInTheSession_forTheUserWhoMayPrescribe(String path, String parameter, String value,
            String attribute, String expected) throws Exception {
        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest request = pages.signedIn("POST", path);
            request.setParameter(parameter, value);
            request.getSession().setAttribute(attribute, "before");
            when(rights.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);

            assertThat(pages.send(request).getStatus()).isEqualTo(403);
            assertThat(request.getSession().getAttribute(attribute)).isEqualTo("before");

            when(rights.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            assertNoPreview(pages.send(request));
            assertThat(request.getSession().getAttribute(attribute)).hasToString(expected);
        }
    }

    private PageServletFixture pages() {
        return PageServletFixture.with(rights, PrescriberSettingController.class,
                () -> new PrescriberSettingController(properties));
    }

    private static MockHttpServletRequest load(PageServletFixture pages, String path) {
        MockHttpServletRequest request = pages.signedIn("POST", path);
        request.setParameter("method", "view");
        request.getSession().setAttribute("rxPageSize", "PageSize.LETTER");
        return request;
    }

    private static void assertNoPreview(MockHttpServletResponse answer) {
        assertThat(answer.getStatus()).isEqualTo(204);
        assertThat(answer.getContentAsByteArray()).isEmpty();
        assertThat(answer.getForwardedUrl()).isNull();
        assertThat(answer.getRedirectedUrl()).isNull();
    }
}
