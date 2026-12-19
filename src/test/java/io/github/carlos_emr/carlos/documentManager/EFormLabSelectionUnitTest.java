/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class EFormLabSelectionUnitTest {
    private final DocumentAttachmentManagerImpl manager = new DocumentAttachmentManagerImpl();
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private final EFormDataDao forms = mock(EFormDataDao.class);
    private final EFormDocsDao links = mock(EFormDocsDao.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final EFormData form = new EFormData();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(manager, "securityInfoManager", access);
        ReflectionTestUtils.setField(manager, "eFormDataDao", forms);
        ReflectionTestUtils.setField(manager, "eFormDocsDao", links);
        form.setDemographicId(123);
        form.setCurrent(true);
        when(forms.lockForAttachmentSync(66)).thenReturn(form);
        when(access.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
        when(access.hasPrivilege(user, "_eform", "r", 123)).thenReturn(true);
        when(access.hasPrivilege(user, "_lab", "r", null)).thenReturn(true);
        when(access.hasPrivilege(user, "_lab", "r", 123)).thenReturn(true);
    }

    @Test
    void shouldRejectStalePicker_whenAnotherUserHasConfirmedTheSameNumber() {
        EFormDocs confirmed = new EFormDocs(66, 77, "L", "999998");
        confirmed.setLabType("MDS");
        when(links.findByFdidIdDocTypeForUpdate(66, "L")).thenReturn(List.of(confirmed));
        assertThatThrownBy(() -> manager.requireUnchangedEFormLabs(user, 66, 123, Set.of("UNRESOLVED:77")))
                .isInstanceOf(OptimisticLockingFailureException.class);
        var locks = inOrder(forms, links);
        locks.verify(forms).lockForAttachmentSync(66);
        locks.verify(links).findByFdidIdDocTypeForUpdate(66, "L");
        locks.verifyNoMoreInteractions();
        manager.requireUnchangedEFormLabs(user, 66, 123, Set.of("MDS:77"));
    }

    @Test
    void shouldRejectStaleAddition_whenThePreviouslyEmptySelectionHasChanged() {
        manager.requireUnchangedEFormLabs(user, 66, 123, Set.of());
        EFormDocs unresolved = new EFormDocs(66, 77, "L", "999998");
        unresolved.setLabType("UNRESOLVED");
        when(links.findByFdidIdDocTypeForUpdate(66, "L")).thenReturn(List.of(unresolved));
        assertThatThrownBy(() -> manager.requireUnchangedEFormLabs(user, 66, 123, Set.of()))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @ParameterizedTest
    @CsvSource({"false,true,true", "true,false,true", "true,true,false"})
    void shouldRejectComparison_whenAccessIsDenied(boolean chart, boolean eform, boolean lab) {
        when(access.isAllowedAccessToPatientRecord(user, 123)).thenReturn(chart);
        when(access.hasPrivilege(user, "_eform", "r", 123)).thenReturn(eform);
        when(access.hasPrivilege(user, "_lab", "r", 123)).thenReturn(lab);
        assertThatThrownBy(() -> manager.requireUnchangedEFormLabs(user, 66, 123, Set.of()))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(forms, links);
    }

    @ParameterizedTest
    @CsvSource({"67,123,true", "66,456,true", "66,123,false"})
    void shouldRejectComparison_whenOriginalIsMissingReassignedOrRetired(int fdid, int patient, boolean current) {
        form.setDemographicId(patient);
        form.setCurrent(current);
        assertThatThrownBy(() -> manager.requireUnchangedEFormLabs(user, fdid, 123, Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(links);
    }
}
