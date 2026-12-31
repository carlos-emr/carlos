package io.github.carlos_emr.carlos.dashboard.handler;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.service.DrilldownPatientsService;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * An indicator finds the patients whom {@link DrilldownPatientsService#exclude} has left out of it.
 *
 * @since 2026-03-07
 */
@Tag("integration")
@Tag("dashboard")
@DisplayName("Patients whom an indicator leaves out")
@Transactional
class ExcludeDemographicHandlerIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "100";
    private static final String INDICATOR = ExcludeDemographicHandler.nameOf("FAKE indicator", "Chronic", "Diabetes");

    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private DemographicExtDao demographicExtDao;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final LoggedInInfo user = new LoggedInInfo();
    private final ExcludeDemographicHandler excludeDemographicHandler = new ExcludeDemographicHandler();
    private final List<Integer> demoNos = new ArrayList<>();
    private DrilldownPatientsService service;

    @BeforeEach
    void storeTenPatients() {
        for (int i = 0; i < 10; i++) {
            Demographic demographic = new Demographic();
            demographic.setFirstName("Synthetic" + i);
            demographic.setLastName("ExclusionFixture");
            demographic.setProviderNo(PROVIDER_NO);
            demographic.setSex("F");
            demographic.setMonthOfBirth("06");
            demographic.setDateOfBirth("20");
            demographic.setYearOfBirth("1985");
            demographic.setPatientStatus("AC");
            demographicDao.save(demographic);
            demoNos.add(demographic.getDemographicNo());
        }
        hibernateTemplate.flush();
        user.setLoggedInProvider(new Provider(PROVIDER_NO));
        excludeDemographicHandler.setLoggedinInfo(user);
        service = new DrilldownPatientsService(demographicDao, demographicExtDao, mock(TicklerManager.class),
                mock(MessagingManager.class), mock(ProviderManager.class));
    }

    @Test
    void shouldFindNobody_whenNoDemographicsAreExcluded() {
        assertThat(excludeDemographicHandler.getDemoIds(INDICATOR)).isEmpty();
    }

    @Test
    void shouldFindOnlyThePatient_whoIsExcluded() {
        assertThat(service.exclude(user, PROVIDER_NO, demoNos.get(5), INDICATOR)).isTrue();

        assertThat(excludeDemographicHandler.getDemoIds(INDICATOR)).containsExactly(demoNos.get(5));
    }

    @Test
    void shouldFindAllPatients_whoAreExcluded() {
        demoNos.forEach(patient -> service.exclude(user, PROVIDER_NO, patient, INDICATOR));

        assertThat(excludeDemographicHandler.getDemoIds(INDICATOR)).containsExactlyInAnyOrderElementsOf(demoNos);
    }

    @Test
    void shouldFindNobody_whomAnotherProviderOrAnotherIndicatorExcludes() {
        service.exclude(user, "101", demoNos.get(0), INDICATOR);
        service.exclude(user, PROVIDER_NO, demoNos.get(1), "FAKE other indicator|Chronic|Diabetes");

        assertThat(excludeDemographicHandler.getDemoIds(INDICATOR)).isEmpty();
    }

    @Test
    void shouldExcludeAPatientAgain_whenTheFirstTimeIsMoreThanAYearAgo() {
        Integer patient = demoNos.get(0);
        assertThat(service.exclude(user, PROVIDER_NO, patient, INDICATOR)).isTrue();
        assertThat(service.exclude(user, PROVIDER_NO, patient, INDICATOR)).isFalse();

        excludedOn(patient, LocalDateTime.now().minusDays(364));
        assertThat(excludeDemographicHandler.getDemoIds(INDICATOR)).containsExactly(patient);
        assertThat(service.exclude(user, PROVIDER_NO, patient, INDICATOR)).isFalse();

        excludedOn(patient, LocalDateTime.now().minusDays(366));
        assertThat(excludeDemographicHandler.getDemoIds(INDICATOR)).isEmpty();
        assertThat(service.exclude(user, PROVIDER_NO, patient, INDICATOR)).isTrue();
    }

    private void excludedOn(Integer patient, LocalDateTime day) {
        entityManager.flush();
        entityManager.createQuery("update DemographicExt x set x.dateCreated = :day where x.demographicNo = :patient")
                .setParameter("day", Timestamp.valueOf(day)).setParameter("patient", patient).executeUpdate();
        entityManager.clear();
    }
}
