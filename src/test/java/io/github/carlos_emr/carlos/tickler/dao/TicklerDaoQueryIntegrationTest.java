/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.tickler.dao;

import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for TicklerDao query and filter operations.
 *
 * <p>This test class validates complex query operations including date range
 * searches, custom filters, and pagination. These operations involve more
 * sophisticated database queries than simple find operations.</p>
 *
 * @since 2025-01-17
 * @see TicklerDao
 * @see TicklerDaoBaseIntegrationTest
 * @see CustomFilter
 */
@DisplayName("Tickler DAO Query Integration Tests")
@Tag("integration")
@Tag("database")
@Tag("slow")
@Tag("read")
public class TicklerDaoQueryIntegrationTest extends TicklerDaoBaseIntegrationTest {

    @Test
    void shouldOrderClinicalPrioritiesInBothDirections_whenPagingTicklers() {
        for (Tickler.PRIORITY priority : List.of(Tickler.PRIORITY.Low, Tickler.PRIORITY.High, Tickler.PRIORITY.Normal)) {
            Tickler row = createTickler(1001, "issue4170-priority", Tickler.STATUS.A);
            row.setPriority(priority);
        }
        entityManager.flush();
        CustomFilter filter = new CustomFilter();
        filter.setStartDate(null);
        filter.setEndDate(null);
        filter.setSearchTerm("issue4170-priority");
        filter.setSortColumn("priority");
        filter.setSort_order("asc");
        assertThat(ticklerDao.getTicklerDTOs(filter, 0, 10)).extracting(io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO::getPriority)
                .containsExactly(Tickler.PRIORITY.High, Tickler.PRIORITY.Normal, Tickler.PRIORITY.Low);
        assertThat(ticklerDao.getTicklerDTOs(filter, 1, 1)).extracting(io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO::getPriority)
                .containsExactly(Tickler.PRIORITY.Normal);
        filter.setSort_order("desc");
        assertThat(ticklerDao.getTicklerDTOs(filter, 0, 10)).extracting(io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO::getPriority)
                .containsExactly(Tickler.PRIORITY.Low, Tickler.PRIORITY.Normal, Tickler.PRIORITY.High);
    }

    @Nested
    @DisplayName("Date Range Queries")
    class DateRangeQueries {

        @Test
        @Tag("search")
        @DisplayName("should find ticklers within date range for demographic and status")
        void shouldFindTicklers_whenSearchingWithinDateRange() {
            // Given
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_MONTH, -5);
            Date fiveDaysAgo = cal.getTime();

            cal.add(Calendar.DAY_OF_MONTH, 10);
            Date fiveDaysFromNow = cal.getTime();

            // When
            List<Tickler> results = ticklerDao.search_tickler_bydemo(1001, "A", fiveDaysAgo, fiveDaysFromNow);

            // Then
            assertThat(results).isNotNull();
            if (!results.isEmpty()) {
                assertThat(results).allMatch(t -> t.getDemographicNo().equals(1001));
            }
        }

        @Test
        @Tag("search")
        @DisplayName("should return comments that the patient tickler view can render after detachment")
        void shouldInitializeComments_whenSearchingPatientTicklers() {
            Tickler tickler = entityManager.createQuery(
                    "select t from Tickler t where t.demographicNo = :demographicNo", Tickler.class)
                    .setParameter("demographicNo", 1001)
                    .getSingleResult();
            TicklerComment comment = new TicklerComment();
            comment.setTicklerNo(tickler.getId());
            comment.setProviderNo("999998");
            comment.setMessage("Visible patient tickler comment");
            entityManager.persist(comment);
            entityManager.flush();
            entityManager.clear();

            Calendar range = Calendar.getInstance();
            range.add(Calendar.DAY_OF_MONTH, -1);
            Date begin = range.getTime();
            range.add(Calendar.DAY_OF_MONTH, 2);
            List<Tickler> results = ticklerDao.search_tickler_bydemo(1001, "A", begin, range.getTime());
            assertThat(results).hasSize(1);

            Tickler found = results.getFirst();
            entityManager.detach(found);
            assertThat(found.getComments()).extracting(TicklerComment::getMessage)
                    .contains("Visible patient tickler comment");
        }
    }

    @Nested
    @DisplayName("Custom Filter Operations")
    class CustomFilterOperations {

        @Test
        @Tag("filter")
        @DisplayName("should apply custom filter and return matching ticklers")
        void shouldReturnFilteredTicklers_whenCustomFilterApplied() {
            // Given
            CustomFilter filter = new CustomFilter();
            filter.setStatus("A");
            filter.setPriority("High");

            // When
            List<Tickler> results = ticklerDao.getTicklers(filter);

            // Then
            assertThat(results).isNotNull();
            assertThat(results).anyMatch(t -> t.getPriority() == Tickler.PRIORITY.High);
            assertThat(results).allMatch(t -> t.getStatus() == Tickler.STATUS.A);
        }
    }

    /**
     * The lab displays (labDisplay.jsp, labDisplayAjax.jsp) print each linked tickler's assignee after
     * these lookups have returned and the transaction has ended (#4722). The base data assigns patient
     * 1001's tickler to 999998 and patient 1002's to 999999, both seeded as "Test Provider".
     */
    @Nested
    @DisplayName("Lab-linked tickler lookups")
    class LabLinkedTicklerLookups {

        private Integer ticklerIdOf(Integer demographicNo) {
            return entityManager.createQuery("select t.id from Tickler t where t.demographicNo = :demographicNo", Integer.class)
                    .setParameter("demographicNo", demographicNo)
                    .getSingleResult();
        }

        private void assertAssigneeReadableAfterDetach(List<Tickler> results, String providerNo) {
            assertThat(results).hasSize(1);
            Tickler found = results.getFirst();
            // clear() detaches the tickler and every proxy it holds, as the end of the request's transaction does.
            entityManager.clear();
            assertThat(Hibernate.isInitialized(found.getAssignee())).as("the assignee is loaded with the tickler").isTrue();
            assertThat(found.getAssignee().getProviderNo()).isEqualTo(providerNo);
            assertThat(found.getAssignee().getLastName()).isEqualTo("Provider");
        }

        @Test
        @Tag("query")
        @DisplayName("should load the assignee with the lab's ticklers for a patient")
        void shouldLoadAssignee_whenFindingLabTicklersForPatient() {
            Integer ticklerId = ticklerIdOf(1002);
            entityManager.clear();

            List<Tickler> results = ticklerDao.findByTicklerNosDemo(List.of(ticklerId), 1002);

            assertAssigneeReadableAfterDetach(results, "999999");
        }

        @Test
        @Tag("query")
        @DisplayName("should load the assignee with the lab's ticklers assigned to one provider")
        void shouldLoadAssignee_whenFindingLabTicklersAssignedToProvider() {
            Integer ticklerId = ticklerIdOf(1001);
            entityManager.clear();

            List<Tickler> results = ticklerDao.findByTicklerNosAssignedTo(List.of(ticklerId), "999998", 1001);

            assertAssigneeReadableAfterDetach(results, "999998");
        }
    }

    @Nested
    @DisplayName("Pagination")
    class Pagination {

        @Test
        @Tag("query")
        @DisplayName("should return correct page of results with pagination")
        void shouldReturnCorrectPage_whenPaginationApplied() {
            // Given
            CustomFilter filter = new CustomFilter();
            filter.setStatus("A");

            // When
            List<Tickler> page1 = ticklerDao.getTicklers(filter, 0, 2);
            List<Tickler> page2 = ticklerDao.getTicklers(filter, 2, 2);

            // Then
            assertThat(page1).hasSizeLessThanOrEqualTo(2);
            assertThat(page2).hasSizeLessThanOrEqualTo(2);
            if (!page1.isEmpty() && !page2.isEmpty()) {
                assertThat(page1.get(0).getId()).isNotEqualTo(page2.get(0).getId());
            }
        }

        @Test
        @Tag("security")
        @Tag("query")
        @DisplayName("should enforce facility and CAISI program-role scope accurately across SQL pagination and totals")
        void shouldEnforceProgramAccessScope_accuratelyAcrossPaginationAndTotals() {
            // Seed 5 ticklers with distinctive search tag so counts/pages are exact:
            // 1. Unscoped legacy tickler (programId = null) -> VISIBLE
            Tickler legacyNull = createTickler(1001, "caisi-scope-6701 legacy-null", Tickler.STATUS.A);
            legacyNull.setProgramId(null);
            legacyNull.setCreator("OTHER1");
            legacyNull.setTaskAssignedTo("OTHER1");

            // 2. Program 10 assigned to DOC1 (authorized shared role for NURSE1) -> VISIBLE
            Tickler sharedDoctor = createTickler(1001, "caisi-scope-6701 shared-doc", Tickler.STATUS.A);
            sharedDoctor.setProgramId(10);
            sharedDoctor.setCreator("DOC1");
            sharedDoctor.setTaskAssignedTo("DOC1");

            // 3. Program 10 created by NURSE1 (assigned to SW1) -> VISIBLE (creator owns)
            Tickler creatorOwned = createTickler(1001, "caisi-scope-6701 creator-owned", Tickler.STATUS.A);
            creatorOwned.setProgramId(10);
            creatorOwned.setCreator("NURSE1");
            creatorOwned.setTaskAssignedTo("SW1");

            // 4. Program 10 assigned to SW1 created by SW1 (unshared role) -> HIDDEN
            Tickler unsharedRole = createTickler(1001, "caisi-scope-6701 unshared-sw", Tickler.STATUS.A);
            unsharedRole.setProgramId(10);
            unsharedRole.setCreator("SW1");
            unsharedRole.setTaskAssignedTo("SW1");

            // 5. Program 30 in another facility assigned to NURSE1 -> HIDDEN
            Tickler otherFacility = createTickler(1001, "caisi-scope-6701 other-facility", Tickler.STATUS.A);
            otherFacility.setProgramId(30);
            otherFacility.setCreator("NURSE1");
            otherFacility.setTaskAssignedTo("NURSE1");

            entityManager.flush();

            var scope = new CustomFilter.ProgramAccessScope(
                    "NURSE1",
                    Map.of(10, Set.of("NURSE1", "DOC1")),
                    true,
                    false);

            CustomFilter filter = new CustomFilter();
            filter.setStartDate(null);
            filter.setEndDate(null);
            filter.setStatus("A");
            filter.setSearchTerm("caisi-scope-6701");
            CustomFilter scoped = filter.copyWithProgramAccessScope(scope);

            // Exact SQL totals & paginated DTOs match the 3 authorized rows
            assertThat(ticklerDao.getNumFilteredTicklerDTOs(scoped)).isEqualTo(3);
            var dtoPage1 = ticklerDao.getTicklerDTOs(scoped, 0, 2);
            var dtoPage2 = ticklerDao.getTicklerDTOs(scoped, 2, 2);
            assertThat(dtoPage1).hasSize(2);
            assertThat(dtoPage2).hasSize(1);
            List<String> allDtoMessages = new ArrayList<>();
            dtoPage1.forEach(d -> allDtoMessages.add(d.getMessage()));
            dtoPage2.forEach(d -> allDtoMessages.add(d.getMessage()));
            assertThat(allDtoMessages).containsExactlyInAnyOrder(
                    "caisi-scope-6701 legacy-null",
                    "caisi-scope-6701 shared-doc",
                    "caisi-scope-6701 creator-owned");

            // Criteria-based getTicklers() and getNumTicklers() return the exact same authorized set
            CustomFilter exactMsgFilter = new CustomFilter();
            exactMsgFilter.setStartDate(null);
            exactMsgFilter.setEndDate(null);
            exactMsgFilter.setStatus("A");
            exactMsgFilter.setMessage("caisi-scope-6701 other-facility");
            assertThat(ticklerDao.getTicklers(exactMsgFilter.copyWithProgramAccessScope(scope), 0, 10)).isEmpty();
            assertThat(ticklerDao.getNumTicklers(exactMsgFilter.copyWithProgramAccessScope(scope))).isZero();

            exactMsgFilter.setMessage("caisi-scope-6701 shared-doc");
            assertThat(ticklerDao.getTicklers(exactMsgFilter.copyWithProgramAccessScope(scope), 0, 10)).hasSize(1);
            assertThat(ticklerDao.getNumTicklers(exactMsgFilter.copyWithProgramAccessScope(scope))).isEqualTo(1);

            // Empty scope (unauthorized explicit programId) returns empty and zero immediately
            var emptyScope = new CustomFilter.ProgramAccessScope("NURSE1", Map.of(), false, true);
            assertThat(ticklerDao.getTicklerDTOs(filter.copyWithProgramAccessScope(emptyScope), 0, 10)).isEmpty();
            assertThat(ticklerDao.getTicklers(filter.copyWithProgramAccessScope(emptyScope), 0, 10)).isEmpty();
            assertThat(ticklerDao.getNumTicklers(filter.copyWithProgramAccessScope(emptyScope))).isZero();
        }
    }
}
