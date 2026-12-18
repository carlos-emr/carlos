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
package io.github.carlos_emr.carlos.commn.dao;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link JpaInboxResultsDao}.
 *
 * @since 2026-12-18
 */
@DisplayName("JpaInboxResultsDao Unit Tests")
@Tag("unit")
class JpaInboxResultsDaoUnitTest extends CarlosUnitTestBase {

    private EntityManager entityManager;
    private DocumentDao documentDao;
    private SystemPreferencesDao systemPreferencesDao;
    private JpaInboxResultsDao dao;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        documentDao = mock(DocumentDao.class);
        systemPreferencesDao = mock(SystemPreferencesDao.class);
        dao = new JpaInboxResultsDao(entityManager, documentDao, systemPreferencesDao);
    }

    @Test
    void shouldReturnEmptyWithoutQueryingDatabase_whenDemographicNoIsNonPositiveOrNonNumeric() {
        for (String invalid : new String[]{"abc", "-1", "9999999999999"}) {
            InboxDocumentResults res = dao.readDocumentResults(
                    "999998", invalid, "", "", "", "N", false, null, null, false, null, null, null, null);
            assertThat(res.items()).isEmpty();
            assertThat(res.omittedRows()).isZero();
        }
        verify(entityManager, never()).createNativeQuery(anyString());
    }

    @Test
    void shouldBuildUnifiedLeftJoinQueryWithExcludedXAndCoalesceFilters_whenSearchingPatients() {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        Date ackSince = new Date(1_700_000_000_000L);
        dao.readDocumentResults(
                "999998", null, "Jane", "Doe", "", "", true, 1, 25, true, Boolean.FALSE, null, null, ackSince);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        String sql = sqlCaptor.getValue();
        assertThat(sql)
                .contains("LEFT JOIN ctl_document ctl ON ctl.document_no = plr.lab_no AND ctl.module = 'demographic'")
                .contains("(doc.status IS NULL OR doc.status <> 'D')")
                .contains("plr.status IS NOT NULL AND plr.status <> 'X'")
                .contains("COALESCE(demo.first_name, '') LIKE :firstName")
                .contains("COALESCE(demo.last_name, '') LIKE :lastName")
                .contains("COALESCE(demo.hin, '') LIKE :hin")
                .contains("plr.timestamp >= :acknowledgedSince")
                .contains("(doc.abnormal = FALSE OR doc.abnormal IS NULL)")
                .doesNotContain("UNION");

        verify(query).setParameter("acknowledgedSince", new Timestamp(ackSince.getTime()));
        verify(query).setFirstResult(25);
        verify(query).setMaxResults(25);
    }

    @Test
    void shouldFormatSqlDateSafelyWithoutToInstantAndTrackMissingVsDeletedRows_whenMappingResults() {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);

        Object[] validRow = new Object[]{101, "N", 42, "Smith", "Alex", "1234567890", "M", "Lab PDF", null};
        Object[] deletedRow = new Object[]{102, "N", -1, null, null, null, null, "Deleted PDF", null};
        Object[] missingRow = new Object[]{103, "N", -1, null, null, null, null, null, null};
        when(query.getResultList()).thenReturn(List.of(validRow, deletedRow, missingRow));

        Document doc101 = new Document();
        doc101.setDocumentNo(101);
        doc101.setStatus('A');
        doc101.setDoctype("consult");
        doc101.setAbnormal(true);
        // Simulate Hibernate 7 hydrating SQL DATE as java.sql.Date (whose toInstant() throws!)
        doc101.setObservationdate(java.sql.Date.valueOf(LocalDate.of(2026, 5, 14)));
        doc101.setUpdatedatetime(java.sql.Date.valueOf(LocalDate.of(2026, 5, 15)));

        Document doc102 = new Document();
        doc102.setDocumentNo(102);
        doc102.setStatus('D');

        when(documentDao.find(101)).thenReturn(doc101);
        when(documentDao.find(102)).thenReturn(doc102);
        when(documentDao.find(103)).thenReturn(null);

        InboxDocumentResults results = dao.readDocumentResults(
                "999998", null, "", "", "", "N", false, null, null, false, null, null, null, null);

        assertThat(results.omittedRows()).isEqualTo(1);
        assertThat(results.items()).hasSize(1);
        LabResultData item = results.items().getFirst();
        assertThat(item.segmentID).isEqualTo("101");
        assertThat(item.acknowledgedStatus).isEqualTo("N");
        assertThat(item.patientName).isEqualTo("Smith, Alex");
        assertThat(item.dateTime).isEqualTo("2026-05-14");
        assertThat(item.lastUpdateDate).isEqualTo("2026-05-15");
        assertThat(item.discipline).isEqualTo("consult");
        assertThat(item.description).isEqualTo("Lab PDF");
        assertThat(item.resultStatus).isEqualTo("A");
        assertThat(item.abn).isTrue();

        assertThatThrownBy(results::requireComplete)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Some inbox items could not be listed");
    }

    @Test
    void shouldUseContentDateTimeColumn_whenReceivedCreatedPreferenceEnabled() {
        SystemPreferences pref = new SystemPreferences();
        pref.setValue("receivedCreated");
        when(systemPreferencesDao.findPreferenceByName(
                SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(pref);

        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        dao.readDocumentResults(
                "-1", "0", "", "", "", "N", false, null, null, false, Boolean.TRUE, new Date(), new Date(), null);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains("doc.contentdatetime")
                .contains("ctl.module_id = -1")
                .contains("doc.abnormal = TRUE");
    }

    @Test
    void shouldWrapPersistenceExceptionAsIllegalStateException_whenQueryFails() {
        when(entityManager.createNativeQuery(anyString())).thenThrow(new PersistenceException("db down"));

        assertThatThrownBy(() -> dao.readDocumentResults(
                "999998", null, "", "", "", "N", false, null, null, false, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not read inbox documents");
    }
}
