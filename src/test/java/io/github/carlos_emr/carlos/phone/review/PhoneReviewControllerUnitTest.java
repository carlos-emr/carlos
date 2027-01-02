/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import java.util.List;
import java.util.function.Predicate;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The review of phone numbers with its service: who sees which row, and that only what was shown can be marked as seen. */
@Tag("unit")
class PhoneReviewControllerUnitTest {

    private static final String PAGE = "/admin/phoneReview";
    private static final String MARK_SEEN = "/admin/phoneReviewMarkSeen";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PhoneReviewDao dao = mock(PhoneReviewDao.class);
    private final ClinicDAO clinics = mock(ClinicDAO.class);
    private final PhoneReviewController controller =
            new PhoneReviewController(new PhoneReviewService(security, dao, clinics));
    private MockedStatic<LogAction> audit;
    private PageServletFixture pages;
    private HttpSession session;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        audit = mockStatic(LogAction.class);
        when(security.hasPrivilege(any(), eq("_admin"), eq("r"), any())).thenReturn(true);
        when(dao.page(any(), anyBoolean(), anyBoolean(), any(), nullable(String.class))).thenAnswer(call ->
                PhoneReviewViewModel.page(call.getArgument(0), List.of(), false, 42, call.getArgument(1), null));
        pages = PageServletFixture.with(security, PhoneReviewController.class, () -> controller);
        session = pages.signedIn("GET", PAGE).getSession();
    }

    @AfterEach
    void close() {
        pages.close();
        audit.close();
    }

    private void allowChanges() {
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(true);
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.request(method, address);
        request.setSession(session);
        for (int field = 0; field < fields.length; field += 2) {
            request.setParameter(fields[field], fields[field + 1]);
        }
        return pages.send(request);
    }

    @Test
    void shouldNeedTheRightOfAnAdministrator_always() {
        DeclaredRights.assertNeeds(controller, "show", SecurityInfoManager.READ, "_admin");
        DeclaredRights.assertNeeds(controller, "markSeen", SecurityInfoManager.WRITE, "_admin");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldRejectWrongVerb_forMarkSeen(String verb) throws Exception {
        allowChanges();

        MockHttpServletResponse response = send(verb, MARK_SEEN, "list", "notesMoved", "seenToken", "x");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
    }

    /** The button of a page that was open during an update: it must not look as if the list had been marked. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRefuseTheMark_atTheAddressOfThePage(String verb) throws Exception {
        assertThat(send(verb, PAGE, "method", "markSeen", "list", "notesMoved").getStatus()).isIn(400, 405);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldLogOnlyThePage_andForbidCaching() throws Exception {
        MockHttpServletResponse response = send("GET", PAGE, "list", "notesMoved");

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/phoneReview.jsp");
        audit.verify(() -> LogAction.log("read", "phone review", null, request));
        audit.verifyNoMoreInteractions();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("seenToken")).isNull();
        verify(dao).page(any(), eq(false), eq(false), any(), isNull());
    }

    @Test
    void shouldEnforcePerChartPermissions_forEachRow() throws Exception {
        when(security.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("23"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(23))).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("25"))).thenReturn(true);
        when(dao.page(any(), anyBoolean(), eq(true), any(), isNull())).thenAnswer(call -> {
            Predicate<String> check = call.getArgument(3);
            assertThat(check.test("23")).isTrue();
            assertThat(check.test("24")).isFalse();
            assertThat(check.test("25")).as("chart lock independent of demographic read").isFalse();
            return PhoneReviewViewModel.page(call.getArgument(0), List.of(), false, 0, false, null);
        });

        assertThat(send("GET", PAGE).getStatus()).isEqualTo(200);

        verify(security).hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("24"));
    }

    @Test
    void shouldMarkOnlyWhatWasShown_andOnlyOnce() throws Exception {
        allowChanges();
        send("GET", PAGE, "list", "notesMoved");
        String token = (String) request.getAttribute("seenToken");
        assertThat(token).isNotBlank();

        MockHttpServletResponse marked = send("POST", MARK_SEEN, "list", "notesMoved", "through", "500", "seenToken", token);

        assertThat(marked.getRedirectedUrl()).isEqualTo("/carlos/admin/phoneReview?list=notesMoved");
        verify(dao).markSeen(ListName.notesMoved, 42);
        assertThat(send("POST", MARK_SEEN, "list", "notesMoved", "seenToken", token).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"notesMoved", "notesNotKept", "conversion", "toReview", "unknown", ""})
    void shouldRejectUnseenMarkers_forEachList(String list) throws Exception {
        allowChanges();

        assertThat(send("POST", MARK_SEEN, "list", list, "seenToken", "x", "through", "99").getStatus()).isEqualTo(400);

        verify(dao, never()).markSeen(any(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "+1", "01", "2.0", "4x", " 8", "2147483648", "-0"})
    void shouldRejectMalformedClinicKeys_beforeReading(String raw) throws Exception {
        assertThat(send("GET", PAGE, "table", "clinic", "record", raw).getStatus()).isEqualTo(400);
        verifyNoInteractions(dao, clinics);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "NOTESMOVED"})
    void shouldRejectAnUnknownList_beforeReading(String list) throws Exception {
        assertThat(send("GET", PAGE, "list", list).getStatus()).isEqualTo(400);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "9", "10"})
    void shouldReturn404_forMissingClinics(String raw) throws Exception {
        allowChanges();
        Clinic clinic = new Clinic();
        clinic.setId(9);
        when(clinics.getClinic()).thenReturn(clinic);

        assertThat(send("GET", PAGE, "table", "clinic", "record", raw).getStatus()).isEqualTo(404);

        if (Integer.parseInt(raw) <= 0) {
            verifyNoInteractions(clinics);
        }
    }
}
