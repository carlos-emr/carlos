/* Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxCodeSearchController.Match;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** The windows of the disease registry that search a code and open a quick list. */
@Tag("unit")
@Tag("dxresearch")
class DxCodeSearchControllerUnitTest extends CarlosUnitTestBase {

    private static final String ROOT = "/oscarResearch/oscarDxResearch/";
    private static final String SEARCH = ROOT + "dxResearchCodeSearch";

    private SecurityInfoManager rights;
    private DxDao codes;
    private QuickListDao lists;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_dxresearch"), eq("r"), any())).thenReturn(true);
        codes = createAndRegisterMock(DxDao.class);
        lists = createAndRegisterMock(QuickListDao.class);
        pages = PageServletFixture.withRegisteredMocks(DxCodeSearchController.class, DxQuickListController.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldTickTheCodeThatWasTyped_inTheListOfTheMatches() throws Exception {
        when(codes.findCodingSystemDescription(eq("icd9"), eq(new String[]{"250", "", "diabetes mellitus", "", ""})))
                .thenReturn(List.of(new Object[]{"250", "FAKE diabetes"}, new Object[]{"2500", "FAKE without complication"}));
        MockHttpServletRequest request = search("icd9");
        request.setParameter("xml_research1", "250");
        request.setParameter("xml_research2", "<b>250</b>");
        request.setParameter("xml_research3", "diabetes mellitus");

        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchCodeSearch.jsp");

        assertThat(request.getAttribute("codeType")).isEqualTo("icd9");
        assertThat(request.getAttribute("allMatchedCodes")).isEqualTo(List.of(
                new Match("250", "FAKE diabetes", true), new Match("2500", "FAKE without complication", false)));
        // Nothing stays in the session, where the search of another window would replace it.
        assertThat(request.getSession().getAttribute("codeType")).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"FAKE-system", "ICD9"})
    void shouldRefuseTheSearch_forAnUnknownCodeSystem(String system) throws Exception {
        assertThat(pages.send(search(system)).getStatus()).isEqualTo(400);

        verifyNoInteractions(codes);
    }

    @Test
    void shouldOfferTheLists_withoutTheSession() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", ROOT + "dxResearchLoadQuickList");

        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchSelectQuickList.jsp");

        verify(lists).findDistinct();
        assertThat(request.getAttribute("allQuickLists")).isNotNull();
        assertThat(request.getSession().getAttribute("allQuickLists")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"dxResearchCodeSearch", "dxResearchLoadQuickList", "dxResearchLoadQuickListItems"})
    void shouldReadNothing_whenTheRightIsMissing(String window) throws Exception {
        when(rights.hasPrivilege(any(), eq("_dxresearch"), eq("r"), any())).thenReturn(false);
        MockHttpServletRequest request = pages.signedIn("GET", ROOT + window);
        request.setParameter("codeType", "icd9");
        request.setParameter("quickListName", "FAKE list");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(codes, lists);
    }

    private MockHttpServletRequest search(String system) {
        MockHttpServletRequest request = pages.signedIn("GET", SEARCH);
        if (system != null) {
            request.setParameter("codeType", system);
        }
        return request;
    }
}
