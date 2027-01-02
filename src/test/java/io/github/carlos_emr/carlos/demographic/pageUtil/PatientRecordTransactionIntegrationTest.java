/* Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static io.github.carlos_emr.carlos.test.support.ServiceTransactions.withTransactions;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator.NewPatientHomeSource;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Registration and master record are each stored as a whole or not at all, in a real database. The waiting list is the last
 * thing that both store, so its failure shows what the others have left behind.
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("demographic")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PatientRecordTransactionIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "999998";
    private static final int LIST = 7;

    @Autowired private DemographicDao patients;
    @Autowired private DemographicCustDao customs;
    @Autowired private DemographicExtDao extensions;
    @Autowired private DemographicArchiveDao archives;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    private final DemographicExtArchiveDao extensionArchives = mock(DemographicExtArchiveDao.class);
    private final PatientConsentManager consents = mock(PatientConsentManager.class);
    private final WaitingListService waitingLists = mock(WaitingListService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest form = new MockHttpServletRequest();
    private final List<Integer> created = new ArrayList<>();
    private PatientPhonePersister phones;

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        phones = new PatientPhonePersister(extensions, mock(PhoneOriginalDao.class));
        form.setParameter("last_name", "FAKE-NEW");
        form.setParameter("first_name", "FAKE-GIVEN");
        form.setParameter("sex", "F");
        form.setParameter("list_id", String.valueOf(LIST));
    }

    @AfterEach
    void removeWhatWasCommitted() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            for (int patient : created) {
                em.createQuery("DELETE FROM DemographicExt e WHERE e.demographicNo = :patient").setParameter("patient", patient)
                        .executeUpdate();
                em.createQuery("DELETE FROM DemographicCust c WHERE c.id = :patient").setParameter("patient", patient)
                        .executeUpdate();
                em.createQuery("DELETE FROM DemographicArchive a WHERE a.demographicNo = :patient")
                        .setParameter("patient", patient).executeUpdate();
                em.createQuery("DELETE FROM Demographic d WHERE d.demographicNo = :patient").setParameter("patient", patient)
                        .executeUpdate();
            }
        });
    }

    @Test
    void shouldStoreThePatientWithAllRows_whenTheRegistrationSucceeds() {
        int patient = registrations().register(user, registration(), () -> { });
        created.add(patient);

        assertThat(patients.getDemographic(String.valueOf(patient)).getLastName()).isEqualTo("FAKE-NEW");
        assertThat(customs.find(patient)).isNotNull();
        assertThat(count("DemographicArchive a WHERE a.demographicNo = " + patient)).isOne();
    }

    @Test
    void shouldLeaveNoPatientBehind_whenTheRegistrationFailsAtItsLastWrite() {
        long before = count("Demographic d");
        long rows = count("DemographicExt e");
        doThrow(new IllegalStateException("synthetic")).when(waitingLists).add(eq(LIST), anyInt(), any(), any());

        PatientRegistrationService service = registrations();
        PatientRegistrationCommand registration = registration();
        assertThatThrownBy(() -> service.register(user, registration, () -> { })).hasMessage("synthetic");

        assertThat(count("Demographic d")).isEqualTo(before);
        assertThat(count("DemographicExt e")).isEqualTo(rows);
    }

    @Test
    void shouldKeepTheRecordAsItWas_whenTheWaitingListCannotBeStored() {
        int patient = storedPatient();
        long archived = count("DemographicArchive a WHERE a.demographicNo = " + patient);
        form.setParameter("area", "FAKE-AREA");
        form.setParameter("cust3", "FAKE alert");
        when(waitingLists.changeOrPutBack(eq(LIST), eq(patient), any(), any())).thenThrow(new IllegalStateException("synthetic"));

        MasterRecordService service = records();
        MasterRecordCommand change = new MasterRecordCommand(patient, PROVIDER, PatientFormFields.of(form), "", LIST);
        Demographic draft = patients.getDemographic(String.valueOf(patient));
        assertThatThrownBy(() -> service.save(user, change, draft)).hasMessage("synthetic");

        assertThat(patients.getDemographic(String.valueOf(patient)).getLastName()).isEqualTo("FAKE-BEFORE");
        assertThat(customs.find(patient)).isNull();
        assertThat(extensions.getDemographicExtByDemographicNo(patient)).extracting(DemographicExt::getKey)
                .doesNotContain("area");
        assertThat(count("DemographicArchive a WHERE a.demographicNo = " + patient)).isEqualTo(archived);
    }

    @Test
    void shouldStoreTheRecord_whenThePatientHasNeverBeenOnTheList() {
        int patient = storedPatient();
        when(waitingLists.changeOrPutBack(eq(LIST), eq(patient), any(), any())).thenReturn(false);

        boolean onList = records().save(user, new MasterRecordCommand(patient, PROVIDER, PatientFormFields.of(form), "", LIST),
                patients.getDemographic(String.valueOf(patient)));

        assertThat(onList).isFalse();
        assertThat(patients.getDemographic(String.valueOf(patient)).getLastName()).isEqualTo("FAKE-NEW");
    }

    private PatientRegistrationCommand registration() {
        PatientFormFields fields = PatientFormFields.of(form);
        List<String> problems = new ArrayList<>();
        Demographic patient = PatientRegistrationCommand.patient(fields, PROVIDER, problems);
        assertThat(problems).isEmpty();
        PhoneFormResult numbers = PhoneFormValidator.checkNewPatient(
                DemographicPhoneForm.values(fields, "", null, java.util.Map.of()), "", NewPatientHomeSource.CLINIC_DEFAULT);
        DemographicCust custom = PatientRegistrationCommand.custom(fields);
        return new PatientRegistrationCommand(fields, patient, custom, numbers, List.of(), LIST);
    }

    private PatientRegistrationService registrations() {
        return withTransactions(new PatientRegistrationService(patients, customs, extensions, archives, extensionArchives,
                phones, consents, waitingLists), transactions);
    }

    private MasterRecordService records() {
        return withTransactions(new MasterRecordService(patients, customs, extensions, archives, extensionArchives, phones,
                consents, waitingLists), transactions);
    }

    private int storedPatient() {
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-BEFORE");
        patient.setFirstName("FAKE-GIVEN");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        new TransactionTemplate(transactions).executeWithoutResult(status -> patients.save(patient));
        created.add(patient.getDemographicNo());
        return patient.getDemographicNo();
    }

    private long count(String rows) {
        return em.createQuery("SELECT COUNT(*) FROM " + rows, Long.class).getSingleResult();
    }
}
