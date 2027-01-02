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

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;

import jakarta.servlet.http.HttpSession;

import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What came with a message is read from the message that the request names, never from the session, which another
 * window can have filled (issue #4673), and only for somebody who may open this message.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("messenger")
@DisplayName("Attachments of a message")
class MessageAttachmentControllerUnitTest extends CarlosUnitTestBase {

    private MessageAttachmentController controller;
    private SecurityInfoManager securityInfoManager;
    private MessageTblDao messageTblDao;
    private PreviewPdfViewModelAssembler previewPdfAssembler;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        messageTblDao = createAndRegisterMock(MessageTblDao.class);
        MessageListDao messageListDao = createAndRegisterMock(MessageListDao.class);
        OscarCommLocationsDao oscarCommLocationsDao = createAndRegisterMock(OscarCommLocationsDao.class);
        MsgDemoMapDao msgDemoMapDao = createAndRegisterMock(MsgDemoMapDao.class);
        previewPdfAssembler = mock(PreviewPdfViewModelAssembler.class);
        controller = new MessageAttachmentController(
                new MsgAttachmentAccess(messageTblDao, oscarCommLocationsDao, messageListDao, msgDemoMapDao, securityInfoManager),
                previewPdfAssembler);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("101");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_msg"), eq("r"), isNull())).thenReturn(true);
        when(previewPdfAssembler.canAccessPatient(any(), eq(101))).thenReturn(true);

        request = new MockHttpServletRequest("POST", "/carlos/messenger/ViewPDFFile");
        response = new MockHttpServletResponse();

        when(messageTblDao.find(100)).thenReturn(message(pdf("FAKEPATIENTAFIRST"), pdf("FAKEPATIENTASECOND")));
    }

    @Test
    void shouldStreamTheNamedMessagesDocument_whenAnotherViewerWindowOpenedLater() throws Exception {
        // Another viewer window opened another patient's message after this list was shown; the
        // old code read that list from the session.
        request.getSession().setAttribute("PDFAttachment", pdfList(pdf("FAKEPATIENTBFIRST")));

        download(100, 1);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsString(StandardCharsets.US_ASCII)).isEqualTo("%PDF-1.4 FAKEPATIENTASECOND");
    }

    @Test
    void shouldStreamNothing_whenNoMessageIsNamed() throws Exception {
        request.getSession().setAttribute("PDFAttachment", pdfList(pdf("FAKEPATIENTBFIRST")));

        assertNotFound(() -> download(0, 0));
    }

    @Test
    void shouldStreamNothing_whenTheMessageHasNoPdfs() throws Exception {
        MessageTbl withoutPdfs = new MessageTbl();
        withoutPdfs.setSentByNo("101");
        when(messageTblDao.find(200)).thenReturn(withoutPdfs);

        assertNotFound(() -> download(200, 0));
        assertNotFound(() -> controller.showPdfList(200, null, loggedInInfo, new ExtendedModelMap()));
    }

    @Test
    void shouldAnswerNotFound_whenTheIndexIsNoneOfTheMessagesPdfs() {
        assertNotFound(() -> download(100, 2));
        assertNotFound(() -> download(100, -1));
    }

    @Test
    void shouldRefuseTheAttachments_forSomebodyWhoMayNotOpenTheMessage() {
        MessageTbl foreign = message(pdf("FAKEPATIENTCFIRST"));
        foreign.setSentByNo("202");
        foreign.setAttachment("<FAKE/>");
        when(messageTblDao.find(400)).thenReturn(foreign);

        assertNotFound(() -> download(400, 0));
        assertNotFound(() -> controller.showPdfList(400, null, loggedInInfo, new ExtendedModelMap()));
        assertNotFound(() -> controller.showChartItems(400, null, null, request, loggedInInfo, new ExtendedModelMap()));
    }

    @Test
    void shouldShowBothLists_forTheOwnMessage() {
        MessageTbl own = message(pdf("FAKEPATIENTAFIRST"));
        own.setAttachment("<FAKE/>");
        when(messageTblDao.find(500)).thenReturn(own);
        String key = MsgAttachmentStaging.newKey();

        ExtendedModelMap items = new ExtendedModelMap();
        assertThat(controller.showChartItems(500, null, key, request, loggedInInfo, items))
                .isEqualTo("messenger/ViewAttachment");
        assertThat(items.get("page")).isInstanceOfSatisfying(MessageAttachmentViewModel.class, page -> {
            assertThat(page.attId()).isEqualTo("500");
            assertThat(page.attachmentKey()).isEqualTo(key);
            assertThat(page.xmlDocEncoded()).isNotBlank();
            assertThat(page.tables()).isEmpty();
        });

        ExtendedModelMap pdfs = new ExtendedModelMap();
        assertThat(controller.showPdfList(500, null, loggedInInfo, pdfs)).isEqualTo("messenger/ViewPDFAttachment");
        assertThat(pdfs.get("page")).isInstanceOfSatisfying(MessagePdfAttachmentViewModel.class, page -> {
            assertThat(page.attId()).isEqualTo("500");
            assertThat(page.titles()).containsExactly("FAKE title");
        });
    }

    @Test
    void shouldKeepNoKey_whenItIsNotOneOfAMessageView() {
        MessageTbl own = message(pdf("FAKEPATIENTAFIRST"));
        own.setAttachment("<FAKE/>");
        when(messageTblDao.find(500)).thenReturn(own);
        ExtendedModelMap items = new ExtendedModelMap();

        controller.showChartItems(500, null, "not a key", request, loggedInInfo, items);

        assertThat(items.get("page")).isInstanceOfSatisfying(MessageAttachmentViewModel.class,
                page -> assertThat(page.attachmentKey()).isEmpty());
    }

    /**
     * A chart item that could not be printed is stored with an empty content, older ones with the word
     * "null"; the last value is the Base64 of a plain text.
     */
    @ParameterizedTest(name = "content={0}")
    @ValueSource(strings = {"", "null", "RkFLRSBwbGFpbiB0ZXh0Lg=="})
    void shouldSayWhyThereIsNoDocument_whenTheStoredContentIsNotAPdf(String content) throws Exception {
        when(messageTblDao.find(300)).thenReturn(message(pdf("FAKEPATIENTAFIRST"), content));

        download(300, 1);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("error.refusal.messageAttachmentNotPdf");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldStreamTheOtherDocuments_whenOneAttachmentCouldNotBeConverted() throws Exception {
        when(messageTblDao.find(300)).thenReturn(message("", pdf("FAKEPATIENTASECOND")));

        download(300, 1);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString(StandardCharsets.US_ASCII)).isEqualTo("%PDF-1.4 FAKEPATIENTASECOND");
    }

    @Test
    void shouldStreamTheStoredBytes_whenAFewBytesPrecedeThePdfHeader() throws Exception {
        // PDF readers accept this, so a document that opened before must still open.
        when(messageTblDao.find(300)).thenReturn(message(encoded("\r\n%PDF-1.4 FAKEPATIENTAFIRST")));

        download(300, 0);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString(StandardCharsets.US_ASCII)).isEqualTo("\r\n%PDF-1.4 FAKEPATIENTAFIRST");
    }

    @Test
    void shouldNeedMessengerRead_forEachAttachment() {
        for (String handler : new String[] {"showChartItems", "showPdfList", "sendPdf", "showChooser", "showChoices"}) {
            DeclaredRights.assertNeeds(controller, handler, "r", "_msg");
        }
        DeclaredRights.assertNeeds(controller, "saveChartItems", "w", "_msg");
    }

    /** Choosing what goes out with a message, with real requests. */
    @Nested
    class Choosing {

        private static final String TWO_ITEMS = "<root><table><item itemId=\"1\" removable=\"true\">FAKE a</item>"
                + "<item itemId=\"2\" removable=\"true\">FAKE b</item></table></root>";

        private PageServletFixture pages;
        private HttpSession session;

        @BeforeEach
        void openThePages() {
            when(securityInfoManager.hasPrivilege(any(), eq("_msg"), anyString(), isNull())).thenReturn(true);
            pages = PageServletFixture.with(securityInfoManager, MessageAttachmentController.class, () -> controller);
            session = pages.signedIn("POST", "/messenger/AdjustAttachments").getSession();
        }

        @AfterEach
        void closeThePages() {
            pages.close();
        }

        private MockHttpServletResponse save(String forwardKey, String document, String... boxes) throws Exception {
            MockHttpServletRequest save = pages.request("POST", "/messenger/AdjustAttachments");
            save.setSession(session);
            save.setParameter("id", "42");
            if (forwardKey != null) {
                save.setParameter(MsgAttachmentStaging.KEY_PARAMETER, forwardKey);
            }
            if (document != null) {
                save.setParameter("xmlDoc", MsgCommxml.encode64(document));
            }
            for (String box : boxes) {
                save.setParameter(box, "on");
            }
            return pages.send(save);
        }

        private void assertNothingSaved() {
            assertThat(Collections.list(session.getAttributeNames()))
                    .noneMatch(name -> name.startsWith(MsgAttachmentStaging.class.getName()));
        }

        @Test
        void shouldSaveTheTickedItemsForEachMessage_whenTwoMessagesAreOpen() throws Exception {
            String first = MsgAttachmentStaging.newKey();
            String second = MsgAttachmentStaging.newKey();

            assertThat(save(first, TWO_ITEMS, "item1", "itemfoo").getRedirectedUrl())
                    .isEqualTo("/carlos/demographic/DemographicLinkMsg");
            assertThat(save(second, TWO_ITEMS, "item2").getRedirectedUrl()).isEqualTo("/carlos/demographic/DemographicLinkMsg");

            assertThat(MsgAttachmentStaging.peek(session, first).itemAttachment())
                    .contains("itemId=\"1\"").doesNotContain("itemId=\"2\"");
            assertThat(MsgAttachmentStaging.peek(session, first).pdfAttachment()).isNull();
            assertThat(MsgAttachmentStaging.peek(session, second).itemAttachment())
                    .contains("itemId=\"2\"").doesNotContain("itemId=\"1\"");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"not-a-key", "0123456789abcdef0123456789abcdefx"})
        void shouldAnswer400AndSaveNothing_whenNoMessageIsNamed(String forwardKey) throws Exception {
            assertThat(save(forwardKey, TWO_ITEMS, "item1").getStatus()).isEqualTo(400);

            assertNothingSaved();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "not xml")
        void shouldAnswer400AndSaveNothing_whenThereIsNoReadableList(String document) throws Exception {
            assertThat(save(MsgAttachmentStaging.newKey(), document).getStatus()).isEqualTo(400);

            assertNothingSaved();
        }

        @ParameterizedTest
        @CsvSource({"POST, /messenger/attachmentFrameset, 'GET, HEAD'", "GET, /messenger/AdjustAttachments, POST"})
        void shouldRefuseTheMethod_forEachAddressWithOneOnly(String method, String address, String allowed) throws Exception {
            MockHttpServletResponse refused = pages.send(pages.signedIn(method, address));

            assertThat(refused.getStatus()).isEqualTo(405);
            assertThat(refused.getHeader("Allow").split(",\\s*")).containsExactlyInAnyOrder(allowed.split(", "));
        }

        @ParameterizedTest
        @CsvSource({"GET, /messenger/attachmentFrameset, attachmentFrameset", "GET, /messenger/PreviewPDF, generatePreviewPDF",
                "POST, /messenger/PreviewPDF, generatePreviewPDF"})
        void shouldShowTheChooser_forEachAddress(String method, String address, String page) throws Exception {
            MockHttpServletRequest req = pages.signedIn(method, address);
            if ("/messenger/PreviewPDF".equals(address)) {
                req.setParameter("demographic_no", "101");
            }
            assertThat(pages.send(req).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/messenger/" + page + ".jsp");
        }

        @Test
        void shouldRedirectToSecurityError_whenPreviewPdfHasNoValidPatient() throws Exception {
            assertThat(pages.send(pages.signedIn("GET", "/messenger/PreviewPDF")).getRedirectedUrl())
                    .isEqualTo("/carlos/securityError?type=_msg");
            MockHttpServletRequest bad = pages.signedIn("GET", "/messenger/PreviewPDF");
            bad.setParameter("demographic_no", "abc");
            assertThat(pages.send(bad).getRedirectedUrl()).isEqualTo("/carlos/securityError?type=_msg");
        }
    }

    private void download(int messageId, int fileId) throws Exception {
        controller.sendPdf(fileId, messageId, null, request, response, loggedInInfo);
    }

    private void assertNotFound(ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                refused -> assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private static String pdf(String text) {
        return encoded("%PDF-1.4 " + text);
    }

    private static String encoded(String document) {
        return Base64.getEncoder().encodeToString(document.getBytes(StandardCharsets.US_ASCII));
    }

    private static MessageTbl message(String... contents) {
        MessageTbl message = new MessageTbl();
        message.setSentByNo("101");
        message.setPdfAttachment(pdfList(contents).getBytes(StandardCharsets.UTF_8));
        return message;
    }

    private static String pdfList(String... contents) {
        MsgSessionBean records = new MsgSessionBean();
        for (String content : contents) {
            records.setAppendPDFAttachment(content, "FAKE title");
            records.setCurrentAttachmentCount(records.getCurrentAttachmentCount() + 1);
        }
        return records.getPDFAttachment();
    }
}
