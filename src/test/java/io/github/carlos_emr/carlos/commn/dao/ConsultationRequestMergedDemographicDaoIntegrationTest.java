/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationRequestListItemDTO;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins what {@link ConsultationRequestMergedDemographicDaoImpl} adds to the three consultation reads that no
 * other test runs through the merged bean: {@code getConsults(Integer)}, {@code getConsultationsByStatus} and
 * {@code findConsultationDTOsByDemographicId}. Each read answers the patient's own rows first and then, for every
 * patient merged into it (a {@code demographic_merged} row that is not deleted), that patient's rows, with no
 * sorting across the two and no merge followed beyond one level. The row-list read is covered by
 * {@code ConsultationListProjectionIntegrationTest}.
 *
 * <p>All patients and requests are made up. The test runs on the in-memory H2 context of {@link CarlosTestBase}
 * and rolls back.</p>
 */
@Tag("integration")
@Tag("dao")
@Tag("consultation")
@Transactional
class ConsultationRequestMergedDemographicDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ConsultationRequestDao requests;
    @PersistenceContext
    private EntityManager entityManager;

    private int patient() {
        Demographic patient = new Demographic();
        patient.setSex("M");
        patient.setFirstName("Fake");
        patient.setLastName("Merged");
        patient.setPrefName("");
        entityManager.persist(patient);
        return patient.getDemographicNo();
    }

    private void merge(int child, int parent, boolean deleted) {
        DemographicMerged merge = new DemographicMerged();
        merge.setDemographicNo(child);
        merge.setMergedTo(parent);
        merge.setDeleted(deleted ? 1 : 0);
        entityManager.persist(merge);
    }

    private int request(int patient, String status, int day) {
        ConsultationRequest request = new ConsultationRequest();
        request.setDemographicId(patient);
        request.setStatus(status);
        request.setSendTo("merged-team");
        request.setReferralDate(java.sql.Date.valueOf("2097-04-" + (day < 10 ? "0" + day : day)));
        request.setLastUpdateDate(new java.util.Date());
        requests.persist(request);
        return request.getId();
    }

    private void commit() {
        entityManager.flush();
        entityManager.clear();
    }

    private static List<Integer> ids(List<ConsultationRequest> rows) {
        return rows.stream().map(ConsultationRequest::getId).toList();
    }

    private static List<Integer> dtoIds(List<ConsultationRequestListItemDTO> rows) {
        return rows.stream().map(ConsultationRequestListItemDTO::getId).toList();
    }

    @Test
    void shouldUseTheMergedDaoBean_forTheConsultationRequestDao() {
        assertThat(requests).isInstanceOf(ConsultationRequestMergedDemographicDaoImpl.class);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldListTheParentRequestFirst_thenTheChildRequest() {
        int parent = patient();
        int child = patient();
        int childRequest = request(child, "1", 20);
        int parentRequest = request(parent, "1", 10);
        merge(child, parent, false);
        commit();
        assertThat(ids(requests.getConsults(parent))).containsExactly(parentRequest, childRequest);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldListEveryMergedChild_whenSeveralWereMerged() {
        int parent = patient();
        int firstChild = patient();
        int secondChild = patient();
        int parentRequest = request(parent, "1", 10);
        int firstRequest = request(firstChild, "1", 11);
        int secondRequest = request(secondChild, "1", 12);
        merge(firstChild, parent, false);
        merge(secondChild, parent, false);
        commit();
        List<Integer> listed = ids(requests.getConsults(parent));
        assertThat(listed).hasSize(3);
        assertThat(listed.get(0)).isEqualTo(parentRequest);
        assertThat(listed.subList(1, 3)).containsExactlyInAnyOrder(firstRequest, secondRequest);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldLeaveOutADeletedMergeAndAnUnrelatedPatient_forTheRequestList() {
        int parent = patient();
        int child = patient();
        int deleted = patient();
        int unrelated = patient();
        int parentRequest = request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        request(deleted, "1", 12);
        request(unrelated, "1", 13);
        merge(child, parent, false);
        merge(deleted, parent, true);
        commit();
        assertThat(ids(requests.getConsults(parent))).containsExactly(parentRequest, childRequest);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldNotListTheParentRequests_whenAskedForTheChild() {
        int parent = patient();
        int child = patient();
        request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        merge(child, parent, false);
        commit();
        assertThat(ids(requests.getConsults(child))).containsExactly(childRequest);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldNotFollowAMerge_ofAMergedChild() {
        int parent = patient();
        int child = patient();
        int grandchild = patient();
        int parentRequest = request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        request(grandchild, "1", 12);
        merge(child, parent, false);
        merge(grandchild, child, false);
        commit();
        assertThat(ids(requests.getConsults(parent))).containsExactly(parentRequest, childRequest);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldListOnlyTheOwnRequests_whenNothingWasMerged() {
        int patient = patient();
        int other = patient();
        int first = request(patient, "1", 10);
        request(other, "1", 11);
        commit();
        assertThat(ids(requests.getConsults(patient))).containsExactly(first);
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldAnswerNothing_forAPatientWithoutRequests() {
        int patient = patient();
        commit();
        assertThat(requests.getConsults(patient)).isEmpty();
        assertThat(requests.getConsultationsByStatus(patient, "1")).isEmpty();
        assertThat(requests.findConsultationDTOsByDemographicId(patient)).isEmpty();
    }

    @Test
    void shouldListParentAndChildRequests_ofTheAskedStatus() {
        int parent = patient();
        int child = patient();
        int parentOpen = request(parent, "1", 10);
        request(parent, "2", 11);
        int childOpen = request(child, "1", 12);
        request(child, "4", 13);
        merge(child, parent, false);
        commit();
        assertThat(ids(requests.getConsultationsByStatus(parent, "1"))).containsExactly(parentOpen, childOpen);
    }

    @Test
    void shouldAskTheChildForTheSameStatus_whenTheParentHasNoneOfIt() {
        int parent = patient();
        int child = patient();
        request(parent, "1", 10);
        int childDone = request(child, "4", 11);
        merge(child, parent, false);
        commit();
        assertThat(ids(requests.getConsultationsByStatus(parent, "4"))).containsExactly(childDone);
        assertThat(requests.getConsultationsByStatus(parent, "9")).isEmpty();
    }

    @Test
    void shouldLeaveOutADeletedMerge_whenListingByStatus() {
        int parent = patient();
        int child = patient();
        int deleted = patient();
        int parentRequest = request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        request(deleted, "1", 12);
        merge(child, parent, false);
        merge(deleted, parent, true);
        commit();
        assertThat(ids(requests.getConsultationsByStatus(parent, "1"))).containsExactly(parentRequest, childRequest);
    }

    @Test
    void shouldNotListTheParentRequests_whenAskedForTheChildByStatus() {
        int parent = patient();
        int child = patient();
        request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        merge(child, parent, false);
        commit();
        assertThat(ids(requests.getConsultationsByStatus(child, "1"))).containsExactly(childRequest);
    }

    @Test
    void shouldKeepEachPatientsOrder_whenListingTheParentThenTheChildDtos() {
        int parent = patient();
        int child = patient();
        int parentOld = request(parent, "1", 10);
        int parentNew = request(parent, "1", 12);
        int childOld = request(child, "1", 20);
        int childNew = request(child, "1", 22);
        merge(child, parent, false);
        commit();
        // The plain read lists each patient newest first; the merged read appends the child's list after the parent's
        // without sorting the two together, so the child's newer requests come last.
        assertThat(dtoIds(requests.findConsultationDTOsByDemographicId(parent)))
                .containsExactly(parentNew, parentOld, childNew, childOld);
    }

    @Test
    void shouldLeaveOutADeletedMergeAndAnUnrelatedPatient_forTheDtoList() {
        int parent = patient();
        int child = patient();
        int deleted = patient();
        int unrelated = patient();
        int parentRequest = request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        request(deleted, "1", 12);
        request(unrelated, "1", 13);
        merge(child, parent, false);
        merge(deleted, parent, true);
        commit();
        assertThat(dtoIds(requests.findConsultationDTOsByDemographicId(parent))).containsExactly(parentRequest, childRequest);
    }

    @Test
    void shouldNotListTheParentDtos_whenAskedForTheChild() {
        int parent = patient();
        int child = patient();
        request(parent, "1", 10);
        int childRequest = request(child, "1", 11);
        merge(child, parent, false);
        commit();
        assertThat(dtoIds(requests.findConsultationDTOsByDemographicId(child))).containsExactly(childRequest);
    }

    @Test
    void shouldListOnlyTheOwnDtos_whenNothingWasMerged() {
        int patient = patient();
        int other = patient();
        int first = request(patient, "1", 10);
        request(other, "1", 11);
        commit();
        assertThat(dtoIds(requests.findConsultationDTOsByDemographicId(patient))).containsExactly(first);
    }
}
