// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.workflow;

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class WorkFlowStateUnitTest extends CarlosUnitTestBase {
    private WorkFlowDao dao;
    private WorkFlowState state;
    @BeforeEach void setUp() {
        dao = createAndRegisterMock(WorkFlowDao.class);
        state = new WorkFlowState();
    }
    private WorkFlow fixture(Date completion) {
        WorkFlow flow = new WorkFlow();
        flow.setId(77); flow.setWorkflowType("RH"); flow.setProviderNo("999998");
        flow.setDemographicNo("770001"); flow.setCurrentState("2");
        flow.setCreateDateTime(new Date(1000)); flow.setCompletionDate(completion);
        return flow;
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void shouldMapAllListFields_withOptionalCompletionDate(boolean complete) {
        WorkFlow flow = fixture(complete ? new Date(2000) : null);
        when(dao.findByWorkflowType("RH")).thenReturn(List.of(flow));
        when(dao.findActiveByWorkflowType("RH")).thenReturn(List.of(flow));
        when(dao.findActiveByWorkflowTypeAndDemographicNo("RH", "770001")).thenReturn(List.of(flow));
        for (List<?> list : List.of(state.getWorkFlowList("RH"), state.getActiveWorkFlowList("RH"),
                state.getActiveWorkFlowList("RH", "770001"))) {
            assertThat(list).hasSize(1);
            Map<?, ?> row = (Map<?, ?>) list.get(0);
            assertThat(row.get("ID")).isEqualTo("77");
            assertThat(row.get("workflow_type")).isEqualTo("RH");
            assertThat(row.get("demographic_no")).isEqualTo("770001");
            assertThat(row.get("current_state")).isEqualTo("2");
            assertThat(row.get("create_date_time")).isEqualTo(flow.getCreateDateTime());
            assertThat(row.containsKey("completion_date")).isEqualTo(complete);
            assertThat(row.get("completion_date")).isEqualTo(flow.getCompletionDate());
        }
        verify(dao).findActiveByWorkflowTypeAndDemographicNo("RH", "770001");
    }
}
