/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("dxresearch")
class DxResearchQuickListInputUnitTest extends CarlosUnitTestBase {
    private static final String OPEN = "/oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems";
    private static final String ADD = "/oscarResearch/oscarDxResearch/dxResearchAddQuickListItems";
    private static final String REMOVE = "/oscarResearch/oscarDxResearch/dxResearchRemoveQuickListItems";
    private static final String EDITOR = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchEditQuickList.jsp";
    private static final String NAME = "FAKE diagnosis list";

    private SecurityInfoManager rights;
    private QuickListDao lists;
    private Icd9Dao icd9;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_dxresearch"), anyString(), isNull(String.class))).thenReturn(true);
        lists = createAndRegisterMock(QuickListDao.class);
        icd9 = createAndRegisterMock(Icd9Dao.class);
        pages = PageServletFixture.withRegisteredMocks(DxQuickListController.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"FAKE\nname"})
    void shouldRejectAnInvalidNameWithoutReplacingTheOpenList(String name) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", OPEN);
        if (name != null) {
            request.setParameter("quickListName", name);
        }

        try (var items = mockConstruction(dxQuickListItemsHandler.class);
                var systems = mockConstruction(dxResearchCodingSystem.class)) {
            assertThat(pages.send(request).getStatus()).isEqualTo(400);
            assertThat(items.constructed()).isEmpty();
            assertThat(systems.constructed()).isEmpty();
        }
    }

    @Test
    void shouldOpenTheNamedListInTheEditor() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", OPEN);
        request.setParameter("quickListName", NAME);

        try (var items = mockConstruction(dxQuickListItemsHandler.class);
                var systems = mockConstruction(dxResearchCodingSystem.class)) {
            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(EDITOR);
            assertThat(request.getAttribute("quickListName")).isEqualTo(NAME);
            assertThat(request.getAttribute("allQuickListItems")).isSameAs(items.constructed().getFirst());
            assertThat(request.getAttribute("codingSystem")).isSameAs(systems.constructed().getFirst());
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"4", "FAKE-system", "ICD9"})
    void shouldRejectAnUnknownCodingSystemBeforeChangingTheList(String system) throws Exception {
        assertThat(pages.send(add(system)).getStatus()).isEqualTo(400);

        verifyNoInteractions(lists, icd9);
    }

    @Test
    void shouldSaveACodeFromTheSelectedSystemUnderTheSignedInProvider() throws Exception {
        doReturn(new Icd9()).when(icd9).findByCode("401");

        assertThat(pages.send(add("icd9")).getForwardedUrl()).isEqualTo(OPEN);

        ArgumentCaptor<QuickList> saved = ArgumentCaptor.forClass(QuickList.class);
        verify(lists).persist(saved.capture());
        QuickList item = saved.getValue();
        assertThat(item.getQuickListName()).isEqualTo(NAME);
        assertThat(item.getCodingSystem()).isEqualTo("icd9");
        assertThat(item.getDxResearchCode()).isEqualTo("401");
        assertThat(item.getCreatedByProvider()).isEqualTo("999998");
    }

    @Test
    void shouldRemoveTheSelectedPairWithoutAnAddCodingSystem() throws Exception {
        QuickList item = new QuickList();
        item.setId(7);
        when(lists.findByNameResearchCodeAndCodingSystem(NAME, "401", "icd9")).thenReturn(List.of(item));
        MockHttpServletRequest request = pages.signedIn("POST", REMOVE);
        request.setParameter("quickListName", NAME);
        request.setParameter("quickListItems", "icd9,401");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(OPEN);
        verify(lists).remove(7);
        verifyNoInteractions(icd9);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"FAKE\nname"})
    void shouldRejectAnInvalidName_whenAddingOrRemoving(String name) throws Exception {
        MockHttpServletRequest addRequest = add("icd9");
        MockHttpServletRequest removeRequest = pages.signedIn("POST", REMOVE);
        removeRequest.setParameter("quickListItems", "icd9,401");
        if (name == null) {
            addRequest.removeParameter("quickListName");
        } else {
            addRequest.setParameter("quickListName", name);
            removeRequest.setParameter("quickListName", name);
        }

        assertThat(pages.send(addRequest).getStatus()).isEqualTo(400);
        assertThat(pages.send(removeRequest).getStatus()).isEqualTo(400);
        verifyNoInteractions(lists, icd9);
    }

    @Test
    void shouldRejectANameLongerThanOneHundredCharacters_whenAddingOrRemoving() throws Exception {
        String tooLong = "a".repeat(101);
        MockHttpServletRequest addRequest = add("icd9");
        addRequest.setParameter("quickListName", tooLong);
        MockHttpServletRequest removeRequest = pages.signedIn("POST", REMOVE);
        removeRequest.setParameter("quickListName", tooLong);
        removeRequest.setParameter("quickListItems", "icd9,401");

        assertThat(pages.send(addRequest).getStatus()).isEqualTo(400);
        assertThat(pages.send(removeRequest).getStatus()).isEqualTo(400);
        verifyNoInteractions(lists, icd9);
    }

    @Test
    void shouldAcceptANameOfOneHundredCharacters_whenAdding() throws Exception {
        String maxName = "a".repeat(100);
        doReturn(new Icd9()).when(icd9).findByCode("401");
        MockHttpServletRequest addRequest = add("icd9");
        addRequest.setParameter("quickListName", maxName);

        assertThat(pages.send(addRequest).getForwardedUrl()).isEqualTo(OPEN);

        ArgumentCaptor<QuickList> saved = ArgumentCaptor.forClass(QuickList.class);
        verify(lists).persist(saved.capture());
        assertThat(saved.getValue().getQuickListName()).isEqualTo(maxName);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "icd9", "icd9,", ",401", " ,401", "icd9,\t", "icd9,401,250", ","})
    void shouldRejectAMalformedPair_whenRemoving(String pair) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", REMOVE);
        request.setParameter("quickListName", NAME);
        request.setParameter("quickListItems", "icd9,401", pair);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(lists, icd9);
    }

    @Test
    void shouldRefuseBeforeValidation_whenWriteRightIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_dxresearch"), eq("w"), isNull(String.class))).thenReturn(false);
        MockHttpServletRequest invalidAdd = add("INVALID");
        invalidAdd.setParameter("quickListName", "FAKE\nname");
        MockHttpServletRequest invalidRemove = pages.signedIn("POST", REMOVE);
        invalidRemove.setParameter("quickListName", "FAKE\nname");
        invalidRemove.setParameter("quickListItems", "icd9,");

        assertThat(pages.send(invalidAdd).getStatus()).isEqualTo(403);
        assertThat(pages.send(invalidRemove).getStatus()).isEqualTo(403);
        verifyNoInteractions(lists, icd9);
    }

    @Test
    void shouldDoNothing_whenRemovingWithNoSelectedItems() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", REMOVE);
        request.setParameter("quickListName", NAME);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(OPEN);
        verifyNoInteractions(lists, icd9);
    }

    private MockHttpServletRequest add(String system) {
        MockHttpServletRequest request = pages.signedIn("POST", ADD);
        request.setParameter("quickListName", NAME);
        request.setParameter("xml_research1", "401");
        if (system != null) {
            request.setParameter("selectedCodingSystem", system);
        }
        return request;
    }
}
