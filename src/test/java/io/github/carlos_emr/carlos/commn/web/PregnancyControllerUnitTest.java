/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.Query;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PregnancyControllerUnitTest extends CarlosUnitTestBase {
    private static final String SAVED = "/carlos/Pregnancy?demographicNo=101&saved=true";
    private static final Map<String, String> ADDRESSES = Map.of("list", "/Pregnancy", "new", "/PregnancyNew",
            "edit", "/PregnancyEdit", "create", "/PregnancyCreate", "complete", "/PregnancyComplete");

    private MockHttpSession session;
    private Map<String, String> values;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EpisodeDao episodes;
    private SecurityInfoManager security;
    private EntityManager em;
    private EntityManagerFactory factory;
    private PlatformTransactionManager transactions;
    private TypedQuery<Episode> current;
    private Query patientLock;
    private Episode stored;
    private PageServletFixture pages;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void prepare() {
        session = new MockHttpSession();
        PageServletFixture.signIn(session);
        values = new HashMap<>(Map.of("demographicNo", "101", "code", "72892002", "episodeId", "7",
                "startDate", "2026-01-02", "endDate", "2026-02-03", "notes", "Literal <script> ' & notes"));
        episodes = createAndRegisterMock(EpisodeDao.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(true);
        em = mock(EntityManager.class);
        factory = createAndRegisterMock(EntityManagerFactory.class);
        transactions = createAndRegisterMock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        TransactionSynchronizationManager.bindResource(factory, new EntityManagerHolder(em));
        patientLock = mock(Query.class, RETURNS_SELF);
        when(em.createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no=:patient FOR UPDATE")).thenReturn(patientLock);
        when(patientLock.getResultList()).thenReturn(List.of(101));
        current = mock(TypedQuery.class, RETURNS_SELF);
        when(em.createQuery(anyString(), eq(Episode.class))).thenReturn(current);
        when(current.getResultList()).thenReturn(List.of());
        stored = pregnancy(101);
        when(episodes.find(7)).thenReturn(stored);
        when(em.find(Episode.class, 7, LockModeType.PESSIMISTIC_WRITE)).thenReturn(stored);
        pages = PageServletFixture.withRegisteredMocks(PregnancyController.class);
    }

    @AfterEach void releaseContext() {
        pages.close();
        TransactionSynchronizationManager.unbindResource(factory);
    }

    /** Sends the values to the address of the operation, in the one session of the test. */
    private MockHttpServletResponse send(String operation) throws Exception {
        return send(Set.of("create", "complete").contains(operation) ? "POST" : "GET", ADDRESSES.get(operation));
    }

    private MockHttpServletResponse send(String verb, String address) throws Exception {
        request = pages.request(verb, address);
        request.setSession(session);
        values.forEach(request::setParameter);
        response = pages.send(request);
        return response;
    }

    private void assertSaved(String operation) throws Exception {
        assertThat(send(operation).getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(SAVED);
    }

    private static Episode pregnancy(int patient) {
        Episode episode = new Episode();
        episode.setId(7);
        episode.setDemographicNo(patient);
        episode.setCode("72892002");
        episode.setCodingSystem("SnomedCore");
        episode.setStatus("Current");
        episode.setStartDateStr("2026-01-02");
        episode.setNotes("Original");
        return episode;
    }

    @ParameterizedTest @CsvSource({"create,GET", "create,HEAD", "complete,GET", "complete,HEAD", "create,PUT", "complete,DELETE"})
    void shouldRejectMutation_whenNotPost(String operation, String verb) throws Exception {
        assertThat(send(verb, ADDRESSES.get(operation)).getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(episodes, em, transactions, security);
    }

    @ParameterizedTest @ValueSource(strings = {"saveFormAjax", "saveMeasurementAjax", "doDelete", "doComplete", "createGBSLabReq", "createGTTLabReq", "getMeds", "getLatestFormIdByPregnancy", "recordPrint", "unknown", "list", "create", "complete"})
    void shouldRejectTheParameter_whenItNamesAnOperation(String operation) throws Exception {
        values.put("method", operation);
        assertThat(send("GET", "/Pregnancy").getStatus()).isEqualTo(400);
        assertThat(send("POST", "/Pregnancy").getStatus()).isEqualTo(405);
        verifyNoInteractions(episodes, em, transactions, security);
    }

    @ParameterizedTest @CsvSource({"list,list", "new,form", "edit,form"})
    void shouldReadWithoutWriting_whenReadOnlyRoleOpensGet(String operation, String page) throws Exception {
        when(security.hasPrivilege(any(), eq("_pregnancy"), eq("w"), eq(101))).thenReturn(false);
        assertThat(send(operation).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/pregnancy/" + page + ".jsp");
        assertThat(request.getAttribute("canWrite")).isEqualTo(false);
        verifyNoInteractions(em, transactions);
        verify(episodes, never()).persist(any());
        verify(episodes, never()).merge(any());
    }

    @ParameterizedTest @ValueSource(strings = {"create", "complete"})
    void shouldDenyWrite_whenReadOnlyRolePosts(String operation) throws Exception {
        when(security.hasPrivilege(any(), eq("_pregnancy"), eq("w"), eq(101))).thenReturn(false);
        assertThat(send(operation).getStatus()).isEqualTo(403);
        verifyNoInteractions(episodes, em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"list", "new", "edit", "create", "complete"})
    void shouldDenyEveryOperation_whenIndividualChartRestricted(String operation) throws Exception {
        when(security.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(false);
        assertThat(send(operation).getStatus()).isEqualTo(403);
        verifyNoInteractions(episodes, em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"_pregnancy", "_eChart"})
    void shouldDenyRead_whenModuleOrChartReadMissing(String object) throws Exception {
        when(security.hasPrivilege(any(), eq(object), eq("r"), eq(101))).thenReturn(false);
        assertThat(send("list").getStatus()).isEqualTo(403);
        verifyNoInteractions(episodes, em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"", "-1", "0", "bad", "2147483648", "https://example.invalid", "//example.invalid"})
    void shouldRejectPatient_whenIdentifierInvalid(String patient) throws Exception {
        values.put("demographicNo", patient);
        assertThat(send("create").getStatus()).isEqualTo(400);
        verifyNoInteractions(episodes, em, transactions);
    }

    @Test void shouldRejectPatient_whenMissingDespiteSessionLastChart() throws Exception {
        values.remove("demographicNo");
        session.setAttribute("demographicNo", "101");
        assertThat(send("list").getStatus()).isEqualTo(400);
        verifyNoInteractions(episodes);
    }

    @Test void shouldRejectPatient_whenAliasesConflict() throws Exception {
        values.put("demographic_no", "202");
        assertThat(send("complete").getStatus()).isEqualTo(400);
        verifyNoInteractions(em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "complete"})
    void shouldHideEpisode_whenItBelongsToAnotherPatient(String operation) throws Exception {
        stored.setDemographicNo(202);
        assertThat(send(operation).getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("episode")).isNull();
        assertThat(stored.getStatus()).isEqualTo("Current");
        assertThat(stored.getNotes()).isEqualTo("Original");
        verify(em, never()).flush();
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "complete"})
    void shouldRejectEpisode_whenItsNumberIsMissingOrUnreadable(String operation) throws Exception {
        for (String number : List.of("", "bad", "2147483648")) {
            values.put("episodeId", number);
            assertThat(send(operation).getStatus()).as(number).isEqualTo(400);
        }
        verifyNoInteractions(episodes, em, transactions);
    }

    @Test void shouldHideEpisode_whenItIsNotPregnancy() throws Exception {
        stored.setCode("other");
        assertThat(send("complete").getStatus()).isEqualTo(404);
        verify(em, never()).flush();
    }

    @ParameterizedTest @ValueSource(strings = {"", "0001-01-01", "0999-12-31", "2026-02-30", "2026-1-1", "bad", "2999-01-01"})
    void shouldRejectCreate_whenDateInvalid(String date) throws Exception {
        values.put("startDate", date);
        assertThat(send("create").getStatus()).isEqualTo(400);
        verifyNoInteractions(em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"new", "create"})
    void shouldRejectThePregnancy_whenItsTypeIsUnknown(String operation) throws Exception {
        values.put("code", "other");
        assertThat(send(operation).getStatus()).isEqualTo(400);
        verifyNoInteractions(episodes, em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"create", "complete"})
    void shouldRejectTheNotes_whenTheColumnCannotHoldThem(String operation) throws Exception {
        values.put("notes", "é".repeat(32768));
        assertThat(send(operation).getStatus()).isEqualTo(400);
        verifyNoInteractions(em, transactions);
    }

    @ParameterizedTest @ValueSource(strings = {"", "0001-01-01", "0999-12-31", "2026-02-30", "2026-1-1", "bad", "2999-01-01", "2026-01-01"})
    void shouldPreserveEpisode_whenCompletionDateInvalid(String date) throws Exception {
        values.put("endDate", date);
        assertThat(send("complete").getStatus()).isEqualTo(400);
        assertThat(stored.getStatus()).isEqualTo("Current");
        assertThat(stored.getEndDate()).isNull();
        verify(em, never()).flush();
    }

    @Test void shouldRejectDuplicate_whenCurrentPregnancyExists() throws Exception {
        when(current.getResultList()).thenReturn(List.of(stored));
        assertThat(send("create").getStatus()).isEqualTo(409);
        verify(em, never()).persist(any());
    }

    @Test void shouldRejectReplay_whenPregnancyAlreadyComplete() throws Exception {
        stored.setStatus("Complete");
        assertThat(send("complete").getStatus()).isEqualTo(409);
        assertThat(stored.getNotes()).isEqualTo("Original");
        verify(em, never()).flush();
    }

    @Test void shouldCreateAndRedirect_whenSubmissionValid() throws Exception {
        assertSaved("create");
        verify(em).persist(argThat(value -> value instanceof Episode episode
                && episode.getDemographicNo() == 101 && "Current".equals(episode.getStatus())
                && "Literal <script> ' & notes".equals(episode.getNotes()) && "999998".equals(episode.getLastUpdateUser())));
        var order = inOrder(em);
        order.verify(em).createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no=:patient FOR UPDATE");
        verify(patientLock).setParameter("patient", 101);
        verify(em, never()).find(eq(Demographic.class), any(), any(LockModeType.class));
        order.verify(em).createQuery(anyString(), eq(Episode.class));
        order.verify(em).persist(any());
        order.verify(em).flush();
        verify(transactions).commit(any());
    }

    @Test void shouldCompleteAndAudit_whenSubmissionValid() throws Exception {
        assertSaved("complete");
        assertThat(stored.getStatus()).isEqualTo("Complete");
        assertThat(stored.getEndDateStr()).isEqualTo("2026-02-03");
        assertThat(stored.getLastUpdateUser()).isEqualTo("999998");
        verify(em).flush();
        verify(transactions).commit(any());
    }

    private void issueToken(String patient) {
        values.put(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PREGNANCY_CREATE, patient));
    }

    private void assertSubmissionRefused() throws Exception {
        assertThat(send("create").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(response.getStatus()).isEqualTo(409);
        verifyNoInteractions(em, transactions);
    }

    @Test void shouldReuseSavedHistory_whenCreateTokenReplayedWithChangedFields() throws Exception {
        issueToken("101");
        assertSaved("create");
        clearInvocations(em, transactions);
        values.put("code", "invalid");
        assertSaved("create");
        verifyNoInteractions(em, transactions);
    }

    @Test void shouldRefuseCreate_whenTokenBelongsToAnotherPatient() throws Exception {
        issueToken("202");
        assertSubmissionRefused();
    }

    @Test void shouldPermitRetry_whenValidationWroteNothing() throws Exception {
        issueToken("101");
        values.put("startDate", "bad");
        assertThat(send("create").getStatus()).isEqualTo(400);
        verifyNoInteractions(em, transactions);
        values.put("startDate", "2026-01-02");
        assertSaved("create");
        verify(em).persist(any());
    }

    @Test void shouldRefuseReplay_whenCommitOutcomeUnknown() throws Exception {
        issueToken("101");
        doThrow(new IllegalStateException("Commit acknowledgement lost")).when(transactions).commit(any());
        assertThat(send("create").getStatus()).isEqualTo(500);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
        clearInvocations(em, transactions);
        assertSubmissionRefused();
    }

    @Test void shouldIssueFreshPatientBoundToken_whenAddFormRenderedAgain() throws Exception {
        assertThat(send("new").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/pregnancy/form.jsp");
        String first = (String) request.getAttribute("formSubmissionToken");
        send("new");
        String second = (String) request.getAttribute("formSubmissionToken");
        assertThat(first).isNotBlank().isNotEqualTo(second);
        values.put(FormSubmissionGuard.PARAMETER, first);
        assertSaved("create");
    }
}
