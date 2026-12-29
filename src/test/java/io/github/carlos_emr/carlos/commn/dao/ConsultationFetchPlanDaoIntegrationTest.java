/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.consultations.ConsultationRequestSearchFilter;
import io.github.carlos_emr.carlos.consultations.ConsultationResponseSearchFilter;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationRequestConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationServiceConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The same cold loads and detached conversions run against H2 and the MariaDB DAO harness.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("dao")
@Tag("consultation")
@Transactional
class ConsultationFetchPlanDaoIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;
    @Autowired
    private ConsultationRequestDao requests;
    @Autowired
    private ConsultationServiceDao services;
    @Autowired
    private ConsultRequestDao requestSearch;
    @Autowired
    private ConsultResponseDao responseSearch;

    @Test
    void shouldRenderConsultationAndReadProxyIds_whenRequestIsDetached() {
        ProfessionalSpecialist specialist = specialist("One");
        DemographicContact contact = new DemographicContact();
        contact.setDemographicNo(60001);
        contact.setContactId("23");
        contact.setRole("Cardiology");
        contact.setFacilityId(1);
        contact.setCreator("991122");
        contact.setCreated(new Date());
        contact.setUpdateDate(contact.getCreated());
        em.persist(contact);
        ConsultationRequest saved = request(60001);
        saved.setProfessionalSpecialist(specialist);
        saved.setDemographicContact(contact);
        ConsultationRequest unassigned = request(60002);
        em.flush();
        em.clear();

        ConsultationRequest owner = requests.find(saved.getId());
        em.clear();
        assertThat(owner.getSpecialistId()).isEqualTo(specialist.getId());
        assertThat(owner.getDemographicContactId()).isEqualTo(contact.getId());
        assertThat(Hibernate.isInitialized(owner.getProfessionalSpecialist())).isFalse();
        assertThat(Hibernate.isInitialized(owner.getDemographicContact())).isFalse();

        // The edit form checks ownership in the same transaction before loading the details.
        requests.find(saved.getId());
        ConsultationRequest details = withStatementCount(1, () -> requests.getConsultation(saved.getId()));
        ConsultationRequest missing = requests.getConsultation(unassigned.getId());
        em.clear();
        assertThat(details.getDemographicContact().getRole()).isEqualTo("Cardiology");
        var dto = new ConsultationRequestConverter().getAsTransferObject(null, details);
        assertThat(dto.getProfessionalSpecialist().getLastName()).isEqualTo("One");
        assertThat(missing.getProfessionalSpecialist()).isNull();
        assertThat(missing.getDemographicContact()).isNull();
    }

    @Test
    void shouldLoadCompleteRostersOnlyForDetachedServiceViews_whenServicesHaveZeroOrManyMembers() {
        ConsultationServices referring = new ConsultationServices(ConsultationServiceDao.REFERRING_DOCTOR);
        referring.setActive("1");
        referring.setSpecialists(new ArrayList<>(List.of(specialist("One"), specialist("Two"))));
        em.persist(referring);
        ConsultationServices empty = new ConsultationServices("FAKE unassigned");
        empty.setActive("1");
        em.persist(empty);
        em.flush();
        em.clear();

        ConsultationServices directory = services.findByDescription(referring.getServiceDesc());
        assertThat(Hibernate.isInitialized(directory.getSpecialists())).isFalse();
        em.clear();
        var active = withStatementCount(1, services::findActiveWithSpecialists);
        em.clear();
        assertThat(active).extracting(ConsultationServices::getId)
                .containsOnlyOnce(referring.getId(), empty.getId());
        var converter = new ConsultationServiceConverter();
        for (var service : active) {
            var dto = converter.getAsTransferObject(null, service);
            if (service.getId().equals(empty.getId())) {
                assertThat(dto.getSpecialists()).isEmpty();
            } else if (service.getId().equals(referring.getId())) {
                assertThat(dto.getSpecialists()).hasSize(2);
            }
        }

        ConsultationServices duplicate = new ConsultationServices(ConsultationServiceDao.REFERRING_DOCTOR);
        duplicate.setActive("1");
        em.persist(duplicate);
        em.flush();
        em.clear();
        var byName = withStatementCount(1, () -> services.findReferringDoctorService(true));
        em.clear();
        assertThat(byName.getId()).isEqualTo(referring.getId());
        assertThat(byName.getSpecialists()).extracting(ProfessionalSpecialist::getLastName)
                .containsExactlyInAnyOrder("One", "Two");
    }

    @Test
    void shouldPreserveDetachedPatientSnapshots_whenPagingOverMergedCharts() {
        Provider provider = new Provider("991122", "FAKE", "doctor", "F", "Family", "Test");
        em.persist(provider);
        Integer id = patientWithConsultations(provider.getProviderNo());
        Integer orphanId = patientWithConsultations("998877");
        em.flush();
        for (int child : List.of(62001, 62002)) {
            em.createNativeQuery("insert into demographic_merged (demographic_no, merged_to, deleted) values (?1, ?2, 0)")
                    .setParameter(1, child).setParameter(2, id).executeUpdate();
        }
        em.clear();

        ConsultationRequestSearchFilter requestsFilter = new ConsultationRequestSearchFilter();
        requestsFilter.setNumToReturn(2);
        requestsFilter.setTeam("FAKE7554");
        List<Object[]> requestPage = withStatementCount(2, () -> requestSearch.search(requestsFilter));
        em.clear();
        ConsultationResponseSearchFilter responsesFilter = new ConsultationResponseSearchFilter();
        responsesFilter.setNumToReturn(2);
        responsesFilter.setTeam("FAKE7554");
        List<Object[]> responsePage = withStatementCount(2, () -> responseSearch.search(responsesFilter));
        em.clear();
        for (List<Object[]> page : List.of(requestPage, responsePage)) {
            var snapshots = page.stream().map(result ->
                    EmbeddedRecordSnapshots.demographic(null, (Demographic) result[result.length - 2])).toList();
            assertThat(snapshots).extracting(snapshot -> snapshot.getDemographicNo())
                    .containsExactlyInAnyOrder(id, orphanId);
            for (var snapshot : snapshots) {
                if (id.equals(snapshot.getDemographicNo())) {
                    assertThat(snapshot.getSubRecord()).containsExactlyInAnyOrder(62001, 62002);
                    assertThat(snapshot.getProvider().getProviderNo()).isEqualTo(provider.getProviderNo());
                } else {
                    assertThat(snapshot.getSubRecord()).isEmpty();
                    assertThat(snapshot.getProviderNo()).isEqualTo("998877");
                    assertThat(snapshot.getProvider()).isNull();
                }
            }
        }
    }

    private <T> T withStatementCount(int expected, Supplier<T> load) {
        var stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            T result = load.get();
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(expected);
            return result;
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    private Integer patientWithConsultations(String providerNo) {
        Demographic patient = new Demographic(null, "FAKE", "Chart");
        patient.setPrefName("");
        patient.setProviderNo(providerNo);
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        em.persist(patient);
        Integer id = patient.getDemographicNo();
        request(id).setSendTo("FAKE7554");
        ConsultationResponse response = new ConsultationResponse();
        response.setDemographicNo(id);
        response.setStatus("1");
        response.setSendTo("FAKE7554");
        em.persist(response);
        return id;
    }

    private ProfessionalSpecialist specialist(String name) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setFirstName("FAKE");
        specialist.setLastName(name);
        specialist.setSpecialtyType("Cardiology");
        em.persist(specialist);
        return specialist;
    }

    private ConsultationRequest request(Integer patient) {
        ConsultationRequest request = new ConsultationRequest();
        request.setDemographicId(patient);
        request.setStatus("1");
        request.setProviderNo("991122");
        request.setReferralDate(new Date());
        em.persist(request);
        return request;
    }
}
