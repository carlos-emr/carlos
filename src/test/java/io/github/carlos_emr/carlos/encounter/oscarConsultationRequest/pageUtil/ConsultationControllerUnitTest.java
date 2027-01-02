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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationMrpOptionDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The addresses of {@link ConsultationController}: the list with its Consultant and Provider (MRP) filters
 * (issue #3976), one request and the packet for printing.
 *
 * @since 2026-09-30
 */
@DisplayName("ConsultationController")
@Tag("unit")
@Tag("consultation")
class ConsultationControllerUnitTest extends CarlosUnitTestBase {

    private static final String LIST_PAGE = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ViewConsultationRequests.jsp";
    private static final String PRINT = "/encounter/oscarConsultationRequest/printPdf2";
    private static final ConsultationMrpOptionDto MRP_IN_SCOPE = new ConsultationMrpOptionDto("101", "Lovelace", "Ada");
    private static final ConsultationMrpOptionDto MRP_OUT_OF_SCOPE = new ConsultationMrpOptionDto("202", "Hopper", "Grace");

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ConsultationRequestDao consultationRequestDao = mock(ConsultationRequestDao.class);
    private final ProfessionalSpecialistDao professionalSpecialistDao = mock(ProfessionalSpecialistDao.class);
    private final ConsultationListProviderScopeResolver scopeResolver = mock(ConsultationListProviderScopeResolver.class);
    private final ConsultationPacketAssemblerService packets = mock(ConsultationPacketAssemblerService.class);
    private final CarlosConsultationListViewModelAssembler consultationList =
            mock(CarlosConsultationListViewModelAssembler.class);
    private final CarlosConsultationFormRequestViewModelAssembler formAssembler =
            mock(CarlosConsultationFormRequestViewModelAssembler.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(consultationRequestDao.findDistinctConsultMrps()).thenReturn(List.of(MRP_IN_SCOPE, MRP_OUT_OF_SCOPE));
        when(scopeResolver.resolveAllowedProviderNos(any())).thenReturn(Optional.empty());
        pages = PageServletFixture.with(rights, ConsultationController.class, () -> new ConsultationController(
                new ConsultationListFilterResolver(consultationRequestDao, professionalSpecialistDao, scopeResolver),
                packets, consultationList, formAssembler));
        request = pages.signedIn("GET", "/encounter/ViewConsultation");
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String... parameters) throws Exception {
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"/encounter/ViewConsultation,r", "/encounter/IncomingConsultation,w", "/encounter/ViewRequest,r", PRINT + ",r"})
    @DisplayName("should answer 403 and look nothing up without the right that the address needs")
    void shouldLookNothingUp_whenConPrivilegeMissing(String address, String needed) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_con"), eq(needed), isNull())).thenReturn(false);
        request = pages.signedIn("GET", address);

        assertThat(send("consultantId", "5", "filterProviderNo", "101").getStatus()).isEqualTo(403);

        verifyNoInteractions(consultationRequestDao, professionalSpecialistDao, scopeResolver, packets,
                consultationList, formAssembler);
    }

    @Test
    @DisplayName("should publish the consultant id and label when the specialist exists")
    void shouldPublishConsultant_whenSpecialistExists() throws Exception {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setLastName("Smith");
        specialist.setFirstName("Brian");
        when(professionalSpecialistDao.find(Integer.valueOf(5))).thenReturn(specialist);

        assertThat(send("consultantId", " 5 ").getForwardedUrl()).isEqualTo(LIST_PAGE);

        assertThat(request.getAttribute("consultListConsultantId")).isEqualTo(5);
        assertThat(request.getAttribute("consultListConsultantLabel")).isEqualTo("Smith, Brian");
    }

    @Test
    @DisplayName("should ignore a consultant id that names no specialist")
    void shouldIgnoreConsultant_whenSpecialistUnknown() throws Exception {
        when(professionalSpecialistDao.find(Integer.valueOf(9999))).thenReturn(null);

        send("consultantId", "9999");

        assertThat(request.getAttribute("consultListConsultantId")).isNull();
        assertThat(request.getAttribute("consultListConsultantLabel")).isNull();
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"", "  ", "abc", "-3", "0", "1 OR 1=1", "99999999999"})
    @DisplayName("should ignore a malformed consultant id without looking it up")
    void shouldIgnoreConsultant_whenIdMalformed(String consultantId) throws Exception {
        assertThat(send("consultantId", consultantId).getForwardedUrl()).isEqualTo(LIST_PAGE);

        assertThat(request.getAttribute("consultListConsultantId")).isNull();
        verify(professionalSpecialistDao, never()).find(any());
    }

    @Test
    @DisplayName("should apply any provider and list every MRP when no access privacy applies")
    void shouldApplyProviderFilter_whenUnrestricted() throws Exception {
        send("filterProviderNo", "202");

        assertThat(request.getAttribute("consultListFilterProviderNo")).isEqualTo("202");
        assertThat(request.getAttribute("consultListMrpOptions")).isEqualTo(List.of(MRP_IN_SCOPE, MRP_OUT_OF_SCOPE));
    }

    @Test
    @DisplayName("should ignore an out-of-scope provider and hide it from the dropdown under access privacy")
    void shouldIgnoreOutOfScopeProvider_whenAccessPrivacyApplies() throws Exception {
        when(scopeResolver.resolveAllowedProviderNos(any())).thenReturn(Optional.of(Set.of("101")));

        send("filterProviderNo", "202");

        assertThat(request.getAttribute("consultListFilterProviderNo")).isNull();
        assertThat(request.getAttribute("consultListMrpOptions")).isEqualTo(List.of(MRP_IN_SCOPE));
    }

    @Test
    @DisplayName("should apply an in-scope provider under access privacy")
    void shouldApplyInScopeProvider_whenAccessPrivacyApplies() throws Exception {
        when(scopeResolver.resolveAllowedProviderNos(any())).thenReturn(Optional.of(Set.of("101")));

        send("filterProviderNo", "101");

        assertThat(request.getAttribute("consultListFilterProviderNo")).isEqualTo("101");
    }

    @Test
    @DisplayName("should populate the provider dropdown when the list is opened from the schedule banner")
    void shouldPublishMrpOptions_whenOpenedThroughIncomingConsultation() throws Exception {
        when(rights.hasPrivilege(any(), eq("_con"), eq("w"), isNull())).thenReturn(true);
        when(scopeResolver.resolveAllowedProviderNos(any())).thenReturn(Optional.of(Set.of("202")));
        request = pages.signedIn("GET", "/encounter/IncomingConsultation");

        // The link of the banner carries no filter, so none is applied.
        assertThat(send("filterProviderNo", "202", "consultantId", "5").getForwardedUrl()).isEqualTo(LIST_PAGE);

        assertThat(request.getAttribute("consultListMrpOptions")).isEqualTo(List.of(MRP_OUT_OF_SCOPE));
        assertThat(request.getAttribute("consultListFilterProviderNo")).isNull();
        assertThat(request.getAttribute("consultListConsultantId")).isNull();
        assertThat(request.getAttribute("includeCompleted")).isNull();
    }

    @Test
    @DisplayName("should ignore a provider that is not the MRP of any patient with consults")
    void shouldIgnoreProvider_whenNotAmongDropdownOptions() throws Exception {
        send("filterProviderNo", "999999");

        assertThat(request.getAttribute("consultListFilterProviderNo")).isNull();
    }

    @Test
    @DisplayName("should show the list by the filters that were checked, never by what was sent")
    void shouldNotReadTheRawFilters_onThePage() throws Exception {
        assertThat(Files.readString(Path.of("src/main/webapp" + LIST_PAGE)))
                .contains("consultListFilterProviderNo", "consultListConsultantId")
                .doesNotContain("getParameter(\"filterProviderNo\")", "getParameter(\"consultantId\")", "param.consultantId")
                .doesNotContainIgnoringCase("consultationListForm");
    }

    @Test
    @DisplayName("should leave the provider filter unset when none was submitted")
    void shouldLeaveProviderUnset_whenNotSubmitted() throws Exception {
        send();

        assertThat(request.getAttribute("consultListFilterProviderNo")).isNull();
        assertThat(request.getAttribute("consultListConsultantId")).isNull();
        assertThat(request.getAttribute("consultListMrpOptions")).isEqualTo(List.of(MRP_IN_SCOPE, MRP_OUT_OF_SCOPE));
    }

    /** The list opens without the unreadable date, and says so. What was typed can be anything, so the log has none of it. */
    @ParameterizedTest
    @CsvSource({"startDate,endDate", "endDate,startDate"})
    void shouldSayThatADateWasNotUsed_whenItIsNotReadable(String unreadable, String readable) throws Exception {
        try (LogCapture log = LogCapture.forLogger(ConsultationController.class)) {
            assertThat(send(unreadable, "FAKE 604-555-0100", readable, "2026-01-31").getForwardedUrl()).isEqualTo(LIST_PAGE);

            assertThat(request.getAttribute(unreadable)).isNull();
            assertThat(request.getAttribute(readable)).hasToString(new java.text.SimpleDateFormat("yyyy-MM-dd")
                    .parse("2026-01-31").toString());
            assertThat(request.getAttribute("actionErrors")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(1);
            assertThat(log.messages()).noneMatch(message -> message.contains("555-0100"));
        }
    }

    @Test
    void shouldShowTheMessages_onTheListPage() throws Exception {
        assertThat(Files.readString(Path.of("src/main/webapp" + LIST_PAGE))).contains("<carlos:messages value=\"${actionErrors}\"");
    }

    @Test
    void shouldGiveThePageTheNumber_whenOneRequestIsOpened() throws Exception {
        request = pages.signedIn("GET", "/encounter/ViewRequest");

        assertThat(send("requestId", "77").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
        assertThat(request.getAttribute("id")).isEqualTo("77");
    }

    @ParameterizedTest
    @CsvSource(value = {"true,-", "false,/encounter/ViewRequest?error=true"}, nullValues = "-")
    void shouldShowTheRequestWithTheError_whenThePacketCannotBePrinted(boolean sent, String page) throws Exception {
        when(packets.assembleAndStream(any(), any(), any())).thenReturn(sent);
        request = pages.signedIn("GET", PRINT);

        assertThat(send("reqId", "77").getForwardedUrl()).isEqualTo(page);
    }
}
