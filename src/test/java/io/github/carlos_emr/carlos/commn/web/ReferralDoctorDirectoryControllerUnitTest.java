/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.util.WebUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.QueryPage;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.web.ReferralLabelChecklist.Label;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The directory has the doctors 7 and 8. */
@DisplayName("ReferralDoctorDirectoryController")
@Tag("unit")
class ReferralDoctorDirectoryControllerUnitTest {

    private static final String LIST = "/admin/ManageBillingReferral";
    private static final String SEARCH = "/admin/ManageBillingReferralSearch";
    private static final String UPDATE = "/admin/ManageBillingReferralUpdateLabelList";
    private static final String PAGE = "/WEB-INF/jsp/admin/billingreferralAdmin.jsp";

    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>(Set.of("_billing:r", "_billing:w", "_admin.misc:r"));
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProfessionalSpecialistDao doctors = mock(ProfessionalSpecialistDao.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ReferralDoctorDirectoryController.class,
            () -> new ReferralDoctorDirectoryController(doctors, rights));

    private MockHttpSession session = new MockHttpSession();
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull())).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
        for (int id : new int[]{7, 8}) {
            ProfessionalSpecialist doctor = new ProfessionalSpecialist(id);
            doctor.setLastName("FAKE-Last" + id);
            doctor.setFirstName("First");
            when(doctors.find(id)).thenReturn(doctor);
        }
        when(doctors.findDirectoryPage(any(), any(), any(), any(), any(), eq(true), anyInt())).thenReturn(noDoctors());
        when(doctors.findDirectoryPage(any(), any(), any(), any(), any(), eq(false), anyInt())).thenReturn(noDoctors());
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldShowAllDoctors_whenThePageOpens() throws Exception {
        ReferralLabelChecklist.of(session).add(0, new Label(7, "FAKE-Last7, First"));

        send("GET", LIST, "tablePage", "2");

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        verify(doctors).findDirectoryPage(null, null, null, null, null, true, 2);
        assertThat(request.getAttribute("selectedReferralIds")).isEqualTo(List.of(7));
        assertThat(request.getAttribute("labels")).isEqualTo(List.of(new Label(7, "FAKE-Last7, First")));
        assertThat(request.getAttribute("labelsRevision")).isEqualTo(1L);
        assertThat(request.getAttribute("labelsPerBatch")).isEqualTo(200);
        assertThat(request.getAttribute("serverTableAction")).isEqualTo(request.getContextPath() + LIST);
        assertThat(parametersOfThePager()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"123,123", "000123,000123", "+123,123"})
    void shouldLookForTheReferralNumber_whenTheNameIsANumber(String typed, String number) throws Exception {
        send("GET", SEARCH, "nameQuery", typed, "specialtyQuery", "", "addressQuery", "");

        verify(doctors).findDirectoryPage(number, null, null, null, null, true, 0);
        assertThat(request.getAttribute("name")).isEqualTo(typed);
    }

    @ParameterizedTest
    @CsvSource({"2147483648,2147483648,''", "FAKE,FAKE,''", "'FAKE , Given',FAKE,Given", "'FAKE,Given,Second',FAKE,'Given,Second'"})
    void shouldLookForTheName_whenItIsNoNumber(String typed, String last, String first) throws Exception {
        send("GET", SEARCH, "nameQuery", typed, "specialtyQuery", "Cardio", "addressQuery", "1 FAKE", "tablePage", "1");

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        verify(doctors).findDirectoryPage(null, last, first, "Cardio", "1 FAKE", false, 1);
    }

    @Test
    void shouldSearchAgainForTheSame_whenAnotherPageIsWanted() throws Exception {
        send("GET", SEARCH, "nameQuery", "FAKE", "specialtyQuery", "Cardio", "addressQuery", "", "showHidden", "on");

        verify(doctors).findDirectoryPage(null, "FAKE", "", "Cardio", "", true, 0);
        assertThat(request.getAttribute("showHidden")).isEqualTo(true);
        assertThat(request.getAttribute("serverTableAction")).isEqualTo(request.getContextPath() + SEARCH);
        assertThat(parametersOfThePager()).containsOnlyKeys("nameQuery", "specialtyQuery", "addressQuery", "showHidden")
                .containsEntry("nameQuery", new String[]{"FAKE"}).containsEntry("showHidden", new String[]{"on"});
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, SEARCH})
    void shouldReadNothing_whenThereCannotBeSuchAPage(String address) throws Exception {
        for (String page : new String[]{"-1", "second"}) {
            send("GET", address, "tablePage", page);
            assertThat(response.getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(doctors);
    }

    @Test
    void shouldChangeTheList_asTheUserTicks() throws Exception {
        assertThat(change(200, 0, "id", "7", "checked", "true")).containsExactly(7);
        assertThat(change(200, 1, "id", "8", "checked", "true")).containsExactly(7, 8);
        assertThat(change(200, 2, "id", "8", "checked", "true")).containsExactly(7, 8);
        assertThat(change(200, 3, "id", "7", "checked", "false")).containsExactly(8);
        assertThat(change(200, 4, "clear", "true")).isEmpty();
        assertThat(change(200, 5, "clear", "true")).isEmpty();
    }

    @Test
    void shouldGiveTheNames_toTheScriptOfThePage() throws Exception {
        change(200, 0, "id", "7", "checked", "true");

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("[{\"id\":7,\"formattedName\":\"FAKE-Last7, First\"}]");
    }

    @Test
    void shouldNotUndoANewerChange_whenARequestComesLate() throws Exception {
        change(200, 0, "id", "7", "checked", "true");
        change(200, 1, "clear", "true");

        assertThat(change(409, 0, "id", "7", "checked", "true")).isEmpty();
        change(200, 2, "clear", "true");
        assertThat(change(409, 2, "id", "7", "checked", "true")).isEmpty();
        assertThat(change(200, 3, "id", "7", "checked", "true")).containsExactly(7);
    }

    @Test
    void shouldKeepTheList_whenItIsFull() throws Exception {
        ReferralLabelChecklist checklist = ReferralLabelChecklist.of(session);
        for (int i = 0; i < ReferralLabelChecklist.MAX_LABELS_PER_BATCH; i++) {
            checklist.add(i, new Label(1000 + i, "FAKE"));
        }

        assertThat(change(400, 200, "id", "7", "checked", "true")).hasSize(200).doesNotContain(7);

        assertThat(checklist.selection().revision()).isEqualTo(200);
        assertThat(change(200, 200, "id", "1000", "checked", "false")).hasSize(199);
    }

    @ParameterizedTest
    @CsvSource({"9,404", "invalid,400", "'',400"})
    void shouldKeepTheList_whenTheDoctorIsUnknown(String id, int status) throws Exception {
        change(200, 0, "id", "7", "checked", "true");

        send("POST", UPDATE, "revision", "1", "id", id, "checked", "true");

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(ReferralLabelChecklist.of(session).selection().doctors()).containsExactly(7);
        assertThat(ReferralLabelChecklist.of(session).selection().revision()).isEqualTo(1);
    }

    @Test
    void shouldChangeTheListOnlyUnderTheLockOfTheSession_becauseMoreThanOneWindowCanChangeIt() throws Exception {
        session = new MockHttpSession() {
            @Override
            public void setAttribute(String name, Object value) {
                if (value instanceof ReferralLabelChecklist.Selection) {
                    assertThat(Thread.holdsLock(WebUtils.getSessionMutex(this))).isTrue();
                }
                super.setAttribute(name, value);
            }
        };

        assertThat(change(200, 0, "id", "7", "checked", "true")).containsExactly(7);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldChangeNothing_whenTheRequestIsNoPost(String method) throws Exception {
        send(method, UPDATE, "revision", "0", "clear", "true");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(ReferralLabelChecklist.of(session).selection().revision()).isZero();
    }

    @Test
    void shouldRefuse_whenTheRightIsMissing() throws Exception {
        held.remove("_billing:w");
        send("POST", UPDATE, "revision", "0", "clear", "true");
        assertThat(response.getStatus()).isEqualTo(403);

        held.clear();
        for (String address : List.of(LIST, SEARCH)) {
            send("GET", address);
            assertThat(response.getStatus()).as(address).isEqualTo(403);
        }
        verifyNoInteractions(doctors);
    }

    @Test
    void shouldRequireAdminOrAdminMiscRead_inAdditionToBillingRead() throws Exception {
        held.clear();
        held.addAll(Set.of("_billing:r", "_billing:w"));
        for (String address : List.of(LIST, SEARCH)) {
            send("GET", address);
            assertThat(response.getStatus()).as(address).isEqualTo(403);
        }
        send("POST", UPDATE, "revision", "0", "id", "7", "checked", "true");
        assertThat(response.getStatus()).as(UPDATE).isEqualTo(403);
        assertThat(ReferralLabelChecklist.of(session).selection().doctors()).isEmpty();
        verifyNoInteractions(doctors);

        for (String adminRight : List.of("_admin:r", "_admin.misc:r")) {
            held.clear();
            held.addAll(Set.of("_billing:r", "_billing:w", adminRight));
            send("GET", LIST);
            assertThat(response.getStatus()).as("LIST with " + adminRight).isEqualTo(200);
            send("GET", SEARCH);
            assertThat(response.getStatus()).as("SEARCH with " + adminRight).isEqualTo(200);
            send("POST", UPDATE, "revision", String.valueOf(ReferralLabelChecklist.of(session).selection().revision()),
                    "clear", "true");
            assertThat(response.getStatus()).as("UPDATE with " + adminRight).isEqualTo(200);
        }
    }

    private List<Integer> change(int status, long revision, String... parameters) throws Exception {
        String[] all = java.util.Arrays.copyOf(parameters, parameters.length + 2);
        all[parameters.length] = "revision";
        all[parameters.length + 1] = String.valueOf(revision);
        send("POST", UPDATE, all);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader(ReferralLabelChecklist.REVISION_HEADER))
                .isEqualTo(String.valueOf(ReferralLabelChecklist.of(session).selection().revision()));
        return new ObjectMapper().readTree(response.getContentAsString()).valueStream().map(row -> row.get("id").asInt()).toList();
    }

    private void send(String method, String address, String... parameters) throws Exception {
        MockHttpServletRequest signedIn = pages.signedIn(method, address);
        if (signedIn.getSession(false) != null) {
            signedIn.getSession().getAttributeNames().asIterator().forEachRemaining(
                    name -> session.setAttribute(name, signedIn.getSession().getAttribute(name)));
        }
        request = signedIn;
        request.setSession(session);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        response = pages.send(request);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String[]> parametersOfThePager() {
        return (Map<String, String[]>) request.getAttribute("serverTableParameters");
    }

    private static QueryPage<ProfessionalSpecialist> noDoctors() {
        return new QueryPage<>(List.of(), 0, 0, 15);
    }
}
