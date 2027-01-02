/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class SearchProviderAutoComplete2ActionUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"", "providerKeyword", "query", "name", "term", "labSearch"})
    void shouldReturnEmptyResultsOnlyAfterAuthorization_whenSearchIsMissingOrBlank(String key) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var providers = createAndRegisterMock(ProviderDataDao.class);
        var actor = mock(LoggedInInfo.class);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        boolean lab = "term".equals(key) || "labSearch".equals(key);
        if (lab) request.setParameter("method", "labSearch");
        if (!key.isEmpty() && !"labSearch".equals(key)) request.setParameter(key, "  ");
        try (var context = mockStatic(ServletActionContext.class);
             var search = mockStatic(ProviderData.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            var action = new SearchProviderAutoComplete2Action();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.hasPrivilege(actor, "_admin", "r", null)).thenReturn(true);
            action.execute();
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getContentAsString()).isEqualTo(lab ? "[]" : "{\"results\":[]}");
            verifyNoInteractions(providers);
            search.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRunProviderLookup_whenSearchHasText(boolean lab) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var providers = createAndRegisterMock(ProviderDataDao.class);
        var actor = mock(LoggedInInfo.class);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(actor, "_admin", "r", null)).thenReturn(true);
        if (lab) request.setParameter("method", "labSearch");
        request.setParameter(lab ? "term" : "query", "Example");
        try (var context = mockStatic(ServletActionContext.class);
             var search = mockStatic(ProviderData.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            new SearchProviderAutoComplete2Action().execute();
            if (lab) {
                verify(providers).findByName(null, "Example", true);
            } else {
                search.verify(() -> ProviderData.searchProvider("Example", true));
            }
            assertThat(response.getContentType()).startsWith("application/json");
        }
    }
}
