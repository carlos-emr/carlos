/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import java.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;


@Tag("unit")
class RxInactiveDateUnitTest extends CarlosWebTestBase {
    private final RxDrugRef drugref = mock(RxDrugRef.class);

    private void ask() throws Exception {
        try (var pages = PageServletFixture.with(mockSecurityInfoManager, RxSearchDrugController.class,
                () -> new RxSearchDrugController(mockSecurityInfoManager));
             var _ = mockConstruction(RxDrugRef.class, withSettings().defaultAnswer(delegatesTo(drugref)))) {
            var request = pages.signedIn("POST", "/carlosrx/searchDrugInactiveDate");
            request.setParameter("din", "02245547");
            mockResponse = pages.send(request);
        }
    }

    @BeforeEach
    void allowReading() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
    }

    private JsonNode result() throws Exception {
        return new ObjectMapper().readTree(mockResponse.getContentAsString());
    }

    @Test void shouldReturnCalendarDate_whenProductIsInactive() throws Exception {
        Vector<Object> dates = new Vector<>();
        dates.add(java.sql.Date.valueOf("2018-07-24"));
        when(drugref.getInactiveDate("02245547")).thenReturn(dates);
        ask();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(result().get("checked").asBoolean()).isTrue();
        assertThat(result().get("inactiveDate").asText()).isEqualTo("2018-07-24");
        assertThat(dates).hasSize(1);
    }

    @Test void shouldReportCheckedWithoutDate_whenLookupSucceedsWithNoRows() throws Exception {
        when(drugref.getInactiveDate("02245547")).thenReturn(new Vector<>());
        ask();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(result().get("checked").asBoolean()).isTrue();
        assertThat(result().get("inactiveDate").isNull()).isTrue();
    }

    @Test void shouldReturn503WithoutSensitiveDetails_whenRemoteLookupFails() throws Exception {
        when(drugref.getInactiveDate("02245547")).thenThrow(new Exception("sensitive remote detail"));
        ask();
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(result().get("checked").asBoolean()).isFalse();
        assertThat(mockResponse.getContentAsString()).doesNotContain("sensitive remote detail", "inactiveDate");
    }

    @Test void shouldReportUnknownStatus_whenRemoteResultMalformed() throws Exception {
        Vector<Object> dates = new Vector<>();
        dates.add("unexpected value");
        when(drugref.getInactiveDate("02245547")).thenReturn(dates);
        ask();
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(result().get("checked").asBoolean()).isFalse();
    }

    @Test void shouldReturnForbiddenWithoutDrugrefCall_whenReadDenied() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        ask();
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verifyNoInteractions(drugref);
    }
}
