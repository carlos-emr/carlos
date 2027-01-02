/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Only the address of an operation starts it. A page that names an operation at another address, such as one that was
 * open while CARLOS was updated, changes neither the outbox nor a run that is on its way. No Ministry connection.
 */
@Tag("unit")
@Tag("mcedt")
class MailboxOperationUnitTest extends CarlosUnitTestBase {

    private DelegateFactory delegates;
    private MockedStatic<ActionUtils> files;
    private PageServletFixture pages;

    @BeforeEach
    void openMailbox() {
        SecurityInfoManager rights = authorizeEndpoint("r", "_admin.billing");
        grantEndpointPrivileges(rights, "w", "_admin.billing");
        createAndRegisterMock(UserPropertyDAO.class);
        delegates = createAndRegisterMock(DelegateFactory.class);
        when(delegates.getEDTDelegateInstance()).thenReturn(mock(EDTDelegate.class));
        files = mockStatic(ActionUtils.class);
        files.when(ActionUtils::stageGeneratedClaimFiles).thenReturn(true);
        pages = PageServletFixture.withRegisteredMocks(MailboxController.class, SentFilesController.class,
                DownloadController.class, UploadController.class, PasswordController.class,
                AutomaticUploadController.class, AutomaticDownloadController.class);
    }

    @AfterEach
    void closeMailbox() {
        try (var _ = files) {
            if (pages != null) {
                pages.close();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "GET, kaimcedt, loadSentList, 400",
            "GET, upload, addNew, 400",
            "GET, upload, '', 400",
            "GET, kaichpass, changePassword, 400",
            "GET, resourceInfo, deleteFiles, 400",
            "POST, autoUpload, submitToMcedt, 400",
            "POST, autoUpload, unknown, 400",
            "POST, kaiautodl, download, 400",
            "POST, kaiautodl, cancel, 400",
            "POST, upload, deleteUpload, 405",
            "POST, download, download, 404",
            "POST, download, userDownload, 404",
            "POST, addUpload, addUpload, 404"
    })
    void shouldLeaveTheMailboxAlone_whenAnOperationIsNamedInAParameter(String verb, String address, String operation,
            int status) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, "/mcedt/" + address);
        request.setParameter("method", operation);
        request.setParameter("resourceId", "17");
        var download = new AutomaticDownload(List.of(new MailboxFile(BigInteger.valueOf(17), "FAKE", "FAKE.txt", "ER",
                ResourceStatus.DOWNLOADABLE, null)), List.of("FAKE error"));
        var upload = new AutomaticUpload(List.of(), true);
        request.getSession().setAttribute("mcedtAutomaticDownload", download);
        request.getSession().setAttribute("mcedtAutomaticUpload", upload);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getSession().getAttribute("mcedtAutomaticDownload")).isSameAs(download);
        assertThat(download.getCurrent()).isEqualTo(download.getFiles().getFirst());
        assertThat(download.errors()).containsExactly("FAKE error");
        assertThat(request.getSession().getAttribute("mcedtAutomaticUpload")).isSameAs(upload);
        verifyNoInteractions(delegates);
        files.verifyNoInteractions();
    }

    /** The page of the automatic upload never had an operation, so it reads none. */
    @ParameterizedTest
    @ValueSource(strings = {"loadSentList", "loadDownloadList", "changeDisplay", "unknown"})
    void shouldOnlyShowTheAutomaticUpload_whateverOperationIsNamed(String operation) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/mcedt/openAutoUpload");
        request.setParameter("method", operation);
        var upload = new AutomaticUpload(List.of(), true);
        request.getSession().setAttribute("mcedtAutomaticUpload", upload);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/mailbox/autoUpload.jsp");
        assertThat(request.getSession().getAttribute("mcedtAutomaticUpload")).isSameAs(upload);
        verifyNoInteractions(delegates);
        files.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"GET, kaimcedt, index", "GET, upload, index", "POST, autoUpload, autoUpload", "GET, openAutoUpload, autoUpload",
            "GET, openAddUploadMailbox, addUpload", "GET, kaichpass, changepass"})
    void shouldOpenThePage_withoutAnOperation(String verb, String address, String jsp) throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn(verb, "/mcedt/" + address));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/mailbox/" + jsp + ".jsp");
        verifyNoInteractions(delegates);
        if (address.equals("upload") || address.equals("autoUpload")) {
            files.verify(ActionUtils::stageGeneratedClaimFiles);
        } else if (address.equals("kaimcedt")) {
            files.verify(ActionUtils::getServiceIds);
            files.verifyNoMoreInteractions();
        } else {
            files.verifyNoInteractions();
        }
    }
}
