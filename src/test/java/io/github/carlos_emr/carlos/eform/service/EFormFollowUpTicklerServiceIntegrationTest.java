/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.TicklerDocumentAccess;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService.FollowUp;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService.Outcome;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** The follow-up tickler a visual eForm promises, against real tickler and attachment rows. */
@DisplayName("eForm follow-up tickler")
@Tag("integration")
@Tag("eform")
@Tag("tickler")
@Transactional
class EFormFollowUpTicklerServiceIntegrationTest extends CarlosTestBase {
    private static final String MRP = "900001";
    private static final String OTHER_DOCTOR = "900002";
    private static final String SIGNED_IN = "900003";
    private static final String MESSAGE = "Check for results of FAKE referral";

    @Autowired private TicklerManager ticklerManager;
    @Autowired private TicklerDao ticklerDao;
    @Autowired private TicklerDocsDao ticklerDocsDao;
    @Autowired private DemographicDao demographicDao;
    @Autowired private ProviderDao providerDao;
    @Autowired private EFormDataDao eFormDataDao;
    @Autowired private SecurityInfoManager securityInfoManager;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entities;

    private EFormFollowUpTicklerService service;
    private LoggedInInfo signedIn;
    private Demographic patient;

    @BeforeEach
    void setUpClinic() {
        for (String providerNo : List.of(MRP, OTHER_DOCTOR, SIGNED_IN)) {
            hibernateTemplate.save(provider(providerNo, "1"));
        }
        hibernateTemplate.flush();
        patient = patient(MRP);
        signedIn = new LoggedInInfo();
        signedIn.setLoggedInProvider(provider(SIGNED_IN, "1"));
        var attachments = new TicklerAttachmentService(ticklerDocsDao, securityInfoManager, mock(DocumentDao.class),
                mock(PatientLabRoutingDao.class), eFormDataDao, mock(HRMDocumentToDemographicDao.class),
                mock(FormsManager.class), mock(DocumentAttachmentManager.class), ticklerDao,
                mock(TicklerDocumentAccess.class));
        service = new EFormFollowUpTicklerService(ticklerManager, attachments, ticklerDao, ticklerDocsDao,
                demographicDao, providerDao, mock(ProgramManager2.class));
    }

    private static Provider provider(String providerNo, String status) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName("FAKE-" + providerNo);
        provider.setFirstName("FAKE");
        provider.setProviderType("doctor");
        provider.setSex("F");
        provider.setSpecialty("");
        provider.setStatus(status);
        return provider;
    }

    private Demographic patient(String providerNo) {
        Demographic created = new Demographic();
        created.setFirstName("FAKE");
        created.setLastName("FAKE-Patient");
        created.setSex("F");
        created.setYearOfBirth("1980");
        created.setMonthOfBirth("01");
        created.setDateOfBirth("01");
        created.setPatientStatus("AC");
        created.setProviderNo(providerNo);
        demographicDao.save(created);
        hibernateTemplate.flush();
        return created;
    }

    private int savedForm() {
        EFormData form = new EFormData();
        form.setFormId(7);
        form.setFormName("FAKE referral");
        form.setSubject("");
        form.setDemographicId(patient.getDemographicNo());
        form.setCurrent(true);
        form.setFormDate(new Date());
        form.setFormTime(new Date());
        form.setProviderNo(SIGNED_IN);
        form.setFormData("<html></html>");
        form.setPatientIndependent(false);
        eFormDataDao.persist(form);
        return form.getId();
    }

    private Outcome ensure(int fdid, Integer sourceFdid, int weeks) {
        return service.ensureTickler(signedIn,
                new FollowUp(patient.getDemographicNo(), fdid, sourceFdid, weeks, MESSAGE));
    }

    private List<Tickler> ticklers() {
        return ticklerDao.findActiveByDemographicNo(patient.getDemographicNo());
    }

    private static LocalDate day(Date date) {
        return new Timestamp(date.getTime()).toLocalDateTime().toLocalDate();
    }

    @Test
    @DisplayName("should create one tickler for the patient's main provider after the chosen weeks")
    void shouldCreateTicklerForTheMainProvider_withTheChosenWeeks() {
        int form = savedForm();

        assertThat(ensure(form, null, 3)).isEqualTo(Outcome.CREATED);

        assertThat(ticklers()).singleElement().satisfies(tickler -> {
            assertThat(tickler.getTaskAssignedTo()).isEqualTo(MRP);
            assertThat(tickler.getCreator()).isEqualTo(SIGNED_IN);
            assertThat(tickler.getMessage()).isEqualTo(MESSAGE);
            assertThat(day(tickler.getServiceDate())).isEqualTo(LocalDate.now().plusWeeks(3));
            assertThat(ticklerDocsDao.findByTicklerId(tickler.getId()))
                    .extracting(TicklerDocs::getDocType, TicklerDocs::getDocumentNo)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(TicklerDocs.DOCTYPE_EFORM, form));
        });
    }

    @Test
    @DisplayName("should keep the pending tickler when the saved form is saved, faxed or downloaded again")
    void shouldKeepThePendingTickler_whenTheSavedFormIsSentAgain() {
        int first = savedForm();
        int second = savedForm();
        int third = savedForm();
        ensure(first, null, 5);

        assertThat(ensure(second, first, 5)).isEqualTo(Outcome.ALREADY_PENDING);
        assertThat(ensure(third, second, 5)).isEqualTo(Outcome.ALREADY_PENDING);

        assertThat(ticklers()).singleElement().satisfies(tickler ->
                assertThat(ticklerDocsDao.findByTicklerId(tickler.getId())).extracting(TicklerDocs::getDocumentNo)
                        .containsExactly(first, second, third));
    }

    @Test
    @DisplayName("should still find the pending tickler after the saved form was only previewed as a PDF")
    void shouldKeepThePendingTickler_whenThePdfWasPreviewedInBetween() {
        int first = savedForm();
        int previewed = savedForm();
        ensure(first, null, 3);

        service.keepPendingTickler(signedIn, new FollowUp(patient.getDemographicNo(), previewed, first, 3, MESSAGE));

        assertThat(ensure(savedForm(), previewed, 3)).isEqualTo(Outcome.ALREADY_PENDING);
        assertThat(ticklers()).hasSize(1);
    }

    @Test
    @DisplayName("should create no tickler for a PDF preview")
    void shouldCreateNoTickler_whenOnlyThePdfIsPreviewed() {
        for (String mainProvider : new String[] {MRP, null}) {
            patient = patient(mainProvider);
            for (Integer source : new Integer[] {null, savedForm()}) {
                service.keepPendingTickler(signedIn,
                        new FollowUp(patient.getDemographicNo(), savedForm(), source, 3, MESSAGE));
            }
            assertThat(ticklers()).isEmpty();
        }
    }

    @Test
    @DisplayName("should create another tickler when the clinician chooses another interval")
    void shouldCreateAnotherTickler_whenTheWeeksWereChanged() {
        int first = savedForm();
        ensure(first, null, 5);

        assertThat(ensure(savedForm(), first, 2)).isEqualTo(Outcome.CREATED);

        assertThat(ticklers()).extracting(tickler -> day(tickler.getServiceDate()))
                .containsExactlyInAnyOrder(LocalDate.now().plusWeeks(5), LocalDate.now().plusWeeks(2));
    }

    @Test
    @DisplayName("should create another tickler when the earlier one is completed, past due or somebody else's")
    void shouldCreateAnotherTickler_whenTheEarlierOneNoLongerServes() {
        int completed = savedForm();
        ensure(completed, null, 5);
        Tickler done = ticklers().get(0);
        done.setStatus(Tickler.STATUS.C);
        ticklerDao.merge(done);
        assertThat(ensure(savedForm(), completed, 5)).isEqualTo(Outcome.CREATED);

        int due = savedForm();
        ensure(due, null, 6);
        Tickler past = ticklers().stream().filter(t -> day(t.getServiceDate()).equals(LocalDate.now().plusWeeks(6)))
                .findFirst().orElseThrow();
        past.setCreateDate(java.sql.Date.valueOf(LocalDate.now().minusWeeks(7)));
        past.setServiceDate(java.sql.Date.valueOf(LocalDate.now().minusWeeks(1)));
        ticklerDao.merge(past);
        assertThat(ensure(savedForm(), due, 6)).isEqualTo(Outcome.CREATED);

        int moved = savedForm();
        ensure(moved, null, 7);
        patient.setProviderNo(OTHER_DOCTOR);
        demographicDao.save(patient);
        hibernateTemplate.flush();
        assertThat(ensure(savedForm(), moved, 7)).isEqualTo(Outcome.CREATED);
        assertThat(ticklers()).filteredOn(t -> OTHER_DOCTOR.equals(t.getTaskAssignedTo())).hasSize(1);
    }

    @Test
    @DisplayName("should create an active reminder when the one in memory has since been completed")
    void shouldRecheckTheReminder_whenResendingWithAnOlderCopyOfTheTickler() {
        int first = savedForm();
        ensure(first, null, 5);
        Tickler earlier = ticklers().getFirst();
        // Bulk updates bypass the persistence context, leaving it as stale as a resend that
        // started reading before another clinician completed the task.
        assertThat(entities.createQuery("update Tickler t set t.status = :done where t.id = :id")
                .setParameter("done", Tickler.STATUS.C).setParameter("id", earlier.getId()).executeUpdate()).isOne();
        assertThat(earlier.getStatus()).isEqualTo(Tickler.STATUS.A);

        int resent = savedForm();
        assertThat(ensure(resent, first, 5)).isEqualTo(Outcome.CREATED);

        assertThat(ticklers()).singleElement().satisfies(active -> {
            assertThat(active.getId()).isNotEqualTo(earlier.getId());
            assertThat(ticklerDocsDao.findByTicklerId(active.getId())).extracting(TicklerDocs::getDocumentNo)
                    .containsExactly(resent);
        });
        assertThat(ticklerDocsDao.findByTicklerId(earlier.getId())).extracting(TicklerDocs::getDocumentNo)
                .containsExactly(first);
    }

    @Test
    @DisplayName("should recheck a link that was detached and manually reattached while resending")
    void shouldRecheckTheAutomaticLink_whenOnlyTheCachedLinkIsAutomatic() {
        int first = savedForm();
        ensure(first, null, 5);
        TicklerDocs earlier = ticklerDocsDao.findByDocument(first, TicklerDocs.DOCTYPE_EFORM).getFirst();
        // The attachment picker revives the same row, clearing the automatic flag.
        assertThat(entities.createQuery("update TicklerDocs d set d.eformFollowUp = false where d.id = :id")
                .setParameter("id", earlier.getId()).executeUpdate()).isOne();
        assertThat(earlier.isEformFollowUp()).isTrue();

        assertThat(ensure(savedForm(), first, 5)).isEqualTo(Outcome.CREATED);

        assertThat(ticklers()).hasSize(2);
        assertThat(ticklerDocsDao.findByTicklerId(earlier.getTicklerId())).extracting(TicklerDocs::getDocumentNo)
                .containsExactly(first);
    }

    @Test
    @DisplayName("should not take a colleague's tickler about the same form for the promised one")
    void shouldCreateTheTickler_whenTheFormHasAnUnrelatedTickler() {
        int form = savedForm();
        Tickler unrelated = new Tickler();
        unrelated.setDemographicNo(patient.getDemographicNo());
        unrelated.setCreator(OTHER_DOCTOR);
        unrelated.setTaskAssignedTo(MRP);
        unrelated.setMessage("FAKE call the patient");
        unrelated.setServiceDate(java.sql.Date.valueOf(LocalDate.now().plusDays(1)));
        ticklerDao.persist(unrelated);
        ticklerDocsDao.persist(new TicklerDocs(unrelated.getId(), form, TicklerDocs.DOCTYPE_EFORM, OTHER_DOCTOR));

        assertThat(ensure(savedForm(), form, 5)).isEqualTo(Outcome.CREATED);

        assertThat(ticklers()).hasSize(2);
    }

    @Test
    @DisplayName("should say that there is nobody to remind when the patient has no active main provider")
    void shouldReportNoProvider_whenThePatientHasNoActiveMainProvider() {
        hibernateTemplate.save(provider("900004", "0"));
        for (String providerNo : new String[] {null, "", " ", "0", "900004"}) {
            patient = patient(providerNo);
            assertThat(ensure(savedForm(), null, 5)).as("provider [%s]", providerNo).isEqualTo(Outcome.NO_PROVIDER);
            assertThat(ticklers()).isEmpty();
        }
    }

    @Test
    @DisplayName("should recognize the automatic follow-up even if the language changes")
    void shouldKeepThePendingTickler_whenTheMessageChanges() {
        int first = savedForm();
        ensure(first, null, 5);
        hibernateTemplate.flush();
        hibernateTemplate.clear();

        FollowUp resend = new FollowUp(patient.getDemographicNo(), savedForm(), first, 5, "FAKE vérifier les résultats");
        assertThat(service.ensureTickler(signedIn, resend)).isEqualTo(Outcome.ALREADY_PENDING);
        assertThat(ticklers()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE call the patient", MESSAGE})
    @DisplayName("should not mistake a manual reminder due on the same date for the promised one")
    void shouldCreateTheTickler_whenTheFormHasAnUnrelatedTicklerWithTheSameDate(String manualMessage) {
        int form = savedForm();
        Tickler unrelated = new Tickler();
        unrelated.setDemographicNo(patient.getDemographicNo());
        unrelated.setCreator(OTHER_DOCTOR);
        unrelated.setTaskAssignedTo(MRP);
        unrelated.setMessage(manualMessage);
        unrelated.setServiceDate(java.sql.Date.valueOf(LocalDate.now().plusWeeks(5)));
        ticklerDao.persist(unrelated);
        ticklerDocsDao.persist(new TicklerDocs(unrelated.getId(), form, TicklerDocs.DOCTYPE_EFORM, OTHER_DOCTOR));

        assertThat(ensure(savedForm(), form, 5)).isEqualTo(Outcome.CREATED);

        assertThat(ticklers()).extracting(Tickler::getMessage)
                .containsExactlyInAnyOrder(manualMessage, MESSAGE);
        assertThat(ticklerDocsDao.findByTicklerId(unrelated.getId())).extracting(TicklerDocs::getDocumentNo)
                .containsExactly(form);
    }
}
