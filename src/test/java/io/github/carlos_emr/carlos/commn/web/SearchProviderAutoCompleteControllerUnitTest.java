/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The two lists of providers that search fields read. */
@Tag("unit")
@DisplayName("The search for a provider")
class SearchProviderAutoCompleteControllerUnitTest {

    private static final String SEARCH = "/provider/SearchProvider";
    private static final String FOR_LAB = "/provider/SearchProviderForLab";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderDataDao providers = mock(ProviderDataDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void prepare() {
        pages = PageServletFixture.with(rights, SearchProviderAutoCompleteController.class,
                () -> new SearchProviderAutoCompleteController(providers));
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), any())).thenReturn(true);
        ProviderData found = new ProviderData();
        found.set("101");
        found.setLastName("FAKE-Smith");
        found.setFirstName("Ann");
        found.setOhipNo("999101");
        when(providers.findByName(any(), any(), eq(true))).thenReturn(List.of(found));
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private MockHttpServletResponse send(String verb, String address, String name, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, address);
        if (name != null) request.setParameter(name, value);
        return pages.send(request);
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @ParameterizedTest
    @CsvSource({"POST, query", "GET, query", "GET, name", "GET, providerKeyword"})
    void shouldListTheProviders_underEachNameOfTheWords(String verb, String name) throws Exception {
        assertThat(json(send(verb, SEARCH, name, "FAKE-Smith"))).isEqualTo(new ObjectMapper().readTree("""
                {"results": [{"providerNo": "101", "firstName": "Ann", "lastName": "FAKE-Smith", "ohipNo": "999101"}]}"""));
        verify(providers).findByName(null, "FAKE-Smith", true);
    }

    @Test
    void shouldListLabelsAndNumbers_forALab() throws Exception {
        assertThat(json(send("GET", FOR_LAB, "term", "FAKE-Smith"))).isEqualTo(new ObjectMapper().readTree("""
                [{"label": "FAKE-Smith, Ann", "value": "101"}]"""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE-Smith,Ann", " FAKE-Smith , Ann ", "FAKE-Smith,Ann,MD"})
    void shouldSearchBothNames_whenTheyAreSeparatedByAComma(String typed) throws Exception {
        json(send("GET", FOR_LAB, "term", typed));

        verify(providers).findByName("Ann", "FAKE-Smith", true);
    }

    @Test
    void shouldSearchTheLastName_whenNothingFollowsTheComma() throws Exception {
        json(send("POST", SEARCH, "query", "FAKE-Smith,"));

        verify(providers).findByName("", "FAKE-Smith", true);
    }

    @ParameterizedTest
    @ValueSource(strings = {SEARCH, FOR_LAB})
    void shouldRefuse_withoutWordsOrWithoutTheRight(String address) throws Exception {
        assertThat(send("GET", address, null, null).getStatus()).isEqualTo(400);

        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), any())).thenReturn(false);
        assertThat(send("GET", address, "term", "FAKE").getStatus()).isEqualTo(403);

        verifyNoInteractions(providers);
    }

    @Test
    void shouldRefuseTheOlderForm_ofTheSearchForALab() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", SEARCH);
        request.setParameter("method", "labSearch");
        request.setParameter("term", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(providers);
    }
}
