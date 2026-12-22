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
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

/** Vaccines that were recorded under a general name of the vaccine catalogue, with the rule and the list of preventions that CARLOS delivers. */
@DisplayName("Vaccines under a name of the vaccine catalogue")
class PreventionCatalogueTest extends CarlosUnitTestBase {
    private final OperationFixture fixture = new OperationFixture();
    private final PreventionDao stored = mock(PreventionDao.class);
    private final PreventionCatalogue catalogue = new PreventionCatalogue();
    private final FormOperation list = new PreventionListOperation(fixture.security, stored, catalogue, mock(ProviderDao.class), mock(ChartDetailLoader.class));
    private final FormOperation retire = new PreventionRetireOperation(fixture.security, stored, catalogue, mock(WorkFlowDao.class), mock(PreventionManager.class));

    /** Only the vaccine catalogue is invented. In it, influenza has the code FAKE-123 and one general name. */
    private PreventionDisplayConfig clinic() throws ReflectiveOperationException {
        var mapping = new CVCMapping();
        mapping.setOscarName("Inf");
        mapping.setPreferCVC(true);
        mapping.setCvcSnomedId("FAKE-123");
        var vaccine = new CVCImmunization();
        vaccine.setPicklistName("FAKE general influenza");
        vaccine.setSnomedConceptId("FAKE-123");
        // The class asks for its beans when it is loaded, which can be here.
        var mappings = createAndRegisterMock(CVCMappingDao.class);
        var vaccines = createAndRegisterMock(CanadianVaccineCatalogueManager.class);
        createAndRegisterMock(CVCImmunizationDao.class);
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(mapping));
        when(vaccines.getGenericImmunizationList()).thenReturn(List.of(vaccine));

        var config = BeanUtils.instantiateClass(PreventionDisplayConfig.class.getDeclaredConstructor());
        var original = new HashMap<String, Object>();
        for (var field : List.of("cvcMapping", "cvcManager")) original.put(field, ReflectionTestUtils.getField(PreventionDisplayConfig.class, field));
        try {
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "cvcMapping", mappings);
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "cvcManager", vaccines);
            config.loadPreventions();
        } finally {
            original.forEach((field, bean) -> ReflectionTestUtils.setField(PreventionDisplayConfig.class, field, bean));
        }
        return config;
    }

    private List<Object> recorded(String type) throws Exception {
        return list.execute(fixture.reading(), Map.of("types", List.of(type))).rows().stream().map(row -> row.get("type")).toList();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"FAKE general influenza, FAKE-123, true", "FAKE general influenza, FAKE-456, false", "FAKE general influenza, none, false",
            "FAKE other vaccine, FAKE-123, false"})
    void shouldFindVaccine_onlyWhenRecordedNameAndCodeAgree(String name, String code, boolean found) throws Exception {
        var dose = new Prevention();
        ReflectionTestUtils.setField(dose, "id", 1);
        dose.setDemographicId(OperationFixture.PATIENT);
        dose.setPreventionType(name);
        dose.setSnomedId(code);
        dose.setPreventionDate(Row.stored(LocalDate.of(2024, 10, 1)));
        when(stored.findNotDeletedByDemographicId(OperationFixture.PATIENT)).thenReturn(List.of(dose));
        when(stored.find(dose.getId())).thenReturn(dose);
        var clinic = clinic();

        try (var lists = mockStatic(PreventionDisplayConfig.class)) {
            lists.when(PreventionDisplayConfig::getInstance).thenReturn(clinic);
            for (var asked : List.of("Inf", "Flu")) assertThat(recorded(asked)).as(asked).isEqualTo(found ? List.of(name) : List.of());
            assertThat(recorded("Td")).isEmpty();
            assertThat(recorded(name)).as("the recorded name itself").containsExactly(name);

            // Who finds it in the list can also correct it.
            assertRefused(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("Td"))), "entry.gone");
            if (!found) {
                assertRefused(() -> fixture.write(retire, Map.of("id", "1", "types", List.of("Flu"))), "entry.gone");
            } else {
                fixture.write(retire, Map.of("id", "1", "types", List.of("Flu")));
            }
            assertThat(dose.isDeleted()).isEqualTo(found);
        }
    }
}
