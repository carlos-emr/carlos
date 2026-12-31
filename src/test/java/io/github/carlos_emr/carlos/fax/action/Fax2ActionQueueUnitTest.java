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
package io.github.carlos_emr.carlos.fax.action;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link Fax2Action#queue()} covering the copy-to recipient fax-number
 * requirement. A copy-to recipient with an empty or absent fax number must be
 * rejected up front by {@code validateFaxInputs}, instead of silently proceeding to queue a
 * recipient that can never actually receive the fax.
 */
@DisplayName("Fax2Action queue() copy-to recipient validation unit tests")
@Tag("unit")
@Tag("fast")
class Fax2ActionQueueUnitTest extends CarlosUnitTestBase {

    private static FaxJob queued(int id, String name, String number) {
        FaxJob job = new FaxJob();
        job.setId(id);
        job.setDemographicNo(42);
        job.setOscarUser("999998");
        job.setRecipient(name);
        job.setDestination(number);
        job.setStamp(new java.util.Date());
        job.setStatus(FaxJob.STATUS.WAITING);
        job.setDirection(FaxJob.Direction.OUT);
        return job;
    }

    @Test
    @DisplayName("should keep malformed rejected-preview paths out of cleanup diagnostics")
    void shouldRedactRejectedPreviewPath_whenPathParsingFails() {
        var action = mock(Fax2Action.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(Fax2Action.class)) {
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(action,
                    "deleteRejectedClaimedFaxFile", "PRIVATE_CLINICAL_PATH\u0000.pdf");
            assertThat(logs.messages()).anyMatch(message -> message.contains("InvalidPathException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_CLINICAL_PATH");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    @DisplayName("should retain an unremovable owned preview without disclosing its filename or exception")
    void shouldRedactStagedPreviewPath_whenCleanupFails(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var staged = java.nio.file.Files.createDirectory(directory.resolve("PRIVATE_STAGED_FILENAME"));
        var child = java.nio.file.Files.writeString(staged.resolve("fixture.txt"), "fixture");
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(Fax2Action.class);
             var paths = mockStatic(io.github.carlos_emr.carlos.utility.PathValidationUtils.class)) {
            paths.when(() -> io.github.carlos_emr.carlos.utility.PathValidationUtils.isInApplicationTempDirectory(staged.toFile()))
                    .thenReturn(true);
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(Fax2Action.class,
                    "deleteUnownedStagedFaxPreview", staged);
            assertThat(java.nio.file.Files.exists(child)).isTrue();
            assertThat(logs.messages()).anyMatch(message -> message.contains("DirectoryNotEmptyException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_STAGED_FILENAME", directory.toString());
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    private static final String APP_TEMP_ROOT =
            java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "carlos-temp").toString();

    private FaxManager faxManager;
    private DocumentAttachmentManager documentAttachmentManager;
    private SecurityInfoManager securityInfoManager;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private void setUpCommonMocks() {
        faxManager = mock(FaxManager.class);
        documentAttachmentManager = mock(DocumentAttachmentManager.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq("w"), isNull()))
                .thenReturn(true);

        request = new MockHttpServletRequest();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        io.github.carlos_emr.carlos.commn.model.Provider provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        response = new MockHttpServletResponse();

        registerMock(FaxManager.class, faxManager);
        registerMock(DocumentAttachmentManager.class, documentAttachmentManager);
        registerMock(SecurityInfoManager.class, securityInfoManager);
    }

    private java.util.Map<String, Fax2Action.FaxPreviewClaim> boundClaims(String... paths) {
        java.util.Map<String, Fax2Action.FaxPreviewClaim> claims = new java.util.HashMap<>();
        for (String path : paths) claims.put(path, new Fax2Action.FaxPreviewClaim(7, 42, "999998"));
        return claims;
    }

    @Test
    @DisplayName("should reject queue when a copy-to recipient has an empty fax number")
    void shouldRejectQueue_whenCopyToRecipientFaxNumberEmpty() {
        setUpCommonMocks();

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            action.setCopyToRecipients(new String[] {"\"name\":\"Jane Doe\",\"fax\":\"\""});

            // The deliberate rejection must propagate with its own honest message — not get
            // swallowed by the JSON-parse catch and re-labeled "Invalid copy-to recipient format".
            assertThatThrownBy(action::queue)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("Copy-to recipient fax number is required");

            assertThat(action.getActionErrors()).contains("Copy-to recipient fax number is required");
            // queue() bridges Struts action errors onto the request attribute securityError.jsp
            // actually renders, so the user sees the specific reason on the mapped error page.
            assertThat(request.getAttribute("actionErrors"))
                    .asInstanceOf(LIST)
                    .contains("Copy-to recipient fax number is required");
            verify(faxManager, never()).createAndSaveFaxJob(any(LoggedInInfo.class), anyMap());
        }
    }

    @Test
    @DisplayName("should reject queue when a copy-to recipient is missing the fax field entirely")
    void shouldRejectQueue_whenCopyToRecipientFaxFieldAbsent() {
        setUpCommonMocks();

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            action.setCopyToRecipients(new String[] {"\"name\":\"Jane Doe\""});

            assertThatThrownBy(action::queue)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("Copy-to recipient fax number is required");

            assertThat(action.getActionErrors()).contains("Copy-to recipient fax number is required");
            verify(faxManager, never()).createAndSaveFaxJob(any(LoggedInInfo.class), anyMap());
        }
    }

    @Test
    @DisplayName("should reject queue when a copy-to recipient entry is blank")
    void shouldRejectQueue_whenCopyToRecipientEntryBlank() {
        setUpCommonMocks();

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            action.setCopyToRecipients(new String[] {"   "});

            // A blank entry used to skip validation entirely and then fail inside
            // createAndSaveFaxJob — after the preview had been destructively promoted.
            assertThatThrownBy(action::queue)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("blank");

            assertThat(action.getActionErrors()).contains("Copy-to recipient entry 1 is empty");
            verify(faxManager, never()).createAndSaveFaxJob(any(LoggedInInfo.class), anyMap());
        }
    }

    @Test
    @DisplayName("should reject queue when a copy-to recipient entry is not parseable JSON")
    void shouldRejectQueue_whenCopyToRecipientJsonMalformed() {
        setUpCommonMocks();

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            action.setCopyToRecipients(new String[] {"\"name\":\"Jane Doe\", NOT-JSON"});

            // Only a genuine parse failure gets the format label, without raw recipient diagnostics.
            try (io.github.carlos_emr.carlos.test.logging.LogCapture capture =
                    io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(Fax2Action.class)) {
                assertThatThrownBy(action::queue)
                        .isInstanceOf(SecurityException.class)
                        .hasMessageContaining("Invalid copy-to recipient format")
                        .hasMessageNotContaining("Jane Doe");
                assertThat(capture.messages()).anyMatch(message -> message.contains("recipient parsing failed"));
                assertThat(capture.messages().toString()).doesNotContain("Jane Doe", "NOT-JSON");
                assertThat(capture.events()).allMatch(event -> event.getThrown() == null);
            }

            assertThat(action.getActionErrors())
                    .contains("Copy-to recipient entry 1 is not in a valid format");
            verify(faxManager, never()).createAndSaveFaxJob(any(LoggedInInfo.class), anyMap());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"6045550101", "(604) 555-0101", "604.555.0101", "1-604-555-0101", "+1 604 555 0101", "604-555-0101 x22", "604=555-0101"})
    void shouldAcceptQueue_whenCopyToRecipientFaxNumberPresent(String typed) {
        var archive = createAndRegisterMock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        setUpCommonMocks();
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, boundClaims(APP_TEMP_ROOT + "/fax.pdf"));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        EFormDataDao dao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, dao);
        EFormData form = new EFormData();
        form.setDemographicId(42);
        form.setFormName("Referral");
        when(dao.find(7)).thenReturn(form);
        // queue() now delegates persist+audit-log to the single @Transactional persistAndLogFaxJobs.
        when(faxManager.persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101"),
                        queued(52, "Lab\r\nDesk", "19876543210")));

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber(typed);
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            action.setCopyToRecipients(new String[] {"\"name\":\"Jane Doe\",\"fax\":\"9876543210\""});

            String result = action.queue();

            assertThat(request.getAttribute("faxNotePatient")).isEqualTo(42);
            assertThat(request.getAttribute("faxNoteProvider")).isEqualTo("999998");
            assertThat(request.getAttribute("faxNoteJob")).isEqualTo(51);
            assertThat((String) request.getAttribute("faxNoteText"))
                    .startsWith("eForm fax queued ").containsPattern("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9:]{8}")
                    .endsWith("Referral — to Clinic (16045550101), Lab Desk (19876543210)");
            assertThat(result).isEqualTo("preview");
            assertThat(action.getActionErrors()).isEmpty();
            verify(faxManager).persistAndLogFaxJobs(any(), org.mockito.ArgumentMatchers.argThat(map ->
                    map.get("recipientFaxNumber") instanceof io.github.carlos_emr.carlos.phone.PhoneNumber number
                    && "+16045550101".equals(number.e164())
                    && (typed.endsWith("x22") ? "22" : "").equals(number.extension())), any(), any());
        }
        org.mockito.Mockito.verifyNoInteractions(archive);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"555-0101,areaCodeNeeded", "604-555-010,digitCount",
            "604-555-0101 or 778-555-0102,moreThanOneNumber", "QQQQQQQ,notANumber"})
    void shouldRefuseWithoutQueuing_forInvalidTypedFax(String typed, String reason) {
        setUpCommonMocks();
        when(faxManager.persistAndLogFaxJobs(any(), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101")));
        String path = APP_TEMP_ROOT + "/fax.pdf";
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, boundClaims(path));
        EFormData form = new EFormData();
        form.setDemographicId(42);
        when(createAndRegisterMock(EFormDataDao.class).find(7)).thenReturn(form);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq("r"), eq("42"))).thenReturn(true);
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setFaxFilePath(path);
            action.setRecipientFaxNumber(typed);
            assertThat(action.queue()).isEqualTo("preview");
            assertThat(request.getAttribute("phoneFaxError")).isEqualTo("phone.error." + reason);
            action.setRecipientFaxNumber("604-555-0101");
            request.setParameter("additionalRecipient_fax", typed);
            request.removeAttribute("phoneFaxError");
            assertThat(action.queue()).isEqualTo("preview");
            assertThat(request.getAttribute("phoneFaxError")).isEqualTo("phone.error." + reason);
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
            request.setParameter("additionalRecipient_fax", "604-555-0102");
            assertThat(action.queue()).isEqualTo("preview");
            verify(faxManager).persistAndLogFaxJobs(any(), org.mockito.ArgumentMatchers.argThat(map -> {
                var copies = (io.github.carlos_emr.carlos.fax.core.FaxRecipient[]) map.get("copyToRecipients");
                return copies.length == 1 && "+16045550102".equals(copies[0].getTypedNumber().e164());
            }), any(), any());
        }
    }

    @Test
    void shouldKeepClaimAndSender_whenSelectedAccountIsRetired() {
        setUpCommonMocks();
        when(faxManager.persistAndLogFaxJobs(any(), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101")));
        String path = APP_TEMP_ROOT + "/fax.pdf";
        var claims = boundClaims(path);
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
        EFormData form = new EFormData();
        form.setDemographicId(42);
        when(createAndRegisterMock(EFormDataDao.class).find(7)).thenReturn(form);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq("r"), eq("42"))).thenReturn(true);
        var config = new io.github.carlos_emr.carlos.commn.model.FaxConfig();
        config.setFaxNumber("6045550104");
        config.setProviderType(io.github.carlos_emr.carlos.commn.model.FaxConfig.ProviderType.MIDDLEWARE);
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.FaxConfigDao.class);
        when(dao.getActiveConfigByNumber(config.getFaxNumber())).thenReturn(null, config);
        when(faxManager.getFaxGatewayAccounts(any())).thenReturn(java.util.List.of(config));
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setFaxFilePath(path);
            action.setSenderFaxNumber(config.getFaxNumber());
            action.setRecipientFaxNumber("+44 20 7946 0101");
            assertThat(action.queue()).isEqualTo("preview");
            assertThat(request.getAttribute("faxCorrection")).asString().contains("cannot dial");
            assertThat(request.getAttribute("faxFilePath")).isEqualTo(path);
            assertThat(request.getAttribute("faxAccount")).isEqualTo(config.getFaxNumber());
            assertThat(claims).containsKey(path);
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
            action.setRecipientFaxNumber("604-555-0101");
            assertThat(action.queue()).isEqualTo("preview");
            assertThat(claims).containsKey(path);
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
            config.setProviderType(io.github.carlos_emr.carlos.commn.model.FaxConfig.ProviderType.SRFAX);
            request.setParameter("additionalRecipient_fax", "604-555-0102");
            assertThat(action.queue()).isEqualTo("preview");
            assertThat(claims).isEmpty();
            verify(faxManager).persistAndLogFaxJobs(any(), anyMap(), any(), any());
        }
    }

    @Test
    @DisplayName("should ask for shorter comments when the cover page cannot show all of them")
    void shouldAskForShorterComments_whenTheCoverPageCannotShowThemAll() {
        setUpCommonMocks();
        when(faxManager.persistAndLogFaxJobs(any(), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101")));
        String path = APP_TEMP_ROOT + "/fax.pdf";
        var claims = boundClaims(path);
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
        EFormData form = new EFormData();
        form.setDemographicId(42);
        when(createAndRegisterMock(EFormDataDao.class).find(7)).thenReturn(form);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq("r"), eq("42"))).thenReturn(true);
        String longComments = "FAKE instruction for the receiving clinic.\n".repeat(80);
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setFaxFilePath(path);
            action.setRecipientFaxNumber("604-555-0101");
            action.setCoverpage("true");
            action.setComments(longComments);

            assertThat(action.queue()).isEqualTo("preview");
            assertThat(request.getAttribute("faxCorrection")).asString().contains("cover page");
            assertThat(claims).containsKey(path);
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());

            // Without a cover page the comments are not faxed, so their length does not matter.
            action.setCoverpage("false");
            assertThat(action.queue()).isEqualTo("preview");
            verify(faxManager).persistAndLogFaxJobs(any(), anyMap(), any(), any());
        }
    }

    @Test
    void shouldCancelAValidNativePost_withoutQueuingOrAuditing() {
        setUpCommonMocks();
        String path = APP_TEMP_ROOT + "/fax.pdf";
        request.setMethod("POST");
        request.setParameter("method", "cancel");
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, boundClaims(path));
        when(securityInfoManager.hasPrivilege(any(), eq("_fax"), eq("r"), isNull())).thenReturn(true);
        when(faxManager.flush(any(), eq(path))).thenReturn(true);
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setFaxFilePath(path);
            action.setRecipientFaxNumber("604-555-0101");
            action.execute();
            verify(faxManager).flush(any(), eq(path));
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
        }
    }

    @Test
    @DisplayName("should reject queue when the eForm was reassigned to a different patient after prepareFax staged its preview")
    void shouldRejectQueue_whenEFormDemographicChangedSincePrepareFax() throws java.io.IOException {
        setUpCommonMocks();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData reassignedEForm = new EFormData();
        // Reassigned to a different patient (99) between prepareFax's staging and this queue() call.
        reassignedEForm.setDemographicId(99);
        when(eFormDataDao.find(7)).thenReturn(reassignedEForm);

        // A real staged file: its ownership already transferred out of EFormRenderApprovalService
        // back in prepareFax(), so this rejection is the only remaining code that can clean it up.
        java.nio.file.Path appTempRoot = java.nio.file.Paths.get(APP_TEMP_ROOT);
        java.nio.file.Files.createDirectories(appTempRoot);
        java.nio.file.Path stagedFile =
                java.nio.file.Files.createTempFile(appTempRoot, "queue-reject-test-", ".pdf");
        // Seed the session the same way prepareFax() would have, right after claiming this file.
        request.getSession(true).setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY,
                boundClaims(stagedFile.toString()));

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(stagedFile.toString());

            assertThatThrownBy(action::queue)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("no longer belongs to this patient");

            verify(faxManager, never()).persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any());
            // The clinician must see why the fax was not sent, not just the generic security page.
            assertThat(action.getActionErrors()).contains("The eForm no longer belongs to this patient");
            assertThat(request.getAttribute("actionErrors"))
                    .asInstanceOf(LIST)
                    .contains("The eForm no longer belongs to this patient");
            // The orphaned claimed PDF must not be left on disk.
            assertThat(java.nio.file.Files.exists(stagedFile)).isFalse();
        } finally {
            java.nio.file.Files.deleteIfExists(stagedFile);
        }
    }

    @Test
    @DisplayName("should track each claimed fax file path independently, so a second preview for the same fdid does not clobber the first's cleanup claim")
    void shouldTrackEachClaimedFaxFilePathIndependently_forSameFdidRepreview() throws java.io.IOException {
        setUpCommonMocks();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData reassignedEForm = new EFormData();
        reassignedEForm.setDemographicId(99);
        when(eFormDataDao.find(7)).thenReturn(reassignedEForm);

        java.nio.file.Path appTempRoot = java.nio.file.Paths.get(APP_TEMP_ROOT);
        java.nio.file.Files.createDirectories(appTempRoot);
        java.nio.file.Path firstPreview =
                java.nio.file.Files.createTempFile(appTempRoot, "queue-fdid7-first-", ".pdf");
        java.nio.file.Path secondPreview =
                java.nio.file.Files.createTempFile(appTempRoot, "queue-fdid7-second-", ".pdf");
        // Two previews claimed for the SAME fdid in the same session (e.g. the clinician
        // re-approved after a blocking-issue resubmission, or refreshed the cover page before
        // queuing the first submission).
        request.getSession(true).setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY,
                boundClaims(firstPreview.toString(), secondPreview.toString()));

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(firstPreview.toString());

            assertThatThrownBy(action::queue).isInstanceOf(SecurityException.class);

            // The first (older) submission's own claimed file is cleaned up...
            assertThat(java.nio.file.Files.exists(firstPreview)).isFalse();
            // ...without disturbing the second, still-outstanding claim for the same fdid. A
            // single slot per fdid (instead of independently tracked entries) would have been
            // overwritten by the second prepareFax() call, so this rejection would have compared
            // against the WRONG path -- leaving the first orphaned and/or wrongly deleting the
            // second's still-valid claim.
            assertThat(java.nio.file.Files.exists(secondPreview)).isTrue();
            @SuppressWarnings("unchecked")
            java.util.Map<String, Fax2Action.FaxPreviewClaim> remainingClaims = (java.util.Map<String, Fax2Action.FaxPreviewClaim>) request.getSession(true)
                    .getAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY);
            assertThat(remainingClaims.keySet()).containsExactly(secondPreview.toString());
        } finally {
            java.nio.file.Files.deleteIfExists(firstPreview);
            java.nio.file.Files.deleteIfExists(secondPreview);
        }
    }

    @Test
    @DisplayName("should remove the session-recorded claim on a successful promotion too, so it does not accumulate in a long-lived session")
    void shouldRemoveSessionClaim_onSuccessfulPromotion() throws java.io.IOException {
        setUpCommonMocks();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData unchangedEForm = new EFormData();
        unchangedEForm.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(unchangedEForm);
        when(faxManager.persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101")));

        java.nio.file.Path appTempRoot = java.nio.file.Paths.get(APP_TEMP_ROOT);
        java.nio.file.Files.createDirectories(appTempRoot);
        java.nio.file.Path stagedFile =
                java.nio.file.Files.createTempFile(appTempRoot, "queue-success-", ".pdf");
        request.getSession(true).setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY,
                boundClaims(stagedFile.toString()));

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(stagedFile.toString());

            String result = action.queue();

            assertThat(result).isEqualTo("preview");
            @SuppressWarnings("unchecked")
            java.util.Map<String, Fax2Action.FaxPreviewClaim> remainingClaims = (java.util.Map<String, Fax2Action.FaxPreviewClaim>) request.getSession(true)
                    .getAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY);
            assertThat(remainingClaims)
                    .describedAs("a resolved claim (accepted or rejected) must not linger in the session")
                    .isEmpty();
            // A successful promotion must not delete the file itself -- only the bookkeeping entry.
            assertThat(java.nio.file.Files.exists(stagedFile)).isTrue();
        } finally {
            java.nio.file.Files.deleteIfExists(stagedFile);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"error,true", "invalid,true", "unknown,true", "empty,true", "mixed,true", "error,false", "invalid,false"})
    @DisplayName("should clean only trusted staged PDFs after a definite pre-queue failure")
    void shouldRespectStagedOwnership_andOutcome(String outcome, boolean claimed) throws Exception {
        setUpCommonMocks();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42))).thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData eform = new EFormData();
        eform.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(eform);
        java.nio.file.Path root = java.nio.file.Files.createDirectories(java.nio.file.Path.of(APP_TEMP_ROOT));
        java.nio.file.Path staged = java.nio.file.Files.createTempFile(root, "queue-outcome-", ".pdf");
        java.nio.file.Path unrelated = java.nio.file.Files.createTempFile(root, "queue-unrelated-", ".pdf");
        java.util.Map<String, Fax2Action.FaxPreviewClaim> claims = boundClaims(unrelated.toString());
        if (claimed) claims.putAll(boundClaims(staged.toString()));
        request.getSession(true).setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
        var operation = when(faxManager.persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any()));
        if ("invalid".equals(outcome)) operation.thenThrow(new io.github.carlos_emr.carlos.managers.FaxPreparationException("sensitive fixture parser state"));
        else if ("unknown".equals(outcome)) operation.thenThrow(new IllegalStateException("lost commit acknowledgement"));
        else if ("empty".equals(outcome)) operation.thenReturn(java.util.List.of());
        else {
            io.github.carlos_emr.carlos.commn.model.FaxJob error = new io.github.carlos_emr.carlos.commn.model.FaxJob();
            error.setStatus(io.github.carlos_emr.carlos.commn.model.FaxJob.STATUS.ERROR);
            operation.thenReturn("mixed".equals(outcome)
                    ? java.util.List.of(error, queued(51, "Clinic", "16045550101")) : java.util.List.of(error));
        }
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(staged.toString());
            if (!claimed) {
                assertThatThrownBy(action::queue).isInstanceOf(SecurityException.class).hasMessageContaining("not owned");
                verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
                assertThat(staged).exists();
                assertThat(unrelated).exists();
                assertThat(claims.keySet()).containsExactly(unrelated.toString());
                return;
            }
            String result = action.queue();
            assertThat(request.getAttribute("faxNoteText")).isNull();
            assertThat(request.getAttribute("eformFaxQueued")).isNull();
            boolean unknown = java.util.Set.of("unknown", "empty", "mixed").contains(outcome);
            boolean definiteResponse = !unknown && (claimed || "invalid".equals(outcome));
            assertThat(result).isEqualTo(unknown ? "faxUncertain" : definiteResponse ? org.apache.struts2.ActionSupport.NONE : "preview");
            assertThat(response.getStatus()).isEqualTo(unknown ? 503 : definiteResponse ? 400 : 200);
            if (definiteResponse) assertThat(response.getErrorMessage()).contains("not queued").doesNotContain("sensitive fixture");
            assertThat(java.nio.file.Files.exists(staged)).isEqualTo(unknown || !claimed);
            assertThat(unrelated).exists();
            assertThat(claims.keySet()).containsExactly(unrelated.toString());
        } finally {
            java.nio.file.Files.deleteIfExists(staged);
            java.nio.file.Files.deleteIfExists(unrelated);
        }
    }

    @Test
    @DisplayName("should not delete an unrelated file when the rejected promotion's faxFilePath does not match this session's claimed path")
    void shouldNotDeleteUnrelatedFile_whenRejectedFaxFilePathDoesNotMatchSessionClaim() throws java.io.IOException {
        setUpCommonMocks();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData reassignedEForm = new EFormData();
        reassignedEForm.setDemographicId(99);
        when(eFormDataDao.find(7)).thenReturn(reassignedEForm);

        java.nio.file.Path appTempRoot = java.nio.file.Paths.get(APP_TEMP_ROOT);
        java.nio.file.Files.createDirectories(appTempRoot);
        // This session never claimed anything (no CLAIMED_FAX_FILE_PATHS_SESSION_KEY entry set)
        // -- simulating an attacker, or simply a stale/mismatched client, submitting a faxFilePath
        // under the app temp directory that this session never staged, e.g. another session's own
        // preview.
        java.nio.file.Path unrelatedFile =
                java.nio.file.Files.createTempFile(appTempRoot, "unrelated-session-file-", ".pdf");

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(unrelatedFile.toString());

            assertThatThrownBy(action::queue).isInstanceOf(SecurityException.class);

            // The unrelated file must survive: this session never claimed it, so nothing proves it
            // is safe to delete merely because it lies under the app temp directory.
            assertThat(java.nio.file.Files.exists(unrelatedFile))
                    .describedAs("a rejection must never delete a path this session did not itself claim")
                    .isTrue();
        } finally {
            java.nio.file.Files.deleteIfExists(unrelatedFile);
        }
    }

    @Test
    @DisplayName("should accept queue when the eForm's demographic still matches at promotion time")
    void shouldAcceptQueue_whenEFormDemographicStillMatches() {
        setUpCommonMocks();
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, boundClaims(APP_TEMP_ROOT + "/fax.pdf"));
        when(faxManager.getFaxGatewayAccounts(any())).thenThrow(new IllegalStateException("account database unavailable"));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData unchangedEForm = new EFormData();
        unchangedEForm.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(unchangedEForm);
        when(faxManager.persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101")));

        try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");

            String result = action.queue();

            assertThat(result).isEqualTo("preview");
            verify(faxManager).persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any());
            verify(faxManager, never()).getFaxGatewayAccounts(any());
            assertThat(request.getAttribute("faxSuccessful")).isEqualTo(true);
            assertThatThrownBy(action::queue).isInstanceOf(SecurityException.class).hasMessageContaining("not owned");
            verify(faxManager, org.mockito.Mockito.times(1)).persistAndLogFaxJobs(any(), anyMap(), any(), any());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"missing", "eform", "patient", "provider", "path"})
    @DisplayName("should reject missing or swapped preview claims without queueing or deleting another preview")
    void shouldRejectQueue_whenPreviewClaimBindingDoesNotMatch(String mismatch) throws Exception {
        setUpCommonMocks();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42))).thenReturn(true);
        EFormDataDao dao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, dao);
        EFormData eform = new EFormData();
        eform.setDemographicId(42);
        when(dao.find(7)).thenReturn(eform);
        java.nio.file.Path root = java.nio.file.Files.createDirectories(java.nio.file.Path.of(APP_TEMP_ROOT));
        java.nio.file.Path source = java.nio.file.Files.createTempFile(root, "bound-claim-", ".pdf");
        var claims = new java.util.HashMap<String, Fax2Action.FaxPreviewClaim>();
        if (!"missing".equals(mismatch)) claims.put("path".equals(mismatch) ? source + ".other" : source.toString(),
                new Fax2Action.FaxPreviewClaim("eform".equals(mismatch) ? 8 : 7,
                        "patient".equals(mismatch) ? 99 : 42, "provider".equals(mismatch) ? "111111" : "999998"));
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
        int originalClaims = claims.size();
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(source.toString());
            assertThatThrownBy(action::queue).isInstanceOf(SecurityException.class).hasMessageContaining("not owned");
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
            assertThat(source).exists();
            assertThat(claims).hasSize(originalClaims);
        } finally {
            java.nio.file.Files.deleteIfExists(source);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"RX", "DOCUMENT", "FORM", "CONSULTATION", "INVALID"})
    @DisplayName("should reject transaction-type substitution instead of bypassing preview ownership")
    void shouldRejectQueue_whenClientSubstitutesTransactionType(String type) {
        setUpCommonMocks();
        var claims = boundClaims(APP_TEMP_ROOT + "/fax.pdf");
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, claims);
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType(type);
            action.setTransactionId(7);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            assertThatThrownBy(action::queue).isInstanceOf(SecurityException.class).hasMessageContaining("DOCUMENT".equals(type) ? "Unclaimed fax file path" : "does not accept");
            verify(faxManager, never()).persistAndLogFaxJobs(any(), anyMap(), any(), any());
            assertThat(claims).hasSize(1);
        }
    }

    @Test
    @DisplayName("should show a no-resend warning when the queue transaction outcome cannot be confirmed")
    void shouldWarnWithoutResend_whenQueueOutcomeIsUncertain() throws Exception {
        setUpCommonMocks();
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, boundClaims(APP_TEMP_ROOT + "/fax.pdf"));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42))).thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData eform = new EFormData();
        eform.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(eform);
        when(faxManager.persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any()))
                .thenThrow(new IllegalStateException("commit acknowledgement lost: sensitive fixture"));
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            Fax2Action action = new Fax2Action();
            action.setTransactionType("EFORM");
            action.setTransactionId(7);
            action.setDemographicNo(42);
            action.setRecipientFaxNumber("6045550101");
            action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");
            assertThat(action.queue()).isEqualTo("faxUncertain");
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(request.getAttribute("faxSuccessful")).isNull();
            assertThat(request.getAttribute("faxJobList")).isNull();
            verify(faxManager, never()).getFaxGatewayAccounts(any());
        }
        String view = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/fax/FaxSubmissionUncertain.jsp"));
        assertThat(view).contains("fax.queue.uncertain.message", "<html lang=")
                .doesNotContain("<form", "<button", "history.back", "window.close", "setTimeout");
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/webapp/WEB-INF/classes/struts-provider.xml")))
                .contains("<result name=\"faxUncertain\">/WEB-INF/jsp/fax/FaxSubmissionUncertain.jsp</result>");
    }

    @Test
    @DisplayName("should register a dedicated per-session lock (not a single shared one) for the claimed fax file paths set")
    void shouldRegisterPerSessionLock_forClaimedFaxFilePaths() {
        setUpCommonMocks();
        request.getSession().setAttribute(Fax2Action.CLAIMED_FAX_FILE_PATHS_SESSION_KEY, boundClaims(APP_TEMP_ROOT + "/fax.pdf"));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);
        EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        registerMock(EFormDataDao.class, eFormDataDao);
        EFormData unchangedEForm = new EFormData();
        unchangedEForm.setDemographicId(42);
        when(eFormDataDao.find(7)).thenReturn(unchangedEForm);
        when(faxManager.persistAndLogFaxJobs(any(LoggedInInfo.class), anyMap(), any(), any()))
                .thenReturn(java.util.List.of(queued(51, "Clinic", "16045550101")));
        String sessionId = request.getSession(true).getId();

        try {
            assertThat(Fax2Action.hasClaimedFaxFilePathsLockForTest(sessionId)).isFalse();

            try (MockedStatic<ServletActionContext> servletActionContextMock = mockStatic(ServletActionContext.class)) {
                servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
                servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

                Fax2Action action = new Fax2Action();
                action.setTransactionType("EFORM");
                action.setTransactionId(7);
                action.setDemographicNo(42);
                action.setRecipientFaxNumber("6045550101");
                action.setFaxFilePath(APP_TEMP_ROOT + "/fax.pdf");

                action.queue();
            }

            // A dedicated lock was registered for THIS session -- not a single shared lock object
            // that every unrelated session's fax requests would also contend on.
            assertThat(Fax2Action.hasClaimedFaxFilePathsLockForTest(sessionId)).isTrue();
        } finally {
            Fax2Action.clearClaimedFaxFilePathsLockForSession(sessionId);
        }
    }
}
