/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.apcache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;

/**
 * Clean-room unit tests for {@link ApCacheLookupService}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class ApCacheLookupServiceUnitTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void shouldInvokeColdStartAndHtmlEncodeNonJsonValues_whenSqlApSucceeds() {
        EForm mockForm = mock(EForm.class);
        ParameterizedSql query = new ParameterizedSql("SELECT last_name FROM demographic WHERE id=?", List.of("5"));
        when(mockForm.parameterizeAllFields("SELECT last_name FROM demographic WHERE id=${demographic}"))
                .thenReturn(query);

        DatabaseAP ap = new DatabaseAP(
                "patient_name",
                "SELECT last_name FROM demographic WHERE id=${demographic}",
                "Patient: ${last_name}");

        ApCacheLookupService service = stubbedService(mockForm);

        try (MockedStatic<EFormLoader> loader = mockStatic(EFormLoader.class);
             MockedStatic<EFormUtil> util = mockStatic(EFormUtil.class)) {
            loader.when(EFormLoader::getInstance).thenReturn(null);
            loader.when(() -> EFormLoader.getAP("patient_name")).thenReturn(ap);
            util.when(() -> EFormUtil.getValuesOrNull(any(), eq(query), eq(5)))
                    .thenReturn(new ArrayList<>(List.of("<script>alert(1)</script>")));

            ApCacheLookupViewModel model = service.executeLookup(
                    "patient_name", "12", "+5", "999998", "12345", new String[] {"patient_name"});

            loader.verify(EFormLoader::getInstance);
            verify(mockForm).setProviderNo("999998");
            verify(mockForm).setAppointmentNo("12345");
            assertThat(model.getLookupType()).isEqualTo("patient_name");
            assertThat(model.isHasUnresolvedKeys()).isFalse();
            assertThat(model.getEntries()).hasSize(1);
            assertThat(model.getEntries().get(0).getValue())
                    .isEqualTo("Patient: &lt;script&gt;alert(1)&lt;/script&gt;");
        }
    }

    @Test
    void shouldSkipHtmlEncodingAndReturnValidJson_whenApIsJsonOutput() {
        EForm mockForm = mock(EForm.class);
        ParameterizedSql query = new ParameterizedSql("SELECT note FROM casemgmt_note", List.of());
        when(mockForm.parameterizeAllFields("SELECT note FROM casemgmt_note")).thenReturn(query);

        DatabaseAP jsonAp = new DatabaseAP("risk_json", "SELECT note FROM casemgmt_note", "${note}");
        jsonAp.setApJsonOutput(true);

        ArrayNode array = MAPPER.createArrayNode();
        array.addObject().put("note", "A & B <tag>");

        ApCacheLookupService service = stubbedService(mockForm);

        try (MockedStatic<EFormLoader> loader = mockStatic(EFormLoader.class);
             MockedStatic<EFormUtil> util = mockStatic(EFormUtil.class)) {
            loader.when(EFormLoader::getInstance).thenReturn(null);
            loader.when(() -> EFormLoader.getAP("risk_json")).thenReturn(jsonAp);
            util.when(() -> EFormUtil.getJsonValuesOrNull(any(), eq(query), eq(42))).thenReturn(array);

            ApCacheLookupViewModel model = service.executeLookup(
                    "risk_json", "10", "42", "999998", "bad-appt", new String[] {"risk_json"});

            verify(mockForm).setAppointmentNo(null);
            assertThat(model.isHasUnresolvedKeys()).isFalse();
            assertThat(model.getEntries().get(0).getValue()).isEqualTo("[{\"note\":\"A & B <tag>\"}]");
        }
    }

    @Test
    void shouldHandleStaticConstantZeroRowAndErrorCases_whenMultipleKeysRequested() {
        EForm mockForm = mock(EForm.class);
        ParameterizedSql constQuery = new ParameterizedSql("SELECT 1", List.of());
        ParameterizedSql emptyQuery = new ParameterizedSql("SELECT empty_col", List.of());
        ParameterizedSql failQuery = new ParameterizedSql("SELECT fail_col", List.of());
        ParameterizedSql mismatchQuery = new ParameterizedSql("SELECT a, b", List.of());
        ParameterizedSql prevQuery = new ParameterizedSql("SELECT prev", List.of());
        when(mockForm.parameterizeAllFields("SELECT 1")).thenReturn(constQuery);
        when(mockForm.parameterizeAllFields("SELECT empty_col")).thenReturn(emptyQuery);
        when(mockForm.parameterizeAllFields("SELECT fail_col")).thenReturn(failQuery);
        when(mockForm.parameterizeAllFields("SELECT a, b")).thenReturn(mismatchQuery);
        when(mockForm.parameterizeAllFields("SELECT prev")).thenReturn(prevQuery);

        DatabaseAP staticAp = new DatabaseAP("static_ap", "   ", "LITERAL_STATIC");
        DatabaseAP constantOutputAp = new DatabaseAP("const_ap", "SELECT 1", "FIXED_CONSTANT");
        DatabaseAP zeroRowAp = new DatabaseAP("zero_ap", "SELECT empty_col", "${empty_col}");
        DatabaseAP failedAp = new DatabaseAP("failed_ap", "SELECT fail_col", "${fail_col}");
        DatabaseAP mismatchAp = new DatabaseAP("mismatch_ap", "SELECT a, b", "${a} ${b}");
        DatabaseAP preventionAp = new DatabaseAP("prev_ap", "SELECT prev", "${prev}");

        ApCacheLookupService service = stubbedService(mockForm);

        try (MockedStatic<EFormLoader> loader = mockStatic(EFormLoader.class);
             MockedStatic<EFormUtil> util = mockStatic(EFormUtil.class)) {
            loader.when(EFormLoader::getInstance).thenReturn(null);
            loader.when(() -> EFormLoader.getAP("missing_ap")).thenReturn(null);
            loader.when(() -> EFormLoader.getAP("static_ap")).thenReturn(staticAp);
            loader.when(() -> EFormLoader.getAP("const_ap")).thenReturn(constantOutputAp);
            loader.when(() -> EFormLoader.getAP("zero_ap")).thenReturn(zeroRowAp);
            loader.when(() -> EFormLoader.getAP("failed_ap")).thenReturn(failedAp);
            loader.when(() -> EFormLoader.getAP("mismatch_ap")).thenReturn(mismatchAp);
            loader.when(() -> EFormLoader.getAP("prev_ap")).thenReturn(preventionAp);

            util.when(() -> EFormUtil.getValuesOrNull(any(), eq(constQuery), eq(null)))
                    .thenReturn(new ArrayList<>());
            util.when(() -> EFormUtil.getValuesOrNull(any(), eq(emptyQuery), eq(null)))
                    .thenReturn(new ArrayList<>());
            util.when(() -> EFormUtil.getValuesOrNull(any(), eq(failQuery), eq(null)))
                    .thenReturn(null);
            util.when(() -> EFormUtil.getValuesOrNull(any(), eq(mismatchQuery), eq(null)))
                    .thenReturn(new ArrayList<>(List.of("only-one")));
            util.when(() -> EFormUtil.getValuesOrNull(any(), eq(prevQuery), eq(null)))
                    .thenThrow(new PreventionDatePrecisionException("imprecise date"));

            ApCacheLookupViewModel model = service.executeLookup(
                    "multi",
                    "7",
                    "not-a-number",
                    null,
                    null,
                    new String[] {
                            "missing_ap", "static_ap", "const_ap", "zero_ap", "failed_ap", "mismatch_ap", "prev_ap"
                    });

            assertThat(model.getEntries()).containsExactly(
                    new ApCacheLookupEntry("missing_ap", ""),
                    new ApCacheLookupEntry("static_ap", "LITERAL_STATIC"),
                    new ApCacheLookupEntry("const_ap", "FIXED_CONSTANT"),
                    new ApCacheLookupEntry("zero_ap", ""),
                    new ApCacheLookupEntry("failed_ap", ""),
                    new ApCacheLookupEntry("mismatch_ap", ""),
                    new ApCacheLookupEntry("prev_ap", ApCacheLookupService.PREVENTION_REVIEW_MESSAGE));

            assertThat(model.getUnresolvedKeys())
                    .containsExactly("missing_ap", "failed_ap", "mismatch_ap", "prev_ap");
            assertThat(model.getUnresolvedKeysCsv())
                    .isEqualTo("missing_ap,failed_ap,mismatch_ap,prev_ap");
        }
    }

    private static ApCacheLookupService stubbedService(EForm mockForm) {
        return new ApCacheLookupService() {
            @Override
            protected EForm createEForm(String fid, String canonicalDemographicNo) {
                return mockForm;
            }
        };
    }
}
