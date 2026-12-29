/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.ClinicalReports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Hashtable;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.ProviderData;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RunClinicalReportController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests verifying per-request denominator copying in {@link ClinicalReportManager},
 * immutable metadata snapshots in {@link ReportEvaluator}, measurement parameter caps,
 * and session history ring-buffer bounds in {@link RunClinicalReportController}
 * (sources #6628, #6660, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("ClinicalReportManager per-request isolation and RunClinicalReport bounds")
class ClinicalReportConcurrencyAndBoundsUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should return isolated per-request copies for SQLDenominator and PatientSetDenominator")
    void shouldReturnFreshCopies_forConcurrentDenominatorLookups() {
        ClinicalReportManager manager = ClinicalReportManager.getInstance();
        String denomId = manager.getDenominatorList().getFirst().getId();

        Denominator first = manager.getDenominatorById(denomId);
        Denominator second = manager.getDenominatorById(denomId);

        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(first).isNotSameAs(second);

        Hashtable<String, String> valsA = new Hashtable<>();
        valsA.put("provider_no", "999991");
        first.setReplaceableValues(valsA);

        Hashtable<String, String> valsB = new Hashtable<>();
        valsB.put("provider_no", "999992");
        second.setReplaceableValues(valsB);

        assertThat(first.getReplaceableValues().get("provider_no")).isEqualTo("999991");
        assertThat(second.getReplaceableValues().get("provider_no")).isEqualTo("999992");

        PatientSetDenominator setDenom = new PatientSetDenominator();
        setDenom.setId("pset-1");
        setDenom.setDenominatorName("Patient Set");
        Hashtable<String, String> setVals = new Hashtable<>();
        setVals.put("patientSet", "SetA");
        setDenom.setReplaceableValues(setVals);

        PatientSetDenominator copied = setDenom.copy();
        assertThat(copied).isNotSameAs(setDenom);
        assertThat(copied.getId()).isEqualTo("pset-1");
        assertThat(copied.getDenominatorName()).isEqualTo("Patient Set");
        assertThat(copied.getReplaceableKeys()).containsExactly("patientSet");
        Hashtable<String, String> otherSet = new Hashtable<>();
        otherSet.put("patientSet", "SetB");
        copied.setReplaceableValues(otherSet);
        assertThat(setDenom.getReplaceableValues().get("patientSet")).isEqualTo("SetA");
        assertThat(copied.getReplaceableValues().get("patientSet")).isEqualTo("SetB");
    }

    @Test
    void shouldReturnAnEmptyDenominator_whenThePatientSetSelectionIsMissing() {
        var denominator = new PatientSetDenominator();

        try (var sets = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.report.data.DemographicSets.class,
                (data, context) -> when(data.getDemographicSet(List.of("Synthetic Set")))
                        .thenReturn(List.of("101")))) {
            assertThat(denominator.getDenominatorList()).isEmpty();

            var selected = new Hashtable<String, String>();
            selected.put("patientSet", "Synthetic Set");
            denominator.setReplaceableValues(selected);
            assertThat(denominator.getDenominatorList()).containsExactly("101");
        }
    }

    @Test
    @DisplayName("should snapshot denominator metadata in ReportEvaluator so later mutations cannot alter name or CSV")
    void shouldPreserveSnapshottedMetadata_afterDenominatorIsMutated() {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setDenominatorName("Provider Roster");
        denominator.parseReplaceValues("provider_no");
        Hashtable<String, String> initialValues = new Hashtable<>();
        initialValues.put("provider_no", "999991");
        denominator.setReplaceableValues(initialValues);

        Denominator stubDenom = new Denominator() {
            private Hashtable<String, String> values = initialValues;
            @Override public List getDenominatorList() { return List.of("101"); }
            @Override public String getDenominatorName() { return "Provider Roster"; }
            @Override public String getId() { return "d1"; }
            @Override public String[] getReplaceableKeys() { return new String[]{"provider_no"}; }
            @Override public boolean hasReplaceableValues() { return true; }
            @Override public Hashtable getReplaceableValues() { return values; }
            @Override public void setReplaceableValues(Hashtable vals) { this.values = vals; }
        };
        Numerator numerator = mock(Numerator.class);
        when(numerator.getNumeratorName()).thenReturn("Diabetes");
        when(numerator.evaluate(any(), eq("101"))).thenReturn(true);

        ReportEvaluator evaluator = new ReportEvaluator();
        evaluator.evaluate(mock(LoggedInInfo.class), stubDenom, numerator, new Numerator[11], null, false);

        // Mutate the denominator after evaluation
        Hashtable<String, String> laterValues = new Hashtable<>();
        laterValues.put("provider_no", "999999");
        stubDenom.setReplaceableValues(laterValues);

        try (var providerMock = mockStatic(ProviderData.class)) {
            providerMock.when(() -> ProviderData.getProviderName("999991")).thenReturn("Dr First");
            providerMock.when(() -> ProviderData.getProviderName("999999")).thenReturn("Dr Mutated");

            assertThat(evaluator.getName()).contains("Dr First").doesNotContain("Dr Mutated");
            assertThat(evaluator.getCSV()).contains("Dr First").doesNotContain("Dr Mutated");
        }
    }

    @Test
    @DisplayName("should reject RunClinicalReportController when more than MAX_MEASUREMENT_FIELDS are submitted")
    void shouldRejectOversizedMeasurementList_withBadRequest() throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/RunClinicalReport");
        request.setParameter("numerator", "n");
        request.setParameter("denominator", "d");
        for (int i = 0; i <= RunClinicalReportController.MAX_MEASUREMENT_FIELDS; i++) {
            request.setParameter("report_measurement" + i, "WT");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);

            assertThat(newController(RunClinicalReportController.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
        }
    }

    @Test
    @DisplayName("should cap ClinicalReports session history to MAX_SESSION_HISTORY_ENTRIES")
    void shouldCapSessionHistory_toRingBufferLimit() throws Exception {
        MockHttpSession session = new MockHttpSession();
        var append = RunClinicalReportController.class.getDeclaredMethod(
                "appendToHistory", jakarta.servlet.http.HttpSession.class, ReportEvaluator.class);
        append.setAccessible(true);

        ReportEvaluator first = new ReportEvaluator();
        ReportEvaluator latest = null;
        append.invoke(null, session, first);
        for (int i = 0; i < RunClinicalReportController.MAX_SESSION_HISTORY_ENTRIES + 5; i++) {
            latest = new ReportEvaluator();
            append.invoke(null, session, latest);
        }

        @SuppressWarnings("unchecked")
        List<Object> history = (List<Object>) session.getAttribute("ClinicalReports");
        assertThat(history).hasSize(RunClinicalReportController.MAX_SESSION_HISTORY_ENTRIES);
        assertThat(history).doesNotContain((Object) first);
        assertThat(history.getLast()).isSameAs(latest);
    }
}
