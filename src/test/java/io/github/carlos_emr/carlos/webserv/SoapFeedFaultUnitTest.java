/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.xml.soap.MessageFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Exercise the shared feed pagination through a published SOAP operation. */
@Tag("unit")
class SoapFeedFaultUnitTest {
    private final AllergyDao dao = mock(AllergyDao.class);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "-1 | Max results cannot be negative",
            "5001 | Requested too large of a result list size : 5001"
    })
    void shouldExplainInvalidFeedLimits(int limit, String reason) throws Exception {
        assertFault(limit, reason);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldExplainWhyTheFirstTimestampCannotFitOnAPage() throws Exception {
        int maximum = AbstractDao.MAX_LIST_RETURN_SIZE;
        var rows = IntStream.rangeClosed(1, maximum + 1).mapToObj(id -> {
            var allergy = new Allergy();
            allergy.setId(id);
            allergy.setDemographicNo(123);
            allergy.setLastUpdateDate(new Date(1000));
            return allergy;
        }).toList();
        when(dao.findByUpdateDateAndId(any(), anyInt(), anyInt())).thenAnswer(call -> {
            int afterId = call.getArgument(1);
            int batch = call.getArgument(2);
            return rows.subList(afterId, Math.min(rows.size(), afterId + batch));
        });
        assertFault(maximum, "SOAP sync timestamp group exceeds the maximum page size");
    }

    @Test
    void shouldKeepUnrelatedPagingFailuresPrivate() throws Exception {
        when(dao.findByUpdateDateAndId(any(), anyInt(), anyInt()))
                .thenThrow(new IllegalArgumentException("private query detail"))
                .thenThrow(new IllegalStateException("private database detail"));
        assertFault(1, "SOAP service failed");
        assertFault(1, "SOAP service failed");
    }

    private void assertFault(int limit, String reason) throws Exception {
        var caller = new LoggedInInfo();
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(caller, "_allergy", "r", null)).thenReturn(true);
        when(policy.hasPrivilegeReadOnlyOrThrow(caller, "_allergy", "r", "123")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 123)).thenReturn(true);
        var manager = new AllergyManagerImpl();
        ReflectionTestUtils.setField(manager, "allergyDao", dao);
        var service = new AllergyWs();
        ReflectionTestUtils.setField(service, "allergyManager", manager);
        ReflectionTestUtils.setField(service, "securityInfoManager", policy);
        var endpoint = new SoapEndpoint("AllergyService", AllergyWs.class, service, null);
        var request = new MockHttpServletRequest("POST", "/ws/AllergyService");
        LoggedInInfo.setLoggedInInfoIntoRequest(request, caller);
        request.setContentType("text/xml");
        request.setContent("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ws="http://ws.oscarehr.org/">
                  <s:Body><ws:getAllergiesUpdatedAfterDate>
                    <arg0>1970-01-01T00:00:00Z</arg0><arg1>%d</arg1>
                  </ws:getAllergiesUpdatedAfterDate></s:Body>
                </s:Envelope>""".formatted(limit).getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        assertThat(response.getStatus()).isEqualTo(500);
        var reply = MessageFactory.newInstance().createMessage(null,
                new ByteArrayInputStream(response.getContentAsByteArray()));
        var fault = reply.getSOAPBody().getFault();
        assertThat(fault.getFaultCodeAsQName()).isEqualTo(SoapServlet.faultCode("Server"));
        assertThat(fault.getFaultString()).isEqualTo(reason);
        assertThat(fault.hasDetail()).isFalse();
    }
}
