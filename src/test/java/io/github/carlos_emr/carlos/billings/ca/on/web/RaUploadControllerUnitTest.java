/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore.InboxCopy;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService.Duplicate;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService.ImportOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaUploadImportService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.COLLECTION;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
class RaUploadControllerUnitTest {

    private static final String UPLOAD = "/billing/CA/ON/RaUpload";
    private static final String IMPORT = "/billing/CA/ON/RaImportFromInbox";
    private static final String LIST = "billing/CA/ON/onGenRA";
    private static final RaUploadImportService.Result IMPORTED = result(true, Set.of(), ImportOutcome.IMPORTED, null);

    private final RaUploadImportService uploads = mock(RaUploadImportService.class);
    private final OnRaViewModelAssembler advices = mock(OnRaViewModelAssembler.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RaUploadController controller = new RaUploadController(uploads, advices, rights);
    private final OnRaViewModel list = OnRaViewModel.builder().build();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo user = new LoggedInInfo();
    private final Model model = new ExtendedModelMap();

    @BeforeEach
    void setUp() {
        grant("_admin.billing");
        grant("_billing");
        when(advices.assemble(any(), any())).thenReturn(list);
        when(uploads.importUploaded(any())).thenReturn(IMPORTED);
        when(uploads.importFromInbox(any())).thenReturn(IMPORTED);
    }

    private void grant(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(true);
    }

    private void refuse(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(false);
    }

    private static RaUploadImportService.Result result(boolean isEveryFileStored, Set<InboxCopy> copies,
                                                       ImportOutcome outcome, Duplicate duplicate) {
        return new RaUploadImportService.Result(isEveryFileStored, copies, new OnRaImportService.Result(outcome, duplicate));
    }

    private PageServletFixture pages() {
        return PageServletFixture.with(rights, RaUploadController.class, () -> controller);
    }

    private static MockHttpServletRequest uploadOf(PageServletFixture pages, byte[]... parts) {
        MockHttpServletRequest upload = pages.signedIn("POST", UPLOAD);
        upload.setContentType(PostedForm.TYPE);
        upload.setContent(PostedForm.body(parts));
        return upload;
    }

    @ParameterizedTest
    @CsvSource({"upload", "importFromInbox"})
    void shouldNeedTheRightForTheFilesOfTheMinistry_forEveryImport(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
        assertThat(DeclaredMethods.of(RaUploadController.class, handler)).containsExactly("POST");
    }

    /** The import writes payments. Without the right to bill nothing may be stored, not even the file. */
    @ParameterizedTest
    @CsvSource({"_billing", "_admin.billing"})
    void shouldStoreNothing_whenOneOfTheRightsIsMissing(String missing) throws Exception {
        refuse(missing);

        try (PageServletFixture pages = pages()) {
            assertThat(pages.send(uploadOf(pages, PostedForm.file("file1", "PA1234.001", "text/plain", "FAKE remittance")))
                    .getStatus()).isEqualTo(403);
            MockHttpServletRequest named = pages.signedIn("POST", IMPORT);
            named.setParameter("filename", "PA1234.001");
            assertThat(pages.send(named).getStatus()).isEqualTo(403);
        }

        verifyNoInteractions(uploads, advices);
    }

    @Test
    void shouldImportTheFilesOfTheForm_andShowTheList() throws Exception {
        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest upload = uploadOf(pages, PostedForm.file("file1", "PA1234.001", "text/plain", "first"),
                    PostedForm.file("file1", "PA1235.001", "text/plain", "second"),
                    PostedForm.text("Submit", "Create Report"));

            MockHttpServletResponse answer = pages.send(upload);

            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp");
            assertThat(upload.getAttribute("onGenRAModel")).isSameAs(list);
        }

        verify(uploads).importUploaded(argThat(files -> files.stream().map(MultipartFile::getOriginalFilename).toList()
                .equals(List.of("PA1234.001", "PA1235.001"))));
    }

    /** {@code %} and {@code +} are signs of the name, because the server has decoded the form already. */
    @Test
    void shouldImportTheNamedFile_asTheServerReadTheName() throws Exception {
        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest named = pages.signedIn("POST", IMPORT);
            named.setParameter("filename", "PA 100%+1.001");

            assertThat(pages.send(named).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp");
            assertThat(pages.send(pages.signedIn("POST", IMPORT)).getStatus()).isEqualTo(400);
        }

        verify(uploads).importFromInbox("PA 100%+1.001");
    }

    @Test
    void shouldShowTheListAndTheReason_whenTheFormIsRefused() throws Exception {
        try (PageServletFixture pages = pages()) {
            MockHttpServletRequest upload = uploadOf(pages,
                    PostedForm.file("file1", "PA1234.001", "text/plain", "FAKE remittance"),
                    PostedForm.text("note", "x".repeat((16 << 20) + 1)));

            MockHttpServletResponse answer = pages.send(upload);

            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp");
            assertThat(upload.getAttribute("onGenRAModel")).isSameAs(list);
            assertThat(upload.getAttribute("actionErrors")).asInstanceOf(COLLECTION).isNotEmpty();
        }

        verifyNoInteractions(uploads);
    }

    @Test
    void shouldNotShowTheAdvices_whenARefusedFormComesWithoutTheRightToBill() throws Exception {
        refuse("_billing");

        try (PageServletFixture pages = pages()) {
            assertThat(pages.send(uploadOf(pages, PostedForm.text("note", "x".repeat((16 << 20) + 1)))).getStatus())
                    .isEqualTo(400);
        }

        verifyNoInteractions(uploads, advices);
    }

    @ParameterizedTest
    @EnumSource(ImportOutcome.class)
    void shouldSayWhatFailed_afterAnImport(ImportOutcome outcome) {
        when(uploads.importFromInbox("PA1234.001")).thenReturn(result(true, Set.of(), outcome, null));

        assertThat(controller.importFromInbox("PA1234.001", request, user, model)).isEqualTo(LIST);

        assertThat(model.getAttribute("onGenRAModel")).isSameAs(list);
        assertThat(model.getAttribute("raImportFailed")).isEqualTo(!outcome.ok());
        assertThat(model.getAttribute("raImportOutcome")).isEqualTo(outcome.name());
        assertThat(model.getAttribute("raAlreadyImported")).isNull();
    }

    @Test
    void shouldSayThatTheImportFailed_whenAFileCouldNotBeStored() {
        when(uploads.importFromInbox("PA1234.001"))
                .thenReturn(result(false, Set.of(), ImportOutcome.EMPTY_FILENAME, null));

        controller.importFromInbox("PA1234.001", request, user, model);

        assertThat(model.getAttribute("raImportFailed")).isEqualTo(true);
    }

    @ParameterizedTest
    @CsvSource({"NAME_TAKEN,true,false", "FAILED,false,true"})
    void shouldSayThatTheInboxHasNoCopy_afterAnUpload(InboxCopy copy, boolean isNameTaken, boolean isFailed) {
        when(uploads.importUploaded(any())).thenReturn(result(true, EnumSet.of(copy), ImportOutcome.IMPORTED, null));

        controller.upload(List.of(new MockMultipartFile("file1", new byte[0])), request, user, model);

        assertThat(model.getAttribute("raInboxNameTaken")).isEqualTo(isNameTaken);
        assertThat(model.getAttribute("raInboxCopyFailed")).isEqualTo(isFailed);
        assertThat(model.getAttribute("raImportFailed")).isEqualTo(false);
    }

    @ParameterizedTest
    @CsvSource({"ALREADY_IMPORTED,true", "POSSIBLE_DUPLICATE,false"})
    void shouldNameTheEarlierFile_whenTheAdviceWasImportedBefore(ImportOutcome outcome, boolean isConfirmed) {
        when(uploads.importUploaded(List.of())).thenReturn(result(true, Set.of(), outcome,
                new Duplicate("PA0001.001", "20261115", "123.45", isConfirmed)));

        assertThat(controller.upload(null, request, user, model)).isEqualTo(LIST);

        assertThat(model.getAttribute("raImportFailed")).isEqualTo(false);
        assertThat(model.getAttribute("raAlreadyImported")).isEqualTo(true);
        assertThat(model.getAttribute("raPossiblyAlreadyImported")).isEqualTo(!isConfirmed);
        assertThat(model.getAttribute("raAlreadyImportedFile")).isEqualTo("PA0001.001");
        assertThat(model.getAttribute("raAlreadyImportedPaymentDate")).isEqualTo("20261115");
        assertThat(model.getAttribute("raAlreadyImportedTotal")).isEqualTo("123.45");
    }
}
