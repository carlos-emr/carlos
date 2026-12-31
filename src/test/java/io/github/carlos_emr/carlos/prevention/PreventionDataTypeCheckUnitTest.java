/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.prevention;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link PreventionData#requirePreventionType(int, String)}, which keeps an RH edit or delete from
 * reaching another type's record (issue #4992): prevention/AddPrevention accepts the RH form's type
 * though no Preventions-page item lists it.
 *
 * @since 2026-10-22
 */
@DisplayName("PreventionData record type check")
@Tag("unit")
@Tag("prevention")
class PreventionDataTypeCheckUnitTest extends CarlosUnitTestBase {

    private PreventionDao preventionDao;
    private Object originalPreventionDao;

    @BeforeEach
    void replaceDao() {
        preventionDao = mock(PreventionDao.class);
        registerMock(PreventionDao.class, preventionDao);
        // PreventionData resolves its DAOs in its static initializer, which may run in this test.
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        originalPreventionDao = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        ReflectionTestUtils.setField(PreventionData.class, "preventionDao", preventionDao);
    }

    @AfterEach
    void restoreDao() {
        ReflectionTestUtils.setField(PreventionData.class, "preventionDao", originalPreventionDao);
    }

    private static Prevention recordOfType(String type) {
        Prevention prevention = new Prevention();
        prevention.setPreventionType(type);
        return prevention;
    }

    @Test
    void shouldPreserveUnknownStatus_whenImportedColumnsAreNullOrBlank() {
        Prevention prevention = recordOfType("RH");
        ReflectionTestUtils.setField(prevention, "id", 100);
        ReflectionTestUtils.setField(prevention, "never", null);
        prevention.setPreventionDate(new java.util.Date());
        when(preventionDao.find(100)).thenReturn(prevention);
        assertThat(PreventionData.hasUnknownStatus(101)).isFalse();
        for (Character status : new Character[]{null, ' ', '\0', '4'}) {
            ReflectionTestUtils.setField(prevention, "refused", status);
            assertThat(PreventionData.hasUnknownStatus(100)).isTrue();
            assertThat(prevention.isNever()).isFalse();
            assertThat(prevention.isRefused()).isFalse();
            var rows = PreventionData.displayRows(java.util.List.of(prevention), null, java.util.Map.of(), _ -> "");
            assertThat(rows.getFirst())
                    .containsEntry("refused", "-1").containsEntry("complete", false);
            var dto = PreventionListItemDTO.fromEntity(prevention, null);
            assertThat(dto.getRefused()).isEqualTo('?');
            assertThat(dto.isActive()).isFalse();
            var projected = new PreventionListItemDTO(100, 1, "RH", prevention.getPreventionDate(),
                    null, null, null, '0', status, null, null, null, null, false);
            assertThat(projected.getRefused()).isEqualTo('?');
            assertThat(projected.isActive()).isFalse();
        }
        for (char status = '0'; status <= '3'; status++) {
            ReflectionTestUtils.setField(prevention, "refused", status);
            assertThat(PreventionData.hasUnknownStatus(100)).isFalse();
            var dto = PreventionListItemDTO.fromEntity(prevention, null);
            assertThat(dto.getRefused()).isEqualTo(status);
            assertThat(dto.isActive()).isEqualTo(status == '0');
        }
    }

    @Test
    @DisplayName("should accept a record of the posted type")
    void shouldAccept_whenRecordIsOfPostedType() {
        when(preventionDao.find(100)).thenReturn(recordOfType("RH"));

        assertThatCode(() -> PreventionData.requirePreventionType(100, "RH")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should refuse a record of another type")
    void shouldRefuse_whenRecordIsAnotherType() {
        when(preventionDao.find(100)).thenReturn(recordOfType("Flu"));

        assertThatThrownBy(() -> PreventionData.requirePreventionType(100, "RH"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse a record that does not exist")
    void shouldRefuse_whenRecordIsMissing() {
        when(preventionDao.find(100)).thenReturn(null);

        assertThatThrownBy(() -> PreventionData.requirePreventionType(100, "RH"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse a deleted record even when its type matches")
    void shouldRefuse_whenRecordIsDeleted() {
        Prevention deleted = recordOfType("RH");
        deleted.setDeleted(true);
        when(preventionDao.find(100)).thenReturn(deleted);

        assertThatThrownBy(() -> PreventionData.requirePreventionType(100, "RH"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should return stored type and demographic id only for active records")
    void shouldReturnStoredTypeAndDemographicId_whenRecordIsActive() {
        Prevention active = recordOfType("RH");
        active.setDemographicId(42);
        when(preventionDao.find(100)).thenReturn(active);

        assertThat(PreventionData.storedPreventionType(100)).isEqualTo("RH");
        assertThat(PreventionData.storedPreventionDemographicId(100)).isEqualTo(42);
    }

    @Test
    @DisplayName("should return null for stored type and demographic id when record is missing or deleted")
    void shouldReturnNullForStoredMetadata_whenRecordIsMissingOrDeleted() {
        Prevention deleted = recordOfType("RH");
        deleted.setDemographicId(42);
        deleted.setDeleted(true);
        when(preventionDao.find(100)).thenReturn(deleted);
        when(preventionDao.find(101)).thenReturn(null);

        assertThat(PreventionData.storedPreventionType(100)).isNull();
        assertThat(PreventionData.storedPreventionDemographicId(100)).isNull();
        assertThat(PreventionData.storedPreventionType(101)).isNull();
        assertThat(PreventionData.storedPreventionDemographicId(101)).isNull();
    }
}
