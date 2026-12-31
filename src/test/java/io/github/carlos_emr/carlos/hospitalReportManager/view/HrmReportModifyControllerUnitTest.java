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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome.AssignedProviderSummary;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The addresses of the changes of a hospital report, and the JSON that {@code hrmActions.js} reads.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Addresses of the changes of a hospital report")
class HrmReportModifyControllerUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final HrmReportMutationService mutations = mock(HrmReportMutationService.class);
    private final PageServletFixture pages = PageServletFixture.with(
            rights, HrmReportModifyController.class, () -> new HrmReportModifyController(mutations));

    @AfterEach
    void closePages() {
        pages.close();
    }

    private static Stream<Arguments> changes() {
        return Stream.of(
                change("SignOff", Map.of("reportId", "77", "signedOff", "1"),
                        service -> service.signOff(any(), aryEq(new String[] {"77"}), aryEq(new String[] {"1"}))),
                change("AssignProvider", Map.of("reportId", "77", "providerNo", "101"),
                        service -> service.assignProvider(any(), eq("77"), eq("101"))),
                change("RemoveProvider", Map.of("providerMappingId", "301"),
                        service -> service.removeProvider(any(), eq("301"))),
                change("DismissUnknownRecipients", Map.of("reportId", "77"),
                        service -> service.dismissUnknownRecipients(any(), eq("77"))),
                change("AssignDemographic", Map.of("reportId", "77", "demographicNo", "4711"),
                        service -> service.assignDemographic(any(), eq("77"), eq("4711"))),
                change("RemoveDemographic", Map.of("reportId", "77"),
                        service -> service.removeDemographic(any(), eq("77"))),
                change("MakeActiveSubClass", Map.of("reportId", "77", "subClassId", "901"),
                        service -> service.makeActiveSubClass(any(), eq("77"), eq("901"))),
                change("MakeIndependent", Map.of("reportId", "77"),
                        service -> service.makeIndependent(any(), eq("77"))),
                change("UpdateCategory", Map.of("reportId", "77", "categoryId", "2"),
                        service -> service.updateCategory(any(), eq("77"), eq("2"))),
                change("SetDescription", Map.of("reportId", "77", "description", "FAKE X-ray"),
                        service -> service.setDescription(any(), eq("77"), eq("FAKE X-ray"), any())),
                change("AddComment", Map.of("reportId", "77", "comment", "FAKE <raw>"),
                        service -> service.addComment(any(), eq("77"), eq("FAKE <raw>"))),
                change("DeleteComment", Map.of("commentId", "501"),
                        service -> service.deleteComment(any(), eq("501"))));
    }

    private static Arguments change(String name, Map<String, String> values,
                                    Function<HrmReportMutationService, HrmReportMutationOutcome> operation) {
        return arguments(name, values, operation);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("changes")
    void shouldMakeTheChange_ofItsAddress(String name, Map<String, String> values,
            Function<HrmReportMutationService, HrmReportMutationOutcome> operation) throws Exception {
        grant(SecurityInfoManager.WRITE);
        when(operation.apply(mutations)).thenReturn(HrmReportMutationOutcome.ok());

        assertAnswer(send(name, values), 200, "{\"success\": true, \"message\": \"Success\"}");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("changes")
    void shouldChangeNothing_forSomebodyWhoMayOnlyRead(String name, Map<String, String> values) throws Exception {
        grant(SecurityInfoManager.READ);

        assertThat(send(name, values).getStatus()).isEqualTo(403);

        verifyNoInteractions(mutations);
    }

    @Test
    void shouldNameTheProviders_whenTheReportWasFiledToAPatient() throws Exception {
        grant(SecurityInfoManager.WRITE);
        when(mutations.assignDemographic(any(), any(), any())).thenReturn(HrmReportMutationOutcome.okDemographicAssigned(
                true, List.of(new AssignedProviderSummary(5, "FAKE Doctor", true, "2026-12-29 10:15:00"))));

        assertAnswer(send("AssignDemographic", Map.of()), 200, """
                {"success": true, "message": "Success", "mrpRouted": true, "providers": [
                 {"id": 5, "name": "FAKE Doctor", "signedOff": true, "signedOffTimestamp": "2026-12-29 10:15:00"}]}""");
    }

    @Test
    void shouldSayWhy_whenTheChangeIsRefused() throws Exception {
        grant(SecurityInfoManager.WRITE);
        when(mutations.signOff(any(), any(), any())).thenReturn(HrmReportMutationOutcome.failSignOff(403, "Access denied"));

        assertAnswer(send("SignOff", Map.of()), 403,
                "{\"success\": false, \"message\": \"Access denied\", \"clearedCount\": 0}");
    }

    private void grant(String level) {
        when(rights.hasPrivilege(any(), eq("_hrm"), eq(level), isNull())).thenReturn(true);
    }

    private MockHttpServletResponse send(String name, Map<String, String> values) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/hospitalReportManager/Modify" + name);
        request.setParameters(values);
        return pages.send(request);
    }

    private static void assertAnswer(MockHttpServletResponse response, int status, String json) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(JSON.readTree(response.getContentAsString())).isEqualTo(JSON.readTree(json));
    }
}
