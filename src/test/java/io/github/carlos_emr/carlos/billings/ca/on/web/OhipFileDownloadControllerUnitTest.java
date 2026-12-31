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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipFileDownloadService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.StoredFileDownload.OpenFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@Tag("security")
class OhipFileDownloadControllerUnitTest {

    private static final String ADDRESS = "/billing/CA/ON/OhipFileDownload";
    private static final byte[] CLAIMS = {'H', 'E', 0, (byte) 255, '\n'};

    private final OhipFileDownloadService files = mock(OhipFileDownloadService.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final OhipFileDownloadController controller = new OhipFileDownloadController(files);
    private final AtomicInteger closed = new AtomicInteger();
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void setUp() {
        audit = mockStatic(LogAction.class);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        audit.close();
    }

    private OpenFile claims(InputStream content) {
        return new OpenFile("HA123456.001", content, CLAIMS.length, closed::incrementAndGet);
    }

    private MockHttpServletResponse download(String filename) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(rights, OhipFileDownloadController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", ADDRESS);
            if (filename != null) {
                request.setParameter("filename", filename);
            }
            return pages.send(request);
        }
    }

    @Test
    void shouldNeedTheRightToSeeBills_likeThePageWithTheLinks() {
        DeclaredRights.assertNeeds(controller, "send", "r", "_billing");
        assertThat(DeclaredMethods.of(OhipFileDownloadController.class, "send")).containsExactlyInAnyOrder("GET", "HEAD");
    }

    @Test
    void shouldLookForNoFile_whenTheRightIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(false);

        assertThat(download("HA123456.001").getStatus()).isEqualTo(403);
        verifyNoInteractions(files);
    }

    @Test
    void shouldSendTheFileUnchanged_andEnterWhoReadIt() throws Exception {
        when(files.open(any(), eq("HA123456.001"))).thenReturn(claims(new ByteArrayInputStream(CLAIMS)));

        MockHttpServletResponse response = download("HA123456.001");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).containsExactly(CLAIMS);
        assertThat(response.getContentType()).startsWith("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"HA123456.001\"");
        assertThat(response.getContentLengthLong()).isEqualTo(CLAIMS.length);
        assertThat(closed.get()).isOne();
        audit.verify(() -> LogAction.addLog(any(), eq(LogConst.READ), eq(LogConst.CON_OHIP), eq("HA123456.001"), any()));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new FileValidationException("FAKE reason"), 400, "Invalid filename parameter."),
                Arguments.of(new FileNotFoundException("FAKE reason"), 404, "Download file not found."),
                Arguments.of(BillingFileWriteException.forReason(BillingFileWriteException.Reason.IMPORTED_FILE_UNRESOLVED, null),
                        409, BillingFileWriteException.Reason.IMPORTED_FILE_UNRESOLVED.publicMessage()),
                Arguments.of(BillingFileWriteException.forReason(BillingFileWriteException.Reason.BUSY, null),
                        409, BillingFileWriteException.Reason.BUSY.publicMessage()));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void shouldAnswerWithoutADownload_whenThereIsNoFileToSend(Exception failure, int status, String message) throws Exception {
        when(files.open(any(), any())).thenThrow(failure);

        MockHttpServletResponse response = download("HA123456.001");

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getErrorMessage()).isEqualTo(message);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        audit.verifyNoInteractions();
    }

    @Test
    void shouldShowTheRefusal_whenTheBillsAreOfOtherProviders() throws Exception {
        when(files.open(any(), any())).thenThrow(new SecurityException("FAKE reason"));

        MockHttpServletResponse response = download("HA123456.001");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        audit.verifyNoInteractions();
    }

    @Test
    void shouldRefuseTheRequest_withoutAName() throws Exception {
        assertThat(download(null).getStatus()).isEqualTo(400);
        verifyNoInteractions(files);
    }

    @Test
    void shouldCloseTheFile_whenTheBrowserIsGone() throws Exception {
        IOException gone = new IOException("FAKE disconnect");
        when(files.open(any(), any())).thenReturn(claims(new InputStream() {
            @Override
            public int read() throws IOException {
                throw gone;
            }
        }));

        assertThatThrownBy(() -> controller.send("HA123456.001", new LoggedInInfo(), new MockHttpServletRequest(),
                new MockHttpServletResponse())).isSameAs(gone);
        assertThat(closed.get()).isOne();
    }
}
