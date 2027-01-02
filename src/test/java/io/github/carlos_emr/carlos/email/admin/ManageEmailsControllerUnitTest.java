/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.email.admin;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.email.core.EmailStatusResult;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("email")
@DisplayName("The list of sent emails")
class ManageEmailsControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EmailManager emails = mock(EmailManager.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ManageEmailsController.class,
            () -> new ManageEmailsController(emails, mock(EmailComposeManager.class), rights));

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_admin.email"), any(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_email"), any(), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldFindEmails_byDayPatientSenderAndStatus() throws Exception {
        List<EmailStatusResult> found = new ArrayList<>();
        when(emails.getEmailStatusByDateDemographicSenderStatus(any(), eq("2026-12-01"), eq("2026-12-29"), eq(10001),
                eq("clinic@example.com"), eq(EmailStatus.FAILED))).thenReturn(found);

        MockHttpServletRequest search = search("10001", "clinic@example.com", "FAILED");

        assertThat(pages.send(search).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/emailStatusResults.jsp");
        assertThat(search.getAttribute("emailStatusResults")).isSameAs(found);
    }

    @Test
    void shouldFindTheEmailsOfAllPatientsAndStates_whenNoneIsChosen() throws Exception {
        pages.send(search("", "", ""));

        verify(emails).getEmailStatusByDateDemographicSenderStatus(any(), eq("2026-12-01"), eq("2026-12-29"), isNull(),
                eq(""), isNull());
    }

    @ParameterizedTest
    @CsvSource({"FAKE,FAILED", "10001,FAKE"})
    void shouldNotAnswerAnotherQuestion_whenAChoiceIsUnreadable(String patient, String status) throws Exception {
        assertThat(pages.send(search(patient, "", status)).getStatus()).isEqualTo(400);

        verifyNoInteractions(emails);
    }

    private MockHttpServletRequest search(String patient, String sender, String status) {
        MockHttpServletRequest request = pages.signedIn("POST", "/admin/ManageEmailsSearch");
        request.setParameter("dateBegin", "2026-12-01");
        request.setParameter("dateEnd", "2026-12-29");
        request.setParameter("demographic_no", patient);
        request.setParameter("senderEmailAddress", sender);
        request.setParameter("emailStatus", status);
        return request;
    }

    /** What the list needs of both rights: the administration of emails, and emails themselves. */
    @ParameterizedTest
    @CsvSource({"_admin.email, r", "_admin.email, w", "_email, r", "_email, w"})
    void shouldRefuse_whenOneOfTheTwoRightsIsMissing(String object, String level) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(false);
        boolean reading = "r".equals(level);

        assertThat(pages.send(pages.signedIn("GET", "/admin/ManageEmails")).getStatus()).isEqualTo(reading ? 403 : 200);
        assertThat(pages.send(search("", "", "")).getStatus()).isEqualTo(reading ? 403 : 200);
        assertThat(resolve("7003").getStatus()).isEqualTo(reading ? 404 : 403);

        verify(emails, times(reading ? 0 : 1))
                .getEmailStatusByDateDemographicSenderStatus(any(), any(), any(), any(), any(), any());
        verify(emails, times(reading ? 1 : 0)).updateEmailStatus(any(), any(Integer.class), any(), any());
    }

    private MockHttpServletResponse resolve(String logId) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/admin/ManageEmailsResolve");
        if (logId != null) {
            request.setParameter("logId", logId);
        }
        return pages.send(request);
    }

    /** Email 7003 has this state after CARLOS tried to mark it as resolved. */
    private void afterTheAttempt(EmailStatus status) {
        EmailLog email = new EmailLog();
        email.setStatus(status);
        when(emails.updateEmailStatus(any(), eq(7003), eq(EmailStatus.RESOLVED), isNull())).thenReturn(email);
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @Test
    void shouldNameTheEmail_whenItIsResolved() throws Exception {
        afterTheAttempt(EmailStatus.RESOLVED);

        MockHttpServletResponse response = resolve("7003");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response).path("resolvedLogId").textValue()).isEqualTo("7003");
    }

    @ParameterizedTest
    @CsvSource({"SUCCESS, can no longer be marked as resolved", "UNCONFIRMED, may still be sending"})
    void shouldSayWhy_whenItCannotBeResolved(EmailStatus status, String reason) throws Exception {
        afterTheAttempt(status);

        MockHttpServletResponse response = resolve("7003");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(json(response).path("errorMessage").textValue()).contains(reason);
        assertThat(json(response).has("resolvedLogId")).isFalse();
    }

    @Test
    void shouldSayThatThereIsNone_whenNoEmailHasTheNumber() throws Exception {
        MockHttpServletResponse response = resolve("7004");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(json(response).path("errorMessage").textValue()).isEqualTo("This email was not found.");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "7003 OR 1=1", "2147483648"})
    void shouldResolveNothing_whenTheNumberIsUnreadable(String logId) throws Exception {
        assertThat(resolve(logId).getStatus()).isEqualTo(400);

        verifyNoInteractions(emails);
    }
}
