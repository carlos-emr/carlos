/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.PMmodule.service;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("pmmodule")
@DisplayName("PMmodule client contact properties")
class ClientManagerImplPhoneUnitTest extends CarlosUnitTestBase {
    private final DemographicDao patients = mock(DemographicDao.class);
    private final DemographicExtDao extras = mock(DemographicExtDao.class);
    private final ClientManagerImpl manager = new ClientManagerImpl();
    private PhoneOriginalDao originals;

    @BeforeEach
    void setUp() {
        manager.setDemographicDao(patients);
        manager.setDemographicExtDao(extras);
        originals = createAndRegisterMock(PhoneOriginalDao.class);
        when(patients.findForUpdate(42)).thenReturn(new Demographic());
        // As with an IDENTITY insert, the new physical row has its id before the archive write.
        when(extras.saveEntity(any(DemographicExt.class))).thenAnswer(call -> {
            DemographicExt row = call.getArgument(0);
            if (row.getId() == null) row.setId(73);
            return row;
        });
    }

    @Test
    void shouldRecordTheAssignedRowId_whenSavingANewCellWithATypo() {
        manager.saveDemographicExt(42, "demo_cell", "604=555-0123");

        var created = ArgumentCaptor.forClass(DemographicExt.class);
        var writes = inOrder(patients, extras, originals);
        writes.verify(patients).findForUpdate(42);
        writes.verify(extras).getDemographicExt(42, "demo_cell");
        writes.verify(extras).saveEntity(created.capture());
        assertThat(created.getValue().getDemographicNo()).isEqualTo(42);
        assertThat(created.getValue().getKey()).isEqualTo("demo_cell");
        assertThat(created.getValue().storedValue()).isEqualTo("+16045550123");
        writes.verify(originals).save(argThat(rows -> rows.size() == 1
                && "73".equals(rows.getFirst().rowKey()) && "604=555-0123".equals(rows.getFirst().before())
                && "+16045550123".equals(rows.getFirst().after()) && "A".equals(rows.getFirst().fix())), eq("73"));
    }

    @Test
    void shouldSkipAnEquivalentCell_whenSavingADifferentDisplayFormat() {
        var existing = new DemographicExt(7, "old", 42, "demo_cell", "+16045550123");
        when(extras.getDemographicExt(42, "demo_cell")).thenReturn(existing);

        manager.saveDemographicExt(42, "demo_cell", "(604) 555-0123");

        verify(extras, never()).saveEntity(any());
        verifyNoInteractions(originals);
        assertThat(existing.storedValue()).isEqualTo("+16045550123");
    }

    @Test
    void shouldClearTheCellPreferenceAndKeepTheComment_whenReplacingACellWithText() {
        var cell = new DemographicExt(7, "old", 42, "demo_cell", "+16045550123");
        var preference = new DemographicExt(8, "old", 42, "phone_preference", "cell");
        var comment = new DemographicExt(9, "old", 42, "phoneComment", "Existing");
        when(extras.getDemographicExt(42, "demo_cell")).thenReturn(cell);
        when(extras.getLatestDemographicExt(42, "phone_preference")).thenReturn(preference);
        when(extras.getLatestDemographicExt(42, "phoneComment")).thenReturn(comment);

        manager.saveDemographicExt(42, "demo_cell", "contact via office");

        assertThat(cell.storedValue()).isEmpty();
        assertThat(preference.getValue()).isEmpty();
        assertThat(comment.getValue()).isEqualTo("Existing\nCell phone: contact via office");
        verify(extras).saveEntity(cell);
        verify(extras).saveEntity(preference);
        verify(extras).saveEntity(comment);
        verify(originals).save(argThat(rows -> rows.size() == 2 && "7".equals(rows.getFirst().rowKey())
                && "9".equals(rows.getLast().rowKey()) && "Existing".equals(rows.getLast().before())
                && comment.getValue().equals(rows.getLast().after())), eq("7"));
    }

    @Test
    void shouldKeepSubmittedChanges_whenRefreshingTheSameManagedInstance() {
        var cell = new DemographicExt(7, "new", 42, "demo_cell", "416-555-0101*");
        cell.setHidden(true);
        when(extras.find(Integer.valueOf(7))).thenReturn(cell);
        doAnswer(call -> {
            cell.setProviderNo("old");
            cell.setHidden(false);
            cell.setValue("+16045550123");
            return null;
        }).when(extras).refresh(cell);

        manager.updateDemographicExt(cell);

        verify(extras).refresh(cell);
        verify(patients).findForUpdate(42);
        verify(extras).saveEntity(same(cell));
        assertThat(cell.storedValue()).isEqualTo("+14165550101");
        assertThat(cell.getProviderNo()).isEqualTo("new");
        assertThat(cell.isHidden()).isTrue();
        verify(extras).saveEntity(argThat(row -> "phone_preference".equals(row.getKey())
                && "cell".equals(row.getValue()) && "new".equals(row.getProviderNo())));
        verify(originals).save(argThat(rows -> rows.size() == 1
                && "416-555-0101*".equals(rows.getFirst().before())
                && rows.getFirst().detailJson().contains("markedPreferred")), eq("7"));
    }

    @Test
    void shouldKeepStoredWhitespace_whenADetachedUpdateChangesOnlyMetadata() {
        var current = new DemographicExt(7, "old", 42, "demo_cell", "  contact via office  ");
        when(extras.find(Integer.valueOf(7))).thenReturn(current);

        manager.updateDemographicExt(new DemographicExt(7, "new", 42, "demo_cell", "contact via office"));

        verify(extras).refresh(current);
        verify(extras).saveEntity(same(current));
        assertThat(current.storedValue()).isEqualTo("  contact via office  ");
        assertThat(current.getProviderNo()).isEqualTo("new");
        verifyNoInteractions(originals);
    }

    @Test
    void shouldSaveANewExtensionWithoutLookingUpAnId() {
        var work = new DemographicExt("new", 42, "wPhoneExt", "ext. 007");

        manager.updateDemographicExt(work);

        assertThat(work.storedValue()).isEqualTo("007");
        verify(extras, only()).saveEntity(work);
        verifyNoInteractions(originals);
    }

    @Test
    void shouldUseTheSubmittedContactKey_whenUpdatingADetachedProperty() {
        var current = new DemographicExt(7, "old", 42, "wPhoneExt", "007");
        when(extras.find(Integer.valueOf(7))).thenReturn(current);

        manager.updateDemographicExt(new DemographicExt(7, "new", 42, "hPhoneExt", "ext. 023"));

        verify(extras).saveEntity(same(current));
        assertThat(current.getKey()).isEqualTo("hPhoneExt");
        assertThat(current.storedValue()).isEqualTo("023");
        verifyNoInteractions(originals);
    }

    @Test
    void shouldRefuseAnotherPatientsRow_whenUpdatingById() {
        var other = new DemographicExt(7, "old", 43, "demo_cell", "+16045550123");
        when(extras.find(Integer.valueOf(7))).thenReturn(other);
        var submitted = new DemographicExt(7, "new", 42, "demo_cell", "416-555-0101");

        assertThatThrownBy(() -> manager.updateDemographicExt(submitted))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Different patient");

        verify(extras, never()).saveEntity(any());
        assertThat(other.storedValue()).isEqualTo("+16045550123");
        verifyNoInteractions(originals);
    }

    @Test
    void shouldRejectMissingRowsOrPatients_beforeWritingContactChanges() {
        var submitted = new DemographicExt(7, "new", 43, "demo_cell", "416-555-0101");
        assertThatThrownBy(() -> manager.updateDemographicExt(submitted))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Missing demographic extension");
        submitted.setId(null);
        assertThatThrownBy(() -> manager.updateDemographicExt(submitted))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Missing patient");
        assertThatThrownBy(() -> manager.saveDemographicExt(43, "demo_cell", "416-555-0101"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Missing patient");
        verify(extras, never()).saveEntity(any());
        verifyNoInteractions(originals);
    }

    @Test
    void shouldDelegateFreeTextAndNullValues_withoutInterpretingThemAsPhones() {
        var note = new DemographicExt(7, "old", 42, "phoneComment", "604=555-0123*");

        manager.updateDemographicExt(note);
        manager.saveDemographicExt(42, "phoneComment", note.getValue());
        manager.saveDemographicExt(42, "demo_cell", null);

        verify(extras).updateDemographicExt(note);
        verify(extras).saveDemographicExt(42, "phoneComment", "604=555-0123*");
        verify(extras).saveDemographicExt(42, "demo_cell", null);
        verify(extras, never()).saveEntity(any());
        verifyNoInteractions(originals);
    }

    @Test
    void shouldLeaveValidationOfMissingKeysToTheDao() {
        manager.saveDemographicExt(42, null, "604-555-0100");
        manager.saveDemographicExt(42, "", "604-555-0100");

        verify(extras).saveDemographicExt(42, null, "604-555-0100");
        verify(extras).saveDemographicExt(42, "", "604-555-0100");
        verifyNoInteractions(patients, originals);
    }
}
