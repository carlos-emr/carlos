/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.engine.operation.BilledServiceLoader.Billed;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Billing operations")
class BillingOperationsTest {
    private final OperationFixture fixture = new OperationFixture();

    @Nested
    @DisplayName("Earlier claims")
    class Earlier {
        private final WcbDao claims = mock(WcbDao.class);

        private static Wcb claim(int id, String number, String employer, String city, LocalDate injury) {
            var claim = new Wcb();
            ReflectionTestUtils.setField(claim, "id", id);
            claim.setWcbNo(number);
            claim.setEmpName(employer);
            claim.setOpCity(city);
            claim.setSide("L");
            claim.setDoi(Row.stored(injury));
            return claim;
        }

        @Test
        void shouldGiveEachDifferentEntry_onceInTheirOrder() throws Exception {
            var injured = LocalDate.of(2025, 5, 1);
            when(claims.findByDemographic(OperationFixture.PATIENT)).thenReturn(List.of(claim(3, "222", "FAKE Mill", "Fakeville", injured), claim(1, "111", "FAKE Mill", "Fakeville", injured),
                    claim(2, "111", "FAKE Mill", "Fakeville", injured), claim(4, " ", "FAKE Yard", null, null), claim(5, "333", "", "Fakeville", null)));

            var employers = new BillingEmployersOperation(fixture.security, claims).execute(fixture.reading(), Map.of()).rows();
            var numbers = new BillingClaimsOperation(fixture.security, claims).execute(fixture.reading(), Map.of()).rows();

            assertThat(employers).containsExactly(Map.of("name", "FAKE Mill", "city", "Fakeville"), Map.of("name", "FAKE Yard"));
            assertThat(numbers).containsExactly(
                    Map.of("number", "111", "side", "L", "injuryDate", injured, "employer", "FAKE Mill", "employerCity", "Fakeville"),
                    Map.of("number", "222", "side", "L", "injuryDate", injured, "employer", "FAKE Mill", "employerCity", "Fakeville"),
                    Map.of("number", "333", "side", "L", "employerCity", "Fakeville"));
        }

        @Test
        void shouldGiveNothing_withoutBillingPrivilege() throws Exception {
            fixture.deny("_billing", "r");
            assertThat(new BillingClaimsOperation(fixture.security, claims).execute(fixture.reading(), Map.of()).state()).isEqualTo(OperationResult.State.DENIED);
            verifyNoInteractions(claims);
        }
    }

    @Nested
    @DisplayName("Billed services")
    class Services {
        private final BilledServiceLoader loader = mock(BilledServiceLoader.class);
        private final FormOperation services = new BillingServicesOperation(fixture.security, loader);

        @Test
        void shouldGiveNewestFirst_andUndatedLast() throws Exception {
            when(loader.read(OperationFixture.PATIENT, List.of("FAKE1", "FAKE2"))).thenReturn(List.of(new Billed("FAKE1", null), new Billed("FAKE1", LocalDate.of(2024, 11, 2)),
                    new Billed("FAKE2", LocalDate.of(2025, 11, 2)), new Billed("FAKE1", LocalDate.of(2025, 11, 2))));
            Map<String, Object> codes = Map.of("codes", List.of("FAKE1", "FAKE2"));

            assertThat(services.execute(fixture.reading(), codes).rows()).containsExactly(Map.of("code", "FAKE1", "date", LocalDate.of(2025, 11, 2)),
                    Map.of("code", "FAKE2", "date", LocalDate.of(2025, 11, 2)), Map.of("code", "FAKE1", "date", LocalDate.of(2024, 11, 2)), Map.of("code", "FAKE1"));

            var limited = new HashMap<>(codes);
            limited.put("limit", BigDecimal.ONE);
            assertThat(services.execute(fixture.reading(), limited).rows()).containsExactly(Map.of("code", "FAKE1", "date", LocalDate.of(2025, 11, 2)));

            var recent = new HashMap<>(codes);
            recent.put("since", LocalDate.of(2025, 11, 2));
            assertThat(services.execute(fixture.reading(), recent).rows()).hasSize(2);
        }
    }

    @Nested
    @DisplayName("Claim report")
    class Report {
        private final DemographicManager patients = mock(DemographicManager.class);
        private final ProviderDao providers = mock(ProviderDao.class);
        private final BillingBCDao codes = mock(BillingBCDao.class);
        private final BillingmasterDAO billing = mock(BillingmasterDAO.class);
        private final FormOperation report = new ClaimReportOperation(fixture.security, patients, providers, codes, billing);
        private final Demographic chart = new Demographic();
        private final Map<String, Object> input = new HashMap<>();

        @BeforeEach
        void validReport() {
            chart.setYearOfBirth("1980");
            chart.setMonthOfBirth("02");
            chart.setDateOfBirth("9");
            chart.setSex("F");
            when(patients.getDemographic(fixture.user, Integer.valueOf(OperationFixture.PATIENT))).thenReturn(chart);
            var provider = OperationFixture.provider("205", "FAKE-Other", "Doc", "54321");
            provider.setBillingNo("98765");
            when(providers.getProvider("205")).thenReturn(provider);
            when(codes.findInjuryLocations()).thenReturn(List.of(new Object[] {"N", "Not applicable"}, new Object[] {"L", "Left"}));
            when(billing.appendReport(any())).thenReturn(31);
            input.putAll(Map.of("kind", "workSafeBc", "provider", "205", "serviceDate", LocalDate.of(2026, 3, 1), "injuryDate", LocalDate.of(2026, 2, 27)));
            Map.of("w_reporttype", "F", "w_rphysician", "Y", "w_duration", "2", "w_work", "N", "w_capability", "Y", "w_estimate", "0", "w_rehab", "N",
                    "w_wcbadvisor", "N", "w_tofollow", "Y", "w_side", "L").forEach((name, value) -> input.put("field." + name, value));
        }

        private WCB saved() throws Exception {
            try (var audit = mockStatic(LogAction.class)) {
                assertThat(fixture.write(report, input).rows()).containsExactly(Map.of("id", "31"));
                audit.verify(() -> LogAction.addLogStrict(any(), any(), any(), any(), any(), any(), any()), times(1));
            }
            var saved = ArgumentCaptor.forClass(WCB.class);
            verify(billing).appendReport(saved.capture());
            return saved.getValue();
        }

        @Test
        void shouldTakeIdentity_fromTheChartAndThePractitioner() throws Exception {
            input.put("needed", true);
            input.put("returnDate", LocalDate.of(2026, 3, 20));
            input.put("field.w_problem", "FAKE fall\r\nfrom a ladder");
            input.put("field.w_wcbno", "0012345");

            var saved = saved();

            assertThat(saved).returns(OperationFixture.PATIENT, WCB::getDemographic_no).returns(OperationFixture.USER, WCB::getProvider_no).returns("W", WCB::getStatus)
                    .returns("F", WCB::getW_gender).returns("54321", WCB::getW_pracno).returns("98765", WCB::getW_payeeno).returns(2, WCB::getW_duration)
                    .returns("FAKE fall\nfrom a ladder", WCB::getW_problem).returns("0012345", WCB::getW_wcbno).returns("", WCB::getW_city)
                    .returns(null, WCB::getW_rehabtype).returns(1, WCB::getFormNeeded).returns(null, WCB::getW_estimatedate);
            assertThat(Row.day(saved.getW_dob())).isEqualTo("1980-02-09");
            assertThat(Row.day(saved.getW_doi())).isEqualTo("2026-02-27");
            assertThat(Row.day(saved.getW_workdate())).isEqualTo("2026-03-20");
        }

        @Test
        void shouldAcceptIdentityOfTheForm_onlyWhenItIsCurrent() throws Exception {
            input.putAll(Map.of("field.w_dob", "1980-02-09", "field.w_gender", "F", "field.w_pracno", "54321"));
            saved();
            input.put("field.w_gender", "M");
            assertRefused(() -> fixture.write(report, input), "claimChanged");
        }

        @ParameterizedTest
        @CsvSource({"w_reporttype, X", "w_duration, 12", "w_work, ''", "w_side, R", "w_wcbno, 12a", "w_mname, AB", "w_icd9, 123456", "w_diagnosis, entorse légère"})
        void shouldRefuseField_thatTheInsurerDoesNotAccept(String name, String value) {
            input.put("field." + name, value);
            assertThatThrownBy(() -> fixture.write(report, input))
                    .isInstanceOfSatisfying(OperationFailure.class, failure -> assertThat(failure).returns("field." + name, OperationFailure::input).returns(OperationResult.Remark.of("claimAnswer"), OperationFailure::reason));
            verify(billing, never()).appendReport(any());
        }

        @Test
        void shouldRefuseReport_withoutUsableChartOrDates() {
            input.put("injuryDate", LocalDate.of(1899, 12, 31));
            assertThatThrownBy(() -> fixture.write(report, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("injuryDate");
            input.remove("injuryDate");
            assertThatThrownBy(() -> fixture.write(report, input)).isInstanceOf(OperationFailure.class);
            input.put("injuryDate", LocalDate.of(2026, 2, 27));
            chart.setDateOfBirth("");
            assertRefused(() -> fixture.write(report, input), "claimBirthDate");
            input.put("provider", "999");
            assertRefused(() -> fixture.write(report, input), "claimPractitioner");
            verify(billing, never()).appendReport(any());
        }

        @Test
        void shouldRefuseWrite_withoutPrivilegeOrSave() {
            assertThatThrownBy(() -> report.execute(fixture.saved(), input)).isInstanceOf(IllegalStateException.class);
            input.put("field.w_unknown", "x");
            assertThatThrownBy(() -> fixture.write(report, input)).isInstanceOf(IllegalArgumentException.class);
            input.remove("field.w_unknown");
            fixture.deny("_demographic", "r");
            assertThatThrownBy(() -> fixture.write(report, input)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            fixture.deny("_billing", "w");
            assertThatThrownBy(() -> fixture.write(report, input)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            verifyNoInteractions(billing);
        }

        @Test
        void shouldHandleNullWhitespaceAndOutOfRangeBirthDate_whenCreatingClaimReport() throws Exception {
            chart.setYearOfBirth(" 1980 ");
            chart.setMonthOfBirth(" 02 ");
            chart.setDateOfBirth(" 9 ");
            assertThat(Row.day(saved().getW_dob())).isEqualTo("1980-02-09");

            chart.setYearOfBirth(null);
            assertRefused(() -> fixture.write(report, input), "claimBirthDate");

            chart.setYearOfBirth("1899");
            assertRefused(() -> fixture.write(report, input), "claimBirthDate");
        }
    }
}
