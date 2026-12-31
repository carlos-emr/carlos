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
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.tickler.service.TicklerTextSuggestService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** The window with the ready texts for ticklers. */
@Tag("unit")
@Tag("fast")
@Tag("tickler")
class EditTicklerTextSuggestControllerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TicklerTextSuggestDao texts = mock(TicklerTextSuggestDao.class);
    private final EditTicklerTextSuggestController controller =
            new EditTicklerTextSuggestController(new TicklerTextSuggestService(texts));
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        pages = PageServletFixture.with(rights, EditTicklerTextSuggestController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String verb, String[] active, String[] inactive, boolean marked) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, "/tickler/EditTicklerTextSuggest");
        if (active != null) {
            request.setParameter("activeText", active);
        }
        if (inactive != null) {
            request.setParameter("inactiveText", inactive);
        }
        if (marked) {
            request.setParameter("suggestionValueFormat", "prefixed");
        }
        return pages.send(request);
    }

    private void save(String[] active, String[] inactive, boolean marked) throws Exception {
        assertThat(send("POST", active, inactive, marked).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/closenreload.jsp");
    }

    private static String[] list(String... entries) {
        return entries;
    }

    private List<TicklerTextSuggest> stored() {
        ArgumentCaptor<TicklerTextSuggest> stored = ArgumentCaptor.forClass(TicklerTextSuggest.class);
        verify(texts, atLeast(1)).persist(stored.capture());
        return stored.getAllValues();
    }

    @Test
    void shouldNeedTheRightToChangeTicklers_always() {
        DeclaredRights.assertNeeds(controller, "saveSuggestedTexts", "u", "_tickler");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "post"})
    void shouldChangeNothing_whenTheRequestIsNoPost(String verb) throws Exception {
        assertThat(send(verb, list("11"), list("12"), true).getStatus()).isEqualTo(405);
        verifyNoInteractions(texts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "active", "inactive"})
    void shouldRefuse_whenAListIsMissing(String sent) throws Exception {
        MockHttpServletResponse response = send("POST", "active".equals(sent) ? list("11") : null,
                "inactive".equals(sent) ? list("11") : null, true);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/failure.jsp");
        verifyNoInteractions(texts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\r\n", "0"})
    void shouldStoreNothing_forTheEntryOfAnEmptyList(String entry) throws Exception {
        save(list(entry), list(entry), false);

        verifyNoInteractions(texts);
    }

    @Test
    void shouldChangeOnlyWhetherATextIsOffered_forStoredTexts() throws Exception {
        when(texts.setActive(any(), anyBoolean())).thenReturn(true);

        save(list("11", ""), list("0", "12"), true);

        var order = inOrder(texts);
        order.verify(texts).setActive(11, true);
        order.verify(texts).setActive(12, false);
        verifyNoMoreInteractions(texts);
    }

    @Test
    void shouldStoreNewTextsExactly_withTheProviderAndTheDay() throws Exception {
        save(list("", "0", "  Active suggestion <follow-up>, twice  "), list(" ", "0", "Inactive suggestion"), false);

        assertThat(stored()).extracting(TicklerTextSuggest::getSuggestedText, TicklerTextSuggest::getActive,
                TicklerTextSuggest::getCreator).containsExactly(
                tuple("  Active suggestion <follow-up>, twice  ", true, "999998"), tuple("Inactive suggestion", false, "999998"));
        assertThat(stored()).allSatisfy(text -> assertThat(text.getCreateDate()).isNotNull());
        verify(texts, never()).setActive(any(), anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "11", "text:literal", "  Exact text  "})
    void shouldNotTakeANewTextForANumber_whenNewTextsAreMarked(String text) throws Exception {
        save(list("", "text:" + text), list("text:" + text, "text: ", "text:"), true);

        assertThat(stored()).extracting(TicklerTextSuggest::getSuggestedText, TicklerTextSuggest::getActive)
                .containsExactly(tuple(text, true), tuple(text, false));
        verifyNoMoreInteractions(texts);
    }

    @Test
    void shouldKeepTheMarkAsText_whenNewTextsAreNotMarked() throws Exception {
        save(list("text:literal"), list(""), false);

        assertThat(stored()).extracting(TicklerTextSuggest::getSuggestedText).containsExactly("text:literal");
    }

    @Test
    void shouldStoreANumberAsText_whenNoStoredTextHasIt() throws Exception {
        save(list("4711"), list(""), false);

        verify(texts).setActive(eq(4711), eq(true));
        assertThat(stored()).extracting(TicklerTextSuggest::getSuggestedText).containsExactly("4711");
    }

    @Test
    void shouldKeepTheTextsOutOfTheLog_whenTheyAreStored() throws Exception {
        try (LogCapture log = LogCapture.forLogger(TicklerTextSuggestService.class)) {
            save(list("FAKE private suggestion"), list(""), false);

            assertThat(log.messages()).isEmpty();
        }
    }
}
