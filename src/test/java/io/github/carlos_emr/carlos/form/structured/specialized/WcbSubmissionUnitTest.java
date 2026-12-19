/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.specialized;

import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.entities.WCB;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.sql.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class WcbSubmissionUnitTest {
    private static MockHttpServletRequest request() {
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        WcbFormAdapter.LIMITS.keySet().forEach(name -> request.setParameter(name, ""));
        WcbFormAdapter.DATES.forEach(name -> request.setParameter(name, ""));
        WcbFormAdapter.CODES.forEach((key, codes) -> request.setParameter(key, codes.substring(0, 1)));
        request.setParameter("demographic_no", "42");
        request.setParameter("demographic_name", "DEMO Sam");
        request.setParameter("user_no", "97001");
        request.setParameter("providerview", "97001");
        request.setParameter("apptProvider_no", "97001");
        request.setParameter("appointment_no", "0");
        request.setParameter("appointment_date", "2024-02-29");
        request.setParameter("billForm", "GP");
        request.setParameter("billRegion", "BC");
        request.setParameter("bNewForm", "1");
        request.setParameter("status", "t");
        request.setParameter("fromBilling", "");
        request.setParameter("wcbFormId", "0");
        request.setParameter("w_servicelocation", "");
        request.setParameter("method", "save");
        request.setParameter("w_dob", "1990-04-03");
        request.setParameter("w_doi", "2024-02-28");
        request.setParameter("w_servicedate", "2024-02-29");
        request.setParameter("w_feeitem", "19939");
        request.setParameter("w_extrafeeitem", "00100");
        request.setParameter("w_icd9", "780");
        request.setParameter("w_side", "L");
        request.setParameter("w_reporttype", "C");
        return request;
    }

    private static WCB parse(MockHttpServletRequest request) {
        return WcbSubmission.report(WcbSubmission.submitted(request));
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndClose", "saveandbill"})
    void shouldPreserveBillingCodesAndChangedReport_whenEditorSubmits(String operation) {
        var request = request();
        request.setParameter(operation, "clicked");
        request.setParameter("w_clinicinfo", "One\r\nTwo");
        request.setParameter("formNeeded", "1");
        assertThat(WcbSubmission.operation(request)).isEqualTo(operation);
        var row = parse(request);
        assertThat(row.getW_reporttype()).isEqualTo("C");
        assertThat(row.getW_icd9()).isEqualTo("780");
        assertThat(row.getW_feeitem()).isEqualTo("19939");
        assertThat(row.getW_extrafeeitem()).isEqualTo("00100");
        assertThat(row.getW_doi()).isEqualTo(Date.valueOf("2024-02-28"));
        assertThat(row.getW_servicedate()).isEqualTo(Date.valueOf("2024-02-29"));
        assertThat(row.getW_estimatedate()).isNull();
        assertThat(row.getW_workdate()).isNull();
        assertThat(row.getW_clinicinfo()).isEqualTo("One\nTwo");
        assertThat(row.getFormNeeded()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"w_dob", "w_doi", "w_servicedate"})
    void shouldRejectMissingOrInvalidRequiredDates_withoutInferringToday(String key) {
        var request = request();
        for (var invalid : List.of("", "2023-02-29", "0000-00-00", "2026/02/01", "2024-02-29 00:00:00")) {
            request.setParameter(key, invalid);
            assertThatThrownBy(() -> parse(request)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @ParameterizedTest
    @CsvSource({"w_capreason,240", "w_problem,160", "w_clinicinfo,800", "w_diagnosis,120", "w_empname,25"})
    void shouldRejectExcessText_withoutTruncating(String key, int maximum) {
        var request = request();
        request.setParameter(key, "x".repeat(maximum));
        assertThat(WcbSubmission.submitted(request)).containsEntry(key, "x".repeat(maximum));
        request.setParameter(key, "x".repeat(maximum + 1));
        assertThatThrownBy(() -> parse(request)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"w_diagnosis,exposé", "w_problem,ñ", "w_wcbno,123L", "w_reporttype,CF", "wcbFormId,9",
            "w_unsupported,1", "w_estimate,X", "w_workdate,2019-02-29", "formNeeded,true"})
    void shouldRejectIllegalValue_beforeAnyBillingWrite(String key, String value) {
        var request = request();
        request.setParameter(key, value);
        assertThatThrownBy(() -> parse(request)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectAmbiguousChoices_andAbsentAnswers() {
        var request = request();
        request.setParameter("saveandbill", "yes");
        request.setParameter("save", "yes");
        assertThatThrownBy(() -> WcbSubmission.operation(request)).isInstanceOf(IllegalArgumentException.class);
        request.removeParameter("save");
        request.addParameter("w_side", "N");
        assertThatThrownBy(() -> parse(request)).isInstanceOf(IllegalArgumentException.class);
        request.setParameter("w_side", "R");
        request.removeParameter("w_extrafeeitem");
        assertThatThrownBy(() -> parse(request)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRetainAllRecordedAnswers_andProjectTheOriginalRadioMapping() {
        var report = parse(request());
        var form = new WCBForm();
        form.setWCBForms(report);
        var values = WcbProjection.answers(form, true);
        assertThat(values.columns()).hasSize(34).containsEntry("w_side", "L")
                .containsEntry("w_doi", "2024/02/28").containsEntry("w_workdate", "");
        assertThat(values.flags()).hasSize(25).containsEntry("w_reporttype", false)
                .containsEntry("w_reporttype_2", true).containsEntry("formNeeded", false);
        assertThat(report.getW_doi()).isEqualTo(Date.valueOf("2024-02-28"));
    }

    @Test
    void shouldProjectOnlyOwnClaimsAndEmployers_andRejectAnotherPatient() {
        var row = new Wcb();
        row.setDemographicNo(42);
        row.setEmpName("Employer");
        row.setWcbNo("2200");
        row.setDoi(Date.valueOf("2024-02-29"));
        var history = new LinkedHashMap<String, Object>();
        WcbProjection.addHistory(history, List.of(row, row), 42);
        assertThat((List<?>) history.get("employers")).hasSize(1);
        var claims = (List<?>) history.get("claims");
        assertThat(claims).hasSize(1);
        assertThat(((Map<?, ?>) claims.getFirst()).get("w_doi")).isEqualTo("2024-02-29");
        assertThatThrownBy(() -> WcbProjection.addHistory(history, List.of(row), 77))
                .isInstanceOf(SecurityException.class);
    }
}
