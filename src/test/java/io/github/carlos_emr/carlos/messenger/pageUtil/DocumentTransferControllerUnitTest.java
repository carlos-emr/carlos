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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Items of a chart that are sent with a new message.
 *
 * @since 2026-04-13
 */
@Tag("unit")
@Tag("messenger")
@DisplayName("Sending items of a chart")
class DocumentTransferControllerUnitTest extends CarlosUnitTestBase {

    private static final String ITEMS = "<root><table>"
            + "<item itemId=\"1\" removable=\"true\">FAKE a</item><item itemId=\"11\" removable=\"true\">FAKE b</item></table></root>";

    private final DocumentTransferViewModelAssembler viewModelAssembler = mock(DocumentTransferViewModelAssembler.class);
    private final DocumentTransferController controller = new DocumentTransferController(viewModelAssembler);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void openThePages() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(viewModelAssembler.assemble(any(), eq(101), anyString()))
                .thenReturn(new DocumentTransferSelectViewModel(
                        MsgCommxml.encode64(ITEMS),
                        List.of(),
                        new MessageAttachmentViewModel.Settings("/carlos/messenger/img/plus.gif",
                                "/carlos/messenger/img/minus.gif", "")));
        pages = PageServletFixture.with(rights, DocumentTransferController.class, () -> controller);
        request = pages.signedIn("POST", "/messenger/Transfer/PostItems");
    }

    @AfterEach
    void closeThePages() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"chooseItems, w", "sendItems, w"})
    void shouldNeedTheRightOnMessages_forEachOperation(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_msg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheItems_forBothMethods(String method) throws Exception {
        MockHttpServletRequest req = pages.signedIn(method, "/messenger/Transfer/SelectItems");
        req.setParameter("val2", "101");
        assertThat(pages.send(req).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/messenger/Transfer/SelectItems.jsp");
    }

    @Test
    void shouldAnswer400_whenNoValidPatientIsNamed() throws Exception {
        assertThat(pages.send(pages.signedIn("GET", "/messenger/Transfer/SelectItems")).getStatus())
                .isEqualTo(400);
    }

    @Test
    void shouldOpenANewComposeWindowWithTheTickedItems_whenTheyAreSent() throws Exception {
        request.setParameter("xmlDoc", MsgCommxml.encode64(ITEMS));
        request.setParameter("item11", "on");
        request.setParameter("itemfoo", "on");
        request.setParameter("item1", "off");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).startsWith("/carlos/messenger/ViewCreateMessage?attachmentKey=");
        String key = response.getRedirectedUrl().substring(response.getRedirectedUrl().indexOf('=') + 1);
        assertThat(MsgAttachmentStaging.isKey(key)).isTrue();
        assertThat(MsgAttachmentStaging.peek(request.getSession(), key).itemAttachment())
                .contains("itemId=\"11\"").doesNotContain("itemId=\"1\"");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "bm90IHhtbA==")
    void shouldAnswer400AndKeepNothing_whenThereIsNoReadableList(String document) throws Exception {
        if (document != null) {
            request.setParameter("xmlDoc", document);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertThat(Collections.list(request.getSession().getAttributeNames()))
                .noneMatch(name -> name.startsWith(MsgAttachmentStaging.class.getName()));
    }

    @Test
    void shouldRefuseGet_whenItemsAreSent() throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn("GET", "/messenger/Transfer/PostItems"));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }
}
