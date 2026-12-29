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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * A Messenger PDF download returns a document of the message its attachment list was opened for
 * (issue #4673). It used to read the list from the session, where the list last opened in any
 * window had put its message's PDFs.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("messenger")
@DisplayName("Messenger PDF attachment download")
class MsgViewPDFControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private SecurityInfoManager securityInfoManager;
    private MessageTblDao messageTblDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        messageTblDao = createAndRegisterMock(MessageTblDao.class);
        createAndRegisterMock(MessageListDao.class);
        createAndRegisterMock(OscarCommLocationsDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("101");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_msg"), eq("r"), isNull())).thenReturn(true);

        request = new MockHttpServletRequest("POST", "/carlos/messenger/ViewPDFFile");
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(messageTblDao.find(100)).thenReturn(message(pdf("FAKEPATIENTAFIRST"), pdf("FAKEPATIENTASECOND")));
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        servletActionContextMock.close();
    }

    @Test
    void shouldStreamTheNamedMessagesDocument_whenAnotherViewerWindowOpenedLater() throws Exception {
        // Another viewer window opened another patient's message after this list was shown; the
        // old code read that list from the session.
        request.getSession().setAttribute("PDFAttachment", pdfList(pdf("FAKEPATIENTBFIRST")));

        String result = download("100", "1");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsString(StandardCharsets.US_ASCII)).isEqualTo("%PDF-1.4 FAKEPATIENTASECOND");
        // The action streamed the bytes itself: no result page may follow them.
        assertThat(result).isEqualTo(PageSupport.NONE);
    }

    @Test
    void shouldStreamNothing_whenNoMessageIsNamed() throws Exception {
        request.getSession().setAttribute("PDFAttachment", pdfList(pdf("FAKEPATIENTBFIRST")));

        String result = download(null, "0");

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldStreamNothing_whenTheMessageHasNoPdfs() throws Exception {
        MessageTbl withoutPdfs = new MessageTbl();
        withoutPdfs.setSentByNo("101");
        when(messageTblDao.find(200)).thenReturn(withoutPdfs);

        String result = download("200", "0");

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldAnswerNotFound_whenTheIndexIsBeyondTheMessagesPdfs() throws Exception {
        String result = download("100", "2");

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldAnswerBadRequest_whenTheIndexIsNotANumber() throws Exception {
        String result = download("100", "first");

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(messageTblDao);
    }

    /**
     * A chart item that could not be printed is stored with an empty content, older ones with the word
     * "null"; the last value is the Base64 of a plain text.
     */
    @ParameterizedTest(name = "content={0}")
    @ValueSource(strings = {"", "null", "RkFLRSBwbGFpbiB0ZXh0Lg=="})
    void shouldSayWhyThereIsNoDocument_whenTheStoredContentIsNotAPdf(String content) throws Exception {
        when(messageTblDao.find(300)).thenReturn(message(pdf("FAKEPATIENTAFIRST"), content));

        String result = download("300", "1");

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("error.refusal.messageAttachmentNotPdf");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldStreamTheOtherDocuments_whenOneAttachmentCouldNotBeConverted() throws Exception {
        when(messageTblDao.find(300)).thenReturn(message("", pdf("FAKEPATIENTASECOND")));

        download("300", "1");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString(StandardCharsets.US_ASCII)).isEqualTo("%PDF-1.4 FAKEPATIENTASECOND");
    }

    @Test
    void shouldStreamTheStoredBytes_whenAFewBytesPrecedeThePdfHeader() throws Exception {
        // PDF readers accept this, so a document that opened before must still open.
        when(messageTblDao.find(300)).thenReturn(message(encoded("\r\n%PDF-1.4 FAKEPATIENTAFIRST")));

        download("300", "0");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString(StandardCharsets.US_ASCII)).isEqualTo("\r\n%PDF-1.4 FAKEPATIENTAFIRST");
    }

    @Test
    void shouldRefuseTheDownload_whenMessengerReadIsMissing() {
        when(securityInfoManager.hasPrivilege(any(), eq("_msg"), eq("r"), isNull())).thenReturn(false);

        assertThatThrownBy(() -> download("100", "0"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_msg)");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private String download(String messageId, String fileId) throws Exception {
        MsgViewPDFController action = newController(MsgViewPDFController.class);
        action.setAttId(messageId);
        action.setFile_id(fileId);
        return action.execute();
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
