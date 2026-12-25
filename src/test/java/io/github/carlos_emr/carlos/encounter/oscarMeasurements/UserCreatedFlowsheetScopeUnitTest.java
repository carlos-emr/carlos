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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * Custom flowsheets made in Administration (or carried over from an OSCAR 19 clinic): what is
 * registered for the whole clinic, what opens in one chart, and what each chart lists.
 *
 * <p>The clinic has one built-in flowsheet, "builtin", with weight and blood pressure.</p>
 */
@DisplayName("Custom flowsheets: loading, scope and content")
@Tag("unit")
@Tag("measurement")
class UserCreatedFlowsheetScopeUnitTest extends CarlosUnitTestBase {

    private static final String DIABETES = "icd9:250";
    private static final int PATIENT = 101;
    private static final int OTHER_PATIENT = 202;
    private static final String PROVIDER = "999998";
    private static final String OTHER_PROVIDER = "100001";

    @TempDir
    Path files;

    private final List<FlowSheetUserCreated> rows = new ArrayList<>();
    private MeasurementTemplateFlowSheetConfig configuration;
    private Path builtIn;
    private MockedConstruction<ImportMeasurementTypes> importMeasurementTypes;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypeLookups;

    @BeforeEach
    void setUpClinic() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        configuration = constructor.newInstance();
        builtIn = Files.writeString(files.resolve("builtin.xml"), "<flowsheet name='builtin' display_name='Built-in sheet'"
                + " dxcode_triggers='" + DIABETES + "'><item measurement_type='WT' display_name='Weight'/>"
                + "<item measurement_type='BP' display_name='Blood pressure'/></flowsheet>");
        configuration.setFlowSheets(List.of(builtIn.toFile()));
        registerMock(FlowsheetDao.class, mock(FlowsheetDao.class));
        registerMock(FlowSheetUserCreatedDao.class, storedRows());
        importMeasurementTypes = mockConstruction(ImportMeasurementTypes.class);
        measurementTypeLookups = mockConstruction(EctMeasurementTypeBeanHandler.class);
    }

    @AfterEach
    void closeConstructionMocks() {
        measurementTypeLookups.close();
        importMeasurementTypes.close();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "<flowsheet"})
    void shouldKeepTheBuiltInFlowsheet_whenItsCustomVersionHasNoContent(String stored) {
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", stored);
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", stored), PATIENT);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, OTHER_PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getFlowSheetByName("fcln", PROVIDER, PATIENT).getMeasurementList()).isEmpty();
    }

    @Test
    void shouldUseTheNextScope_whenTheNarrowerCustomVersionHasNoContent() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", null), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Provider version", "A1C")), PROVIDER);
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", content("Clinic version", "HDL"));

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("builtin", OTHER_PROVIDER, PATIENT).getMeasurementList()).containsExactly("HDL");
        assertThat(configuration.getFlowSheet("builtin", OTHER_PROVIDER, null).getMeasurementList()).containsExactly("WT", "BP");
    }

    @Test
    void shouldKnowTheFileOfEachBuiltInFlowsheet_afterEveryLoad() {
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", content("Clinic version", "HDL"));

        configuration.loadFlowsheets();
        assertThat(configuration.getFileMap()).containsOnlyKeys("builtin").containsValue(builtIn.toFile());

        configuration.setFlowSheets(List.of());
        configuration.reloadFlowsheets();
        assertThat(configuration.getFileMap()).isEmpty();
    }

    private FlowSheetUserCreated add(String name, String scope, String template, String xmlContent) {
        FlowSheetUserCreated row = new FlowSheetUserCreated();
        row.setName(name);
        row.setDisplayName("FAKE " + name);
        row.setDxcodeTriggers(DIABETES);
        row.setWarningColour("#E00000");
        row.setRecommendationColour("yellow");
        row.setScope(scope);
        row.setTemplate(template);
        row.setXmlContent(xmlContent);
        rows.add(row);
        return row;
    }

    private static FlowSheetUserCreated forPatient(FlowSheetUserCreated row, int demographicNo) {
        row.setScopeDemographicNo(demographicNo);
        return row;
    }

    private static FlowSheetUserCreated forProvider(FlowSheetUserCreated row, String providerNo) {
        row.setScopeProviderNo(providerNo);
        return row;
    }

    /** The content the flowsheet manager stores: the exported form, in its own namespace. */
    private static String content(String title, String... types) {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"stored\" display_name=\"" + title + "\">"
                + "<indicator key=\"LOW\" colour=\"#123456\"/><header display_name=\"General\">");
        for (String type : types) {
            xml.append("<item measurement_type=\"").append(type).append("\" display_name=\"").append(type).append("\"/>");
        }
        return xml.append("</header></flowsheet>").toString();
    }

    /** Answers each lookup from {@link #rows}, as the queries of the real DAO do. */
    private FlowSheetUserCreatedDao storedRows() {
        FlowSheetUserCreatedDao dao = mock(FlowSheetUserCreatedDao.class);
        when(dao.getAllUserCreatedFlowSheets()).thenAnswer(call -> List.copyOf(rows));
        when(dao.findByPatientScope(anyString(), anyInt())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PATIENT,
                row -> row.getScopeDemographicNo(), call.getArgument(1), FlowSheetUserCreated::getTemplate, call.getArgument(0)));
        when(dao.findByProviderScope(anyString(), anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PROVIDER,
                row -> row.getScopeProviderNo(), call.getArgument(1), FlowSheetUserCreated::getTemplate, call.getArgument(0)));
        when(dao.findByClinicScope(anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_CLINIC,
                row -> null, null, FlowSheetUserCreated::getTemplate, call.getArgument(0)));
        when(dao.findByPatientScopeName(anyString(), anyInt())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PATIENT,
                row -> row.getScopeDemographicNo(), call.getArgument(1), FlowSheetUserCreated::getName, call.getArgument(0)));
        when(dao.findByProviderScopeName(anyString(), anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PROVIDER,
                row -> row.getScopeProviderNo(), call.getArgument(1), FlowSheetUserCreated::getName, call.getArgument(0)));
        when(dao.findByClinicScopeName(anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_CLINIC,
                row -> null, null, FlowSheetUserCreated::getName, call.getArgument(0)));
        return dao;
    }

    private FlowSheetUserCreated first(String scope, Function<FlowSheetUserCreated, Object> owner, Object wanted,
            Function<FlowSheetUserCreated, String> column, String value) {
        return rows.stream()
                .filter(row -> scope.equals(row.getScope())
                        || FlowSheetUserCreated.isProviderScope(scope) && FlowSheetUserCreated.isProviderScope(row.getScope()))
                .filter(row -> Objects.equals(owner.apply(row), wanted) && value.equals(column.apply(row)))
                .findFirst().orElse(null);
    }
}
