/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.lab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.SignedLabUploadController;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.PathNetLabUploadController;
import io.github.carlos_emr.carlos.lab.ca.on.CML.Upload.CmlLabUploadController;
import io.github.carlos_emr.carlos.lab.service.CmlLabImportService;
import io.github.carlos_emr.carlos.lab.service.PathNetLabImportService;
import io.github.carlos_emr.carlos.lab.service.SignedLabImportService;
import io.github.carlos_emr.carlos.lab.service.SignedLabImportService.Answer;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The names of the fields and the answers that programs outside CARLOS and the page of PathNet rely on. */
@Tag("unit")
@Tag("lab")
@DisplayName("Addresses that take files with lab reports")
class LabUploadAddressesUnitTest extends CarlosUnitTestBase {

    private static final String SIGNED = "/lab/newLabUpload";
    private static final String CML = "/lab/CMLlabUpload";
    private static final String PATHNET = "/lab/labUpload";

    private final SignedLabImportService signed = mock(SignedLabImportService.class);
    private final CmlLabImportService cml = mock(CmlLabImportService.class);
    private final PathNetLabImportService pathNet = mock(PathNetLabImportService.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        SecurityInfoManager rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_lab"), eq("w"), any())).thenReturn(true);
        registerMock(SignedLabImportService.class, signed);
        registerMock(CmlLabImportService.class, cml);
        registerMock(PathNetLabImportService.class, pathNet);
        pages = PageServletFixture.withRegisteredMocks(SignedLabUploadController.class, CmlLabUploadController.class,
                PathNetLabUploadController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"receive", "refuse"})
    void shouldAskForTheRightToWriteLabs_forEveryProgram(String handler) {
        DeclaredRights.assertNeeds(new SignedLabUploadController(signed), handler, SecurityInfoManager.WRITE, "_lab");
        DeclaredRights.assertNeeds(new CmlLabUploadController(cml), handler, SecurityInfoManager.WRITE, "_lab");
    }

    @ParameterizedTest
    @CsvSource({"receive", "show"})
    void shouldAskForTheRightToWriteLabs_forThePageOfPathNet(String handler) {
        DeclaredRights.assertNeeds(new PathNetLabUploadController(pathNet), handler, SecurityInfoManager.WRITE, "_lab");
    }

    @Test
    void shouldHandOverTheDelivery_fromTheFieldsOfASender() throws Exception {
        // The file is gone when the request is over, so the delivery is read while the page hands it over.
        when(signed.receive(any(), argThat(sent -> sent != null && sent.service().equals("FAKE_LAB") && sent.key().equals("FAKE key")
                && sent.signature().equals("FAKE signature") && sent.address().equals("127.0.0.1")
                && sent.file().getOriginalFilename().equals("FAKE.hl7") && sent.file().getSize() == "FAKE report".length())))
                .thenReturn(new Answer("uploaded", "FAKE audit", 200, false));

        MockHttpServletResponse answer = send(SIGNED, PostedForm.text("service", "FAKE_LAB"), PostedForm.text("key", "FAKE key"),
                PostedForm.text("signature", "FAKE signature"), report("importFile", "FAKE report"));

        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/ALL/uploadComplete.jsp");
        assertThat(request.getAttribute("outcome")).isEqualTo("uploaded");
        assertThat(request.getAttribute("audit")).isEqualTo("FAKE audit");
        verify(signed).receive(any(), any());
    }

    @Test
    void shouldHandOverKeyAndFile_fromCml() throws Exception {
        when(cml.receive(eq("999998"), eq("FAKE key"), argThat(file -> file.getOriginalFilename().equals("FAKE.hl7"))))
                .thenReturn("uploaded");

        MockHttpServletResponse answer = send(CML, PostedForm.text("key", "FAKE key"), report("importFile", "FAKE report"));

        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/ON/uploadComplete.jsp");
        assertThat(request.getAttribute("outcome")).isEqualTo("uploaded");
    }

    @Test
    void shouldShowTheOutcome_onThePageOfPathNet() throws Exception {
        when(pathNet.receive(eq("999998"), any())).thenReturn("success");

        MockHttpServletResponse answer = send(PATHNET, report("importFile", "FAKE report"));

        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/BC/LabUpload.jsp");
        assertThat(((io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUploadViewModel) request.getAttribute("page")).outcome())
                .isEqualTo("success");
    }

    /** Nothing is read from an address: only a posted form brings a file. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {SIGNED + ", lab/CA/ALL/uploadComplete, exception", CML + ", lab/CA/ON/uploadComplete, accessDenied",
            PATHNET + ", lab/CA/BC/LabUpload, none"})
    void shouldStoreNothing_whenTheAddressIsOpened(String address, String page, String outcome) throws Exception {
        request = pages.signedIn("GET", address);
        request.setParameter("key", "FAKE key");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + page + ".jsp");

        if (PATHNET.equals(address)) {
            assertThat(((io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUploadViewModel) request.getAttribute("page")).outcome())
                    .isEmpty();
        } else {
            assertThat(request.getAttribute("outcome")).isEqualTo(outcome);
        }
        verifyNoInteractions(signed, cml, pathNet);
    }

    /** The status stays 200 for all three: a program outside takes another one for a fault of the server. */
    @ParameterizedTest
    @CsvSource({SIGNED + ", common/uploadRejected", CML + ", common/uploadRejected", PATHNET + ", lab/CA/BC/LabUpload"})
    void shouldSayWhyAFileIsRefused_whenItIsEmpty(String address, String page) throws Exception {
        MockHttpServletResponse answer = send(address, report("importFile", ""));

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + page + ".jsp");
        assertThat((Collection<?>) request.getAttribute("actionErrors")).hasSize(1);
        if (PATHNET.equals(address)) {
            assertThat(((io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUploadViewModel) request.getAttribute("page")).outcome())
                    .isEmpty();
        } else {
            assertThat(request.getAttribute("outcome")).isNull();
        }
        verifyNoInteractions(signed, cml, pathNet);
    }

    @Test
    void shouldSayThatThereWasAProblem_whenThePageOfPathNetSendsNoFile() throws Exception {
        send(PATHNET, PostedForm.text("Submit", "Import"));

        assertThat(((io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUploadViewModel) request.getAttribute("page")).outcome())
                .isEqualTo("exception");
        verifyNoInteractions(pathNet);
    }

    @Test
    void shouldSayThatTheNameIsInvalid_onThePageOfPathNet() throws Exception {
        when(pathNet.receive(any(), any())).thenThrow(new FileValidationException("FAKE refusal"));

        send(PATHNET, report("importFile", "FAKE report"));

        assertThat(((io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUploadViewModel) request.getAttribute("page")).outcome())
                .isEqualTo("exception");
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of(PathValidationUtils.INVALID_FILENAME_MESSAGE));
    }

    private static byte[] report(String field, String content) {
        return PostedForm.file(field, "FAKE.hl7", "text/plain", content);
    }

    private MockHttpServletResponse send(String address, byte[]... parts) throws Exception {
        request = pages.signedIn("POST", address);
        request.setContentType(PostedForm.TYPE);
        request.setContent(PostedForm.body(parts));
        return pages.send(request);
    }
}
