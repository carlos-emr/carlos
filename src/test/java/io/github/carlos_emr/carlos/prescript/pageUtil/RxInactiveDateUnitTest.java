/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import java.util.Vector;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class RxInactiveDateUnitTest extends CarlosWebTestBase {
    private RxDrugRef drugref;

    private RxSearchDrugController action() {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        mockRequest.setParameter("method", "inactiveDate");
        mockRequest.setParameter("din", "02245547");
        mockRequest.setParameter("id", "rx-row");
        RxSearchDrugController action = newController(RxSearchDrugController.class);
        drugref = mock(RxDrugRef.class);
        ReflectionTestUtils.setField(action, "drugref", drugref);
        return action;
    }

    private JsonNode result() throws Exception {
        return new ObjectMapper().readTree(mockResponse.getContentAsString());
    }

    @Test void shouldReturnCalendarDate_whenProductIsInactive() throws Exception {
        RxSearchDrugController action = action();
        Vector<Object> dates = new Vector<>();
        dates.add(java.sql.Date.valueOf("2018-07-24"));
        when(drugref.getInactiveDate("02245547")).thenReturn(dates);
        assertThat(action.execute(mockRequest, mockResponse, new RxSearchDrugForm())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(result().get("checked").asBoolean()).isTrue();
        assertThat(result().get("inactiveDate").asText()).isEqualTo("2018-07-24");
        assertThat(dates).hasSize(1);
    }

    @Test void shouldReportCheckedWithoutDate_whenLookupSucceedsWithNoRows() throws Exception {
        RxSearchDrugController action = action();
        String rowId = "</script><script>alert(1)</script>\n\"";
        mockRequest.setParameter("id", rowId);
        when(drugref.getInactiveDate("02245547")).thenReturn(new Vector<>());
        assertThat(action.execute(mockRequest, mockResponse, new RxSearchDrugForm())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getContentType()).isEqualTo("application/json");
        assertThat(result().get("checked").asBoolean()).isTrue();
        assertThat(result().get("inactiveDate").isNull()).isTrue();
        assertThat(result().get("results").get(0).asText()).isEqualTo(rowId);
    }

    @Test void shouldReturn503WithoutSensitiveDetails_whenRemoteLookupFails() throws Exception {
        RxSearchDrugController action = action();
        when(drugref.getInactiveDate("02245547")).thenThrow(new Exception("sensitive remote detail"));
        action.execute(mockRequest, mockResponse, new RxSearchDrugForm());
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(result().get("checked").asBoolean()).isFalse();
        assertThat(mockResponse.getContentAsString()).doesNotContain("sensitive remote detail", "inactiveDate");
    }

    @Test void shouldReportUnknownStatus_whenRemoteResultMalformed() throws Exception {
        RxSearchDrugController action = action();
        Vector<Object> dates = new Vector<>();
        dates.add("unexpected value");
        when(drugref.getInactiveDate("02245547")).thenReturn(dates);
        action.execute(mockRequest, mockResponse, new RxSearchDrugForm());
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(result().get("checked").asBoolean()).isFalse();
    }

    @Test void shouldReturnForbiddenWithoutDrugrefCall_whenReadDenied() throws Exception {
        RxSearchDrugController action = action();
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        assertThat(action.execute(mockRequest, mockResponse, new RxSearchDrugForm())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(mockResponse.getErrorMessage()).isEqualTo("missing required sec object (_rx)");
        verifyNoInteractions(drugref);
    }
}
