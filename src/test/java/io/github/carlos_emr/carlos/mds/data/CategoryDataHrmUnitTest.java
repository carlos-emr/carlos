/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.mds.data;

import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Regression coverage for matching HRM category counts.
 *
 * @since 2026-09-16
 */
@Tag("unit")
class CategoryDataHrmUnitTest extends CarlosUnitTestBase {
    private final EntityManagerFactory factory = mock(EntityManagerFactory.class);
    private final EntityManager manager = mock(EntityManager.class);
    private final Query query = mock(Query.class);

    @BeforeEach
    void registerInboxServices() {
        registerMock(EntityManagerFactory.class, factory);
        var preferences = mock(SystemPreferencesDao.class);
        registerMock(InboxDateSearchTypeResolver.class, new InboxDateSearchTypeResolver(preferences));
        registerMock(InboxDateSearchService.class, new InboxDateSearchService(preferences));
        when(manager.createNativeQuery(anyString(), eq(Tuple.class))).thenReturn(query);
        var dao = new InboxCategoryDao();
        ReflectionTestUtils.setField(dao, "entityManager", manager);
        registerMock(InboxCategoryDao.class, dao);
    }

    @AfterEach
    void verifyPersistenceContextOwnership() {
        // The DAO borrows Spring's persistence context, even if a count fails (#7643).
        verifyNoInteractions(factory);
        verify(manager, never()).close();
    }

    @Test
    void shouldPropagateFailure_whenMatchedHrmQueryFails() {
        var failure = new PersistenceException("HRM query failed");
        when(query.getResultList()).thenThrow(failure);
        CategoryData data = new CategoryData("", "", "", false, true, "999998", "N", "all", null, null);

        assertThatThrownBy(data::getHRMDocumentCountForPatient)
                .isInstanceOf(SQLException.class).hasCause(failure);
    }

    @ParameterizedTest
    @CsvSource(value = {"N,0", "A,1", "F,1", "'',any", "NULL,0"}, nullValues = "NULL")
    void shouldUseSameReviewFilterForMatchedAndUnmatchedCounts_whenStatusSelected(String status, String signedOff) throws Exception {
        Tuple count = mock(Tuple.class);
        when(query.getResultList()).thenReturn(List.of(count));
        when(count.get("count")).thenReturn(3L);
        when(count.get("demographic_no", Integer.class)).thenReturn(7);
        when(count.get("first_name", String.class)).thenReturn("Synthetic");
        when(count.get("last_name", String.class)).thenReturn("Patient");
        CategoryData data = new CategoryData("", "", "", false, true, "999998", status, "all", null, null);
        assertThat(data.getHRMDocumentCountForPatient()).isEqualTo(3);
        assertThat(data.getHRMDocumentCountForUnmatched()).isEqualTo(3);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(manager, times(2)).createNativeQuery(sql.capture(), eq(Tuple.class));
        for (String statement : sql.getAllValues()) {
            assertThat(statement).contains("COUNT(DISTINCT h.id)").doesNotContain("hp.viewed");
            if ("any".equals(signedOff)) assertThat(statement).doesNotContain("hp.signedOff");
            else assertThat(statement).contains("hp.signedOff = :hrmSignedOff");
        }
        verify(query, times(2)).setParameter("hrmProviderNo", "999998");
        if ("any".equals(signedOff)) verify(query, never()).setParameter(eq("hrmSignedOff"), any());
        else verify(query, times(2)).setParameter("hrmSignedOff", Integer.parseInt(signedOff));
    }

    @Test
    void shouldLeaveOutAPatientTheUserMayNotOpen_fromTheHrmCountAndPatientList() throws Exception {
        Tuple locked = mock(Tuple.class);
        Tuple readable = mock(Tuple.class);
        when(query.getResultList()).thenReturn(List.of(locked, readable));
        when(locked.get("count")).thenReturn(3L);
        when(locked.get("demographic_no", Integer.class)).thenReturn(7);
        when(locked.get("first_name", String.class)).thenReturn("Synthetic");
        when(locked.get("last_name", String.class)).thenReturn("Locked");
        when(readable.get("count")).thenReturn(2L);
        when(readable.get("demographic_no", Integer.class)).thenReturn(8);
        when(readable.get("first_name", String.class)).thenReturn("Synthetic");
        when(readable.get("last_name", String.class)).thenReturn("Readable");
        CategoryData data = new CategoryData("", "", "", false, true, "999998", "N", "all", null, null);
        // The inbox list already leaves out a report filed to a patient the user is locked out of;
        // the sidebar must not name that patient or count the report either.
        data.setHrmPatientReadable(patient -> patient != 7);

        assertThat(data.getHRMDocumentCountForPatient()).isEqualTo(2);
        assertThat(data.getPatients()).containsOnlyKeys(8);
    }
}
