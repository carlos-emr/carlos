/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeSearch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
class DemographicMergeRecordControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/WEB-INF/jsp/admin/demographicmergerecord.jsp";
    private static final List<Demographic> FOUND = List.of(new Demographic());

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, DemographicMergeRecordController.class,
                () -> new DemographicMergeRecordController(patients));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private MockHttpServletRequest search(String method) {
        MockHttpServletRequest request = servlet.signedIn(method, "/admin/DemographicMergeRecord");
        request.setParameter("keyword", "synthetic");
        return request;
    }

    @Test
    void shouldKeepInitialViewEmpty_withoutSearchParameters() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/DemographicMergeRecord");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("mergeSearchResults")).isEqualTo(List.of());
        verifyNoInteractions(patients);
    }

    @Test
    void shouldRefuseSearch_withoutWritePrivilege() throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(false);

        assertThat(servlet.send(search("POST")).getStatus()).isEqualTo(403);

        verifyNoInteractions(patients);
    }

    @ParameterizedTest
    @CsvSource({"limit1,-1", "limit1,abc", "limit1,2147483647", "limit2,0", "limit2,501", "limit2,abc",
            "search_mode,unknown", "orderby,last_name desc", "mergedOnly,unknown"})
    void shouldReturnBadRequest_forUnsupportedSearchOptions(String name, String value) throws Exception {
        MockHttpServletRequest request = search("POST");
        request.setParameter(name, value);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        if (response.getErrorMessage() != null) {
            assertThat(response.getErrorMessage()).doesNotContain("synthetic", value);
        }
        verifyNoInteractions(patients);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldSearchAllClinicPatients_afterCaisiDomainRestrictionRetired(String method) throws Exception {
        DemographicMergeSearch expected = new DemographicMergeSearch("search_name", "synthetic", "last_name", 0, 10, false);
        when(patients.searchForMerge(expected, "999998", true)).thenReturn(FOUND);
        MockHttpServletRequest request = search(method);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("mergeSearch")).isEqualTo(expected);
        assertThat(request.getAttribute("mergeSearchResults")).isSameAs(FOUND);
    }

    @Test
    void shouldListOnlyMergedRecords_whenThePageAsksForThem() throws Exception {
        DemographicMergeSearch expected = new DemographicMergeSearch("search_dob", "synthetic", "age", 20, 5, true);
        when(patients.searchForMerge(expected, "999998", true)).thenReturn(FOUND);
        MockHttpServletRequest request = search("POST");
        request.setParameter("search_mode", "search_dob");
        request.setParameter("orderby", "age");
        request.setParameter("limit1", "20");
        request.setParameter("limit2", "5");
        request.setParameter("mergedOnly", "true");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("mergeSearchResults")).isSameAs(FOUND);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldAnswerBadRequest_toTheFormerNameOfTheLimit(String method) throws Exception {
        MockHttpServletRequest request = search(method);
        request.setParameter("dboperation", "demographic_search_merged");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(patients);
    }
}
