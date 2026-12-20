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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class FrmRourke2017EditorUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 7;
    private static final int SOURCE = 42;
    private static final String NAME = "c_pName";
    private static final String DATE = "c_birthDate";

    @Test
    @SuppressWarnings("unchecked")
    void latestRevisionUsesTheMaximumIDForTheSamePatientRegardlessOfCreationDate() {
        var manager = mock(EntityManager.class);
        TypedQuery<Integer> query = mock(TypedQuery.class);
        String jpql = "select max(r.id) from FormRourke2017 r where r.demographicNo = :patient";
        when(manager.createQuery(jpql, Integer.class)).thenReturn(query);
        when(query.setParameter("patient", PATIENT)).thenReturn(query);
        when(query.getSingleResult()).thenReturn(43, (Integer) null);
        var dao = new Rourke2017Dao() {
            { entityManager = manager; }
        };
        assertThat(dao.latestRevision(PATIENT)).isEqualTo(43);
        assertThat(dao.latestRevision(PATIENT)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"42,true,true,true", "43,true,true,false", "42,false,true,false", "42,true,false,false"})
    void synchronizationOnlyAppliesToAnEditableLatestRevision(int latest, boolean writable, boolean chartReadable,
                                                              boolean refresh) {
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", "7")).thenReturn(writable);
        if (writable) when(security.hasPrivilege(actor, "_demographic", "r", "7")).thenReturn(chartReadable);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var patient = new Demographic(PATIENT, "Sam", "Example");
        patient.setYearOfBirth("2020");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("29");
        patient.setPostal("K1A 1A1");
        when(charts.getDemographic(actor, PATIENT)).thenReturn(patient);
        var dao = createAndRegisterMock(Rourke2017Dao.class);
        var form = mock(FormRourke2017.class);
        when(dao.find(SOURCE)).thenReturn(form);
        if (writable && chartReadable) when(dao.latestRevision(PATIENT)).thenReturn(latest);
        when(form.getDemographicNo()).thenReturn(PATIENT);
        when(form.toProperties()).thenAnswer(_ -> {
            var fields = new Properties();
            fields.setProperty(NAME, "Historic");
            return fields;
        });
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected(actor, PATIENT, SOURCE)).thenReturn(java.util.Optional.empty());
            var legacy = new FrmRourke2017Record();
            var edit = legacy.getEditorRecord(actor, PATIENT, SOURCE);
            assertThat(edit.getProperty("updated")).isEqualTo(Boolean.toString(refresh));
            assertThat(edit.getProperty(NAME)).isEqualTo(refresh ? "Example, Sam" : "Historic");
            assertThat(edit.getProperty(DATE)).isEqualTo(refresh ? "29/02/2020" : null);
            assertThat(edit.getProperty("c_fsa")).isEqualTo(refresh ? "K1A" : null);
            var history = legacy.getFormRecord(actor, PATIENT, SOURCE);
            assertThat(history).containsEntry(NAME, "Historic").containsEntry("updated", "false")
                    .doesNotContainKey(DATE);
            verify(dao, never()).saveEntity(form);
        }
    }
}
