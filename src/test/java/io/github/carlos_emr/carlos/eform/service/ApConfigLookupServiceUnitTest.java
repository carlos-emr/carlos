/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.eform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.viewmodel.ApConfigLookupViewModel;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Unit tests for {@link ApConfigLookupService}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("eform")
@DisplayName("ApConfigLookupService Unit Tests")
class ApConfigLookupServiceUnitTest extends CarlosUnitTestBase {

    private final ApConfigLookupService service = new ApConfigLookupService();

    @Test
    void shouldHandleStaticJsonHtmlEncodedConstantZeroRowFailedAndPrecisionKeys_inSingleLookup() {
        DatabaseAP staticAp = new DatabaseAP("static_note", "", "Static Literal");
        DatabaseAP jsonAp = new DatabaseAP("meds_json", "SELECT name FROM drugs WHERE demographic_no=${demographic}", "${name}");
        jsonAp.setApJsonOutput(true);
        DatabaseAP htmlAp = new DatabaseAP("patient_name", "SELECT name FROM demographic WHERE demographic_no=${demographic}", "Patient: ${name}");
        DatabaseAP constantSqlAp = new DatabaseAP("const_sql", "SELECT 1", "FIXED_OUTPUT");
        DatabaseAP zeroRowAp = new DatabaseAP("allergies", "SELECT reaction FROM allergies WHERE demographic_no=${demographic}", "${reaction}");
        DatabaseAP failedSqlAp = new DatabaseAP("broken_sql", "SELECT broken FROM missing", "${broken}");
        DatabaseAP precisionAp = new DatabaseAP("imm_dates", "SELECT prevention_date FROM preventions", "${prevention_date}");

        ArrayNode jsonArray = new ObjectMapper().createArrayNode();
        jsonArray.addObject().put("name", "ASA <81mg>");

        try (MockedStatic<EFormLoader> loader = mockStatic(EFormLoader.class);
             MockedStatic<EFormUtil> util = mockStatic(EFormUtil.class)) {
            loader.when(EFormLoader::getInstance).thenReturn(mock(EFormLoader.class));
            loader.when(() -> EFormLoader.getAP("static_note")).thenReturn(staticAp);
            loader.when(() -> EFormLoader.getAP("meds_json")).thenReturn(jsonAp);
            loader.when(() -> EFormLoader.getAP("patient_name")).thenReturn(htmlAp);
            loader.when(() -> EFormLoader.getAP("const_sql")).thenReturn(constantSqlAp);
            loader.when(() -> EFormLoader.getAP("allergies")).thenReturn(zeroRowAp);
            loader.when(() -> EFormLoader.getAP("broken_sql")).thenReturn(failedSqlAp);
            loader.when(() -> EFormLoader.getAP("imm_dates")).thenReturn(precisionAp);
            loader.when(() -> EFormLoader.getAP("missing_key")).thenReturn(null);

            util.when(() -> EFormUtil.loadEForm("12")).thenReturn(new HashMap<>());
            util.when(() -> EFormUtil.getJsonValuesOrNull(anyList(), any(ParameterizedSql.class), eq(42)))
                    .thenReturn(jsonArray);
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("name"))), any(ParameterizedSql.class), eq(42)))
                    .thenReturn(new ArrayList<>(List.of("<script>alert(1)</script>")));
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>()), any(ParameterizedSql.class), eq(42)))
                    .thenReturn(new ArrayList<>());
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("reaction"))), any(ParameterizedSql.class), eq(42)))
                    .thenReturn(new ArrayList<>());
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("broken"))), any(ParameterizedSql.class), eq(42)))
                    .thenReturn(null);
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("prevention_date"))), any(ParameterizedSql.class), eq(42)))
                    .thenThrow(new PreventionDatePrecisionException("incomplete date"));

            ApConfigLookupViewModel vm = service.lookup(
                    "12", "+42", "999998", "100", "batchType",
                    List.of("static_note", "meds_json", "patient_name", "const_sql", "allergies",
                            "broken_sql", "imm_dates", "missing_key"));

            assertThat(vm.getLookupType()).isEqualTo("batchType");
            assertThat(vm.isHasFailures()).isTrue();
            assertThat(vm.getUnresolvedKeysCsv()).isEqualTo("broken_sql,imm_dates,missing_key");
            assertThat(vm.getEntries()).containsExactly(
                    new ApConfigLookupViewModel.Entry("static_note", "Static Literal"),
                    new ApConfigLookupViewModel.Entry("meds_json", "[{\"name\":\"ASA <81mg>\"}]"),
                    new ApConfigLookupViewModel.Entry("patient_name", "Patient: &lt;script&gt;alert(1)&lt;/script&gt;"),
                    new ApConfigLookupViewModel.Entry("const_sql", "FIXED_OUTPUT"),
                    new ApConfigLookupViewModel.Entry("allergies", ""),
                    new ApConfigLookupViewModel.Entry("broken_sql", ""),
                    new ApConfigLookupViewModel.Entry("imm_dates", "Prevention timing requires review"),
                    new ApConfigLookupViewModel.Entry("missing_key", ""));
        }
    }
}
