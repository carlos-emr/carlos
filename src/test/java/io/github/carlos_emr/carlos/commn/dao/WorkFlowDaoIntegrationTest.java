/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for {@link WorkFlowDao}.
 *
 * <p>Migrated from legacy {@code WorkFlowDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see WorkFlowDao
 */
@DisplayName("WorkFlow Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("admin")
@Transactional
public class WorkFlowDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private WorkFlowDao dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist workflow with generated ID")
        void shouldPersistWorkFlow_whenValidDataProvided() throws Exception {
            WorkFlow entity = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(entity);
            dao.persist(entity);

            assertThat(entity.getId()).isPositive();
        }
    }

    @Nested
    @DisplayName("Locked reads")
    class LockedReads {

        @Test
        @Tag("read")
        @DisplayName("should give the stored state, and not the one that this transaction read before")
        void shouldLockTheStoredWorkFlow_withItsPresentState() throws Exception {
            WorkFlow entity = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(entity);
            entity.setCurrentState("1");
            dao.persist(entity);
            entityManager.flush();
            entityManager.clear();
            // The write of a new row already holds a higher lock, so the lock is asked for on a row that was only read.
            assertThat(dao.find(entity.getId()).getCurrentState()).isEqualTo("1");
            entityManager.createNativeQuery("UPDATE workflow SET current_state = 'C' WHERE ID = ?1").setParameter(1, entity.getId()).executeUpdate();

            WorkFlow locked = dao.findForUpdate(entity.getId());

            assertThat(locked.getCurrentState()).isEqualTo("C");
            assertThat(entityManager.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        }

        @Test
        @Tag("read")
        @DisplayName("should give nothing for a workflow that does not exist")
        void shouldGiveNothing_forAnUnknownWorkFlow() {
            assertThat(dao.findForUpdate(987654321)).isNull();
        }

        @Test
        @Tag("read")
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        @DisplayName("should refuse a locked read without a transaction, because the lock would end with the read itself")
        void shouldRefuseTheLock_withoutATransactionOfTheCaller() {
            assertThatThrownBy(() -> dao.findForUpdate(987654321)).isInstanceOf(IllegalTransactionStateException.class);
            assertThatThrownBy(() -> dao.findFreshForUpdate(987654321)).isInstanceOf(IllegalTransactionStateException.class);
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("query")
        @DisplayName("should find workflows by workflow type")
        void shouldFindWorkFlows_byWorkflowType() throws Exception {
            String workflowType1 = "alpha";
            String workflowType2 = "bravo";

            WorkFlow workFlow1 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow1);
            workFlow1.setWorkflowType(workflowType1);
            dao.persist(workFlow1);

            WorkFlow workFlow2 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow2);
            workFlow2.setWorkflowType(workflowType2);
            dao.persist(workFlow2);

            WorkFlow workFlow3 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow3);
            workFlow3.setWorkflowType(workflowType1);
            dao.persist(workFlow3);

            List<WorkFlow> expectedResult = Arrays.asList(workFlow1, workFlow3);
            List<WorkFlow> result = dao.findByWorkflowType(workflowType1);

            assertThat(result).hasSize(expectedResult.size());
            for (int i = 0; i < expectedResult.size(); i++) {
                assertThat(result.get(i)).isEqualTo(expectedResult.get(i));
            }
        }

        @Test
        @Tag("query")
        @DisplayName("should find active workflows by workflow type excluding completed state")
        void shouldFindActiveWorkFlows_byWorkflowType() throws Exception {
            String workflowType1 = "alpha";
            String workflowType2 = "bravo";
            String currentState1 = "C";
            String currentState2 = "B";

            WorkFlow workFlow1 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow1);
            workFlow1.setWorkflowType(workflowType1);
            workFlow1.setCurrentState(currentState2);
            dao.persist(workFlow1);

            WorkFlow workFlow2 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow2);
            workFlow2.setWorkflowType(workflowType2);
            workFlow2.setCurrentState(currentState1);
            dao.persist(workFlow2);

            WorkFlow workFlow3 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow3);
            workFlow3.setWorkflowType(workflowType1);
            workFlow3.setCurrentState(currentState2);
            dao.persist(workFlow3);

            WorkFlow workFlow4 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow4);
            workFlow4.setWorkflowType(workflowType1);
            workFlow4.setCurrentState(currentState1);
            dao.persist(workFlow4);

            List<WorkFlow> expectedResult = Arrays.asList(workFlow1, workFlow3);
            List<WorkFlow> result = dao.findActiveByWorkflowType(workflowType1);

            assertThat(result).hasSize(expectedResult.size());
            for (int i = 0; i < expectedResult.size(); i++) {
                assertThat(result.get(i)).isEqualTo(expectedResult.get(i));
            }
        }

        @Test
        @Tag("query")
        @DisplayName("should find active workflows by workflow type and demographic number")
        void shouldFindActiveWorkFlows_byWorkflowTypeAndDemographicNo() throws Exception {
            String workflowType1 = "alpha";
            String workflowType2 = "bravo";
            String currentState1 = "C";
            String currentState2 = "B";
            String demographicNo1 = "100";
            String demographicNo2 = "200";

            WorkFlow workFlow1 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow1);
            workFlow1.setWorkflowType(workflowType1);
            workFlow1.setCurrentState(currentState2);
            workFlow1.setDemographicNo(demographicNo1);
            dao.persist(workFlow1);

            WorkFlow workFlow2 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow2);
            workFlow2.setWorkflowType(workflowType2);
            workFlow2.setCurrentState(currentState1);
            workFlow2.setDemographicNo(demographicNo2);
            dao.persist(workFlow2);

            WorkFlow workFlow3 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow3);
            workFlow3.setWorkflowType(workflowType1);
            workFlow3.setCurrentState(currentState2);
            workFlow3.setDemographicNo(demographicNo1);
            dao.persist(workFlow3);

            WorkFlow workFlow4 = new WorkFlow();
            EntityDataGenerator.generateTestDataForModelClass(workFlow4);
            workFlow4.setWorkflowType(workflowType1);
            workFlow4.setCurrentState(currentState1);
            workFlow4.setDemographicNo(demographicNo1);
            dao.persist(workFlow4);

            List<WorkFlow> expectedResult = Arrays.asList(workFlow1, workFlow3);
            List<WorkFlow> result = dao.findActiveByWorkflowTypeAndDemographicNo(workflowType1, demographicNo1);

            assertThat(result).hasSize(expectedResult.size());
            for (int i = 0; i < expectedResult.size(); i++) {
                assertThat(result.get(i)).isEqualTo(expectedResult.get(i));
            }
        }

        @Test
        @Tag("query")
        @DisplayName("should find a workflow without a state among the open ones")
        void shouldFindOpenWorkFlows_withoutAState() {
            var open = new ArrayList<WorkFlow>();
            for (var state : Arrays.asList("B", null, "", "C")) {
                var workflow = new WorkFlow();
                workflow.setWorkflowType("alpha");
                workflow.setCurrentState(state);
                workflow.setDemographicNo("100");
                dao.persist(workflow);
                if (!"C".equals(state)) open.add(workflow);
            }

            assertThat(dao.findOpen("alpha", "100")).containsExactlyInAnyOrderElementsOf(open);
            assertThat(dao.findOpen("alpha", "200")).isEmpty();
            assertThat(dao.findOpen("bravo", "100")).isEmpty();
        }
    }
}
