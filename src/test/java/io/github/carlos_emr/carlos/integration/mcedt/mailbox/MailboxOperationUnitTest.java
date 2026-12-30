/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.math.BigInteger;
import java.util.List;

import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Only the form that owns an operation can display its result. No Ministry connection or outbox. */
@Tag("unit")
class MailboxOperationUnitTest extends CarlosUnitTestBase {
    private MockedStatic<DelegateFactory> delegates;
    private MockedStatic<ActionUtils> files;
    private PageServletFixture pages;

    @BeforeEach
    void openMailbox() {
        SecurityInfoManager rights = authorizeEndpoint("r", McedtSecurity.PRIVILEGE);
        grantEndpointPrivileges(rights, "w", McedtSecurity.PRIVILEGE);
        createAndRegisterMock(UserPropertyDAO.class);
        delegates = mockStatic(DelegateFactory.class);
        EDTDelegate fake = mock(EDTDelegate.class);
        delegates.when(DelegateFactory::getEDTDelegateInstance).thenReturn(fake);
        files = mockStatic(ActionUtils.class);
        files.when(ActionUtils::stageGeneratedClaimFiles).thenReturn(true);
        pages = PageServletFixture.withRegisteredMocks(ResourceController.class, DownloadController.class,
                UploadController.class);
    }

    @AfterEach
    void closeMailbox() {
        try (var service = delegates; var outbox = files) {
            if (pages != null) {
                pages.close();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "openAutoUpload, loadSentList",
            "openAutoUpload, loadDownloadList",
            "openAutoUpload, changeDisplay",
            "openAutoUpload, unknown",
            "upload, addNew",
            "autoUpload, addNew",
            "addUpload, addNew",
            "upload, unknown",
            "autoUpload, unknown",
            "addUpload, unknown",
            "addUpload,",
            "addUpload, ''",
            "download, cancel",
            "download, unknown",
            "download,",
            "download, ''"
    })
    void shouldRefuseBeforeChangingTheMailbox_whenOperationDoesNotBelongToPage(
            String address, String operation) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/mcedt/" + address);
        if (operation != null) {
            request.setParameter("method", operation);
        }
        assertRefused(request);
    }

    @ParameterizedTest
    @CsvSource({"upload, removeSelected", "autoUpload, removeSelected", "addUpload, addUpload", "download, changeDisplay"})
    void shouldRefuseAmbiguousSubmission_whenTwoOperationsAreNamed(String address, String first) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/mcedt/" + address);
        request.setParameter("method", new String[]{first, "unknown"});
        assertRefused(request);
    }

    private void assertRefused(MockHttpServletRequest request) throws Exception {
        request.getSession().setAttribute("resourceID", "FAKE");
        request.getSession().setAttribute("resourceTypeList", new TypeListResult());

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getSession().getAttribute("resourceID")).isEqualTo("FAKE");
        delegates.verifyNoInteractions();
        files.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"loadSentList, sent", "loadDownloadList, download"})
    void shouldOpenTheRequestedTab_onTheMailbox(String operation, String tab) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/mcedt/kaimcedt");
        request.getSession().setAttribute("resourceTypeList", new TypeListResult());
        request.setParameter("method", operation);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=" + tab);
        delegates.verify(DelegateFactory::getEDTDelegateInstance);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"17", "18"})
    void shouldLeaveThePendingRunAlone_whenAnAutomaticStepIsPostedToTheDownloadTab(String id) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/mcedt/download");
        request.setParameter("method", "download");
        if (id != null) {
            request.setParameter("resourceId", id);
        }
        var pending = new DetailDataCustom();
        pending.setResourceID(BigInteger.valueOf(17));
        pending.setServiceId("FAKE");
        pending.setDownloadStatus("Downloading");
        var queue = List.of(pending);
        var session = request.getSession();
        session.setAttribute(McedtConstants.SESSION_KEY_CUSTOM_RESOURCE_LIST, queue);
        session.setAttribute("resourceID", pending.getResourceID());
        session.setAttribute("mcedtAutoDownloadErrors", List.of("FAKE error"));
        session.setAttribute("mcedtAutoDownloadNotices", List.of("FAKE notice"));

        // Exercise the real session accessors, with neither a ministry connection nor a file to save.
        files.when(() -> ActionUtils.getResourceList(any())).thenCallRealMethod();
        files.when(() -> ActionUtils.removeResourceList(any())).thenCallRealMethod();
        var service = mock(EDTDelegate.class);
        when(service.download(List.of(pending.getResourceID()))).thenReturn(new DownloadResult());
        delegates.when(() -> DelegateFactory.getEDTDelegateInstance("FAKE")).thenReturn(service);

        MockHttpServletResponse response = pages.send(request);

        assertAll(
                () -> assertThat(response.getStatus()).isEqualTo(400),
                () -> assertThat(response.getForwardedUrl()).isNull(),
                () -> assertThat(session.getAttribute(McedtConstants.SESSION_KEY_CUSTOM_RESOURCE_LIST)).isSameAs(queue),
                () -> assertThat(session.getAttribute("resourceID")).isEqualTo(BigInteger.valueOf(17)),
                () -> assertThat(session.getAttribute("mcedtAutoDownloadErrors")).isEqualTo(List.of("FAKE error")),
                () -> assertThat(session.getAttribute("mcedtAutoDownloadNotices")).isEqualTo(List.of("FAKE notice")),
                () -> assertThat(pending.getDownloadStatus()).isEqualTo("Downloading"),
                delegates::verifyNoInteractions,
                files::verifyNoInteractions);
    }

    @Test
    void shouldKeepTheAutomaticDownloadCancel_onItsOwnPage() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/mcedt/kaiautodl");
        request.getSession().setAttribute("resourceID", "FAKE");
        request.setParameter("method", "cancel");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/mcedt/kaimcedt");
        assertThat(request.getSession().getAttribute("resourceID")).isNull();
        delegates.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"GET, upload, index.jsp?tab=upload", "POST, autoUpload, autoUpload.jsp",
            "GET, openAutoUpload, autoUpload.jsp"})
    void shouldOpenTheUploadPage_withoutAnOperation(String verb, String address, String jsp) throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn(verb, "/mcedt/" + address));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/mailbox/" + jsp);
        delegates.verifyNoInteractions();
        if (address.equals("openAutoUpload")) {
            files.verifyNoInteractions();
        } else {
            files.verify(ActionUtils::stageGeneratedClaimFiles);
        }
    }
}
