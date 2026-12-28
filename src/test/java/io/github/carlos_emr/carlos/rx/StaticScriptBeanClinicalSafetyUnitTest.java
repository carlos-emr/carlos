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
package io.github.carlos_emr.carlos.rx;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class StaticScriptBeanClinicalSafetyUnitTest {
    @Test
    void shouldReviewTheSameProductAcrossLinkedCharts_withoutTreatingItAsLocal() {
        try (var spring = mockStatic(SpringUtils.class)) {
            var dao = mock(DrugDao.class);
            var merges = mock(DemographicMergeResolver.class);
            var security = mock(SecurityInfoManager.class);
            var caller = mock(LoggedInInfo.class);
            spring.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(dao);
            spring.when(() -> SpringUtils.getBean(DemographicMergeResolver.class)).thenReturn(merges);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            when(merges.getTail(1001)).thenReturn(new ArrayList<>(List.of("1002", "1003")));
            List<Drug> records = new ArrayList<>();
            for (int owner : List.of(1001, 1002, 1003)) {
                when(merges.findHead(owner)).thenReturn(1001);
                when(security.hasPrivilege(caller, "_rx", "r", owner)).thenReturn(true);
                when(security.isAllowedAccessToPatientRecord(caller, owner)).thenReturn(true);
                var drug = new Drug();
                drug.setId(owner + 1);
                drug.setDemographicId(owner);
                drug.setRxDate(null);
                drug.setCdsCurrentness("CURRENT");
                drug.setBrandName("Test drug");
                records.add(drug);
            }
            when(dao.findByDemographicIdSimilarDrugOrderByDate(1002, "17", null, "Test drug", "A01"))
                    .thenReturn(List.of(records.get(1)));
            when(dao.findByDemographicIdSimilarDrugOrderByDate(1001, "17", null, "Test drug", "A01"))
                    .thenReturn(List.of(records.get(0), records.get(1)));
            when(dao.findByDemographicIdSimilarDrugOrderByDate(1003, "17", null, "Test drug", "A01"))
                    .thenReturn(List.of(records.get(2)));

            var rows = StaticScriptBean.getDrugList(caller, 1002, " 17 ", "", "Test drug", " A01 ");

            assertEquals(List.of(1001, 1002, 1003), rows.stream().map(row -> row.ownerDemographicNo).sorted().toList());
            assertEquals(1, rows.stream().filter(row -> row.belongsTo(1002)).count());
            when(security.isAllowedAccessToPatientRecord(caller, 1003)).thenReturn(false);
            assertThrows(SecurityException.class,
                    () -> StaticScriptBean.getDrugList(caller, 1002, "17", null, "Test drug", "A01"));
        }
    }

    @Test
    void shouldSortNullDatesDeterministically_withoutFabricatingTiming() {
        var unknown = new StaticScriptBean.DrugDisplayData();
        unknown.localDrugId = 7;
        var exact = new StaticScriptBean.DrugDisplayData();
        exact.localDrugId = 6;
        exact.dateStartDate = new Date(0);
        var anotherUnknown = new StaticScriptBean.DrugDisplayData();
        anotherUnknown.localDrugId = 8;
        var rows = new ArrayList<>(List.of(unknown, anotherUnknown, exact));
        rows.sort(StaticScriptBean.DrugDisplayData.DATE_COMPARATOR);
        assertEquals(List.of(exact, unknown, anotherUnknown), rows);
        assertEquals(0, StaticScriptBean.DrugDisplayData.DATE_COMPARATOR.compare(exact, exact));
        assertNull(unknown.dateStartDate);
    }

    @Test
    void shouldIdentifyTheProductAndStrengthInHistory_whenImportedDirectionsAreAbsent() {
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(mock(DrugDao.class));
            Drug source = new Drug();
            source.setCdsCurrentness("CURRENT");
            source.setBrandName("Synthetic product");
            source.setRxDate(null);
            source.setDosage("10");
            source.setUnit("mg");
            source.setImportedArchiveRegimen("30", "tablets", null, "For pharmacy only");

            StaticScriptBean.DrugDisplayData view = ReflectionTestUtils.invokeMethod(
                    StaticScriptBean.class, "getDrugDisplayData", source);

            assertNotNull(view);
            assertFalse(view.customNote);
            assertFalse(view.voidedOrSuperseded);
            assertEquals("Synthetic product 10 mg", view.prescriptionDetails);
            assertNull(source.getSpecial());

            source.setArchived(true);
            source.setArchivedReason("enteredInError");
            StaticScriptBean.DrugDisplayData correction = ReflectionTestUtils.invokeMethod(
                    StaticScriptBean.class, "getDrugDisplayData", source);
            assertTrue(correction.voidedOrSuperseded);

            source.setCustomNote(true);
            StaticScriptBean.DrugDisplayData note = ReflectionTestUtils.invokeMethod(
                    StaticScriptBean.class, "getDrugDisplayData", source);
            assertTrue(note.customNote);
        }
    }

    @Test
    void shouldKeepSourcePrescriberUnknownDatesAndUnknownAuthorityDistinct_forImportedView() {
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(mock(DrugDao.class));
            Drug source = new Drug();
            source.setId(7);
            source.setDemographicId(123);
            source.setCdsCurrentness("SUSPENDED");
            source.setImportedPrescriberNo(null);
            source.setOutsideProviderName("External source clinician");
            source.setRxDate(null);
            source.setWrittenDate(null);
            source.setEndDate(null);
            source.setSpecial("1/2 tablet orally");
            source.setNonAuthoritative(null);
            source.setNoSubs((Boolean) null);
            StaticScriptBean.DrugDisplayData view = ReflectionTestUtils.invokeMethod(
                    StaticScriptBean.class, "getDrugDisplayData", source);
            assertNotNull(view);
            assertTrue(view.belongsTo(123));
            assertFalse(view.belongsTo(456));
            assertEquals("External source clinician", view.providerName);
            assertEquals("Unknown", view.startDate);
            assertEquals("Unknown", view.endDate);
            assertEquals("Unknown", view.writtenDate);
            assertEquals("SUSPENDED", view.cdsCurrentness);
            assertNull(view.cdsNonAuthoritative);
            assertNull(view.cdsSubstitutionNotAllowed);
            assertTrue(view.prescriptionDetails.contains("1/2"));
        }
    }
}
