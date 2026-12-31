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
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("dxresearch")
class DxQuickListControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADD = "/oscarResearch/oscarDxResearch/dxResearchAddQuickListItems";
    private static final String REMOVE = "/oscarResearch/oscarDxResearch/dxResearchRemoveQuickListItems";
    private static final String SHOW_ITEMS = "/oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems";

    private QuickListDao quickLists;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        SecurityInfoManager rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        quickLists = createAndRegisterMock(QuickListDao.class);
        Icd9Dao icd9 = createAndRegisterMock(Icd9Dao.class);
        when(icd9.findByCode("250")).thenReturn(new Icd9());
        when(icd9.findByCode("401")).thenReturn(new Icd9());
        pages = PageServletFixture.withRegisteredMocks(DxQuickListController.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldAddEveryTypedCode_underTheNameOfTheList() throws Exception {
        assertThat(pages.send(typed("250", "", "401")).getForwardedUrl()).isEqualTo(SHOW_ITEMS);

        assertThat(added()).extracting(QuickList::getQuickListName, QuickList::getCodingSystem,
                        QuickList::getDxResearchCode, QuickList::getCreatedByProvider)
                .containsExactly(tuple("FAKE list", "icd9", "250", "999998"), tuple("FAKE list", "icd9", "401", "999998"));
    }

    @Test
    void shouldAddTheOthers_whenACodeDoesNotExist() throws Exception {
        MockHttpServletRequest request = typed("999x", "250");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(SHOW_ITEMS);

        assertThat(request.getAttribute("actionErrors")).asInstanceOf(LIST).containsExactly("999x is an invalid icd9 code");
        assertThat(added()).extracting(QuickList::getDxResearchCode).containsExactly("250");
    }

    @Test
    void shouldNotAddACodeTwice_toTheSameList() throws Exception {
        when(quickLists.findByNameResearchCodeAndCodingSystem("FAKE list", "250", "icd9")).thenReturn(List.of(new QuickList()));

        pages.send(typed("250"));

        verify(quickLists, never()).persist(any());
    }

    @Test
    void shouldRemoveTheMarkedItems_andNoOthers() throws Exception {
        when(quickLists.findByNameResearchCodeAndCodingSystem("FAKE list", "250", "icd9")).thenReturn(List.of(stored(7)));
        when(quickLists.findByNameResearchCodeAndCodingSystem("FAKE list", "K86", "ichppccode")).thenReturn(List.of(stored(9)));

        assertThat(pages.send(marked("icd9,250", "ichppccode,K86")).getForwardedUrl()).isEqualTo(SHOW_ITEMS);

        verify(quickLists).remove(7);
        verify(quickLists).remove(9);
    }

    @Test
    void shouldShowTheListAgain_whenNothingIsMarked() throws Exception {
        assertThat(pages.send(marked()).getForwardedUrl()).isEqualTo(SHOW_ITEMS);

        verifyNoInteractions(quickLists);
    }

    @Test
    void shouldRemoveNothing_whenAMarkedItemHasNoCode() throws Exception {
        assertThat(pages.send(marked("icd9,250", "icd9")).getStatus()).isEqualTo(400);

        verifyNoInteractions(quickLists);
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, REMOVE})
    void shouldRefuseTheChange_withoutTheNameOfAList(String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("quickListName", "");
        request.setParameter("selectedCodingSystem", "icd9");
        request.setParameter("xml_research1", "250");
        request.setParameter("quickListItems", "icd9,250");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(quickLists);
    }

    /** What the editor sends for up to five typed ICD-9 codes. */
    private MockHttpServletRequest typed(String... codes) {
        MockHttpServletRequest request = pages.signedIn("POST", ADD);
        request.setParameter("quickListName", "FAKE list");
        request.setParameter("selectedCodingSystem", "icd9");
        for (int i = 0; i < 5; i++) {
            request.setParameter("xml_research" + (i + 1), i < codes.length ? codes[i] : "");
        }
        return request;
    }

    private MockHttpServletRequest marked(String... items) {
        MockHttpServletRequest request = pages.signedIn("POST", REMOVE);
        request.setParameter("quickListName", "FAKE list");
        if (items.length > 0) {
            request.setParameter("quickListItems", items);
        }
        return request;
    }

    private List<QuickList> added() {
        ArgumentCaptor<QuickList> items = ArgumentCaptor.forClass(QuickList.class);
        verify(quickLists, atLeastOnce()).persist(items.capture());
        return items.getAllValues();
    }

    private static QuickList stored(int id) {
        QuickList item = new QuickList();
        ReflectionTestUtils.setField(item, "id", id);
        return item;
    }
}
