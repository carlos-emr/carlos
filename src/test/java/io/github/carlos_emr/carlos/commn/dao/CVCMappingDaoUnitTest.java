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
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("prevention")
@DisplayName("CVC mappings imported under retired prevention codes")
class CVCMappingDaoUnitTest {
    private static CVCMapping mapping(String name, String code, boolean prefer) {
        CVCMapping row = new CVCMapping();
        row.setOscarName(name);
        row.setCvcSnomedId(code);
        row.setPreferCVC(prefer);
        return row;
    }

    @SuppressWarnings("unchecked")
    private static CVCMappingDao dao(List<String> names, CVCMapping... rows) {
        CVCMappingDaoImpl dao = new CVCMappingDaoImpl();
        dao.entityManager = mock(EntityManager.class);
        TypedQuery<CVCMapping> query = mock(TypedQuery.class);
        when(dao.entityManager.createQuery(anyString(), eq(CVCMapping.class))).thenReturn(query);
        when(query.setParameter("names", names)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(rows));
        return dao;
    }

    @Test
    @DisplayName("should find the original Flu mapping and preference when looking up Inf")
    void shouldFindRetiredMapping_whenLookingUpCurrentCode() {
        CVCMapping flu = mapping("Flu", "123", true);
        CVCMappingDao dao = dao(List.of("Inf", "Flu"), flu);
        assertThat(dao.findByPreventionType("Inf")).isSameAs(flu);
        assertThat(dao.findMultipleByOscarName("Flu")).containsExactly(flu);
    }

    @Test
    @DisplayName("should keep a preferred Flu alias from suppressing the configured Inf type in CDS import")
    void shouldUseOnlyConfiguredName_whenImportingCdsImmunizations() {
        CVCMapping flu = mapping("Flu", "123", true);
        CVCMappingDao dao = dao(List.of("Inf", "Flu"), flu);
        assertThat(dao.findByOscarName("Inf")).isNull();
        assertThat(dao.findByOscarName("Flu")).isSameAs(flu);
        assertThat(dao.findByPreventionType("Inf")).isSameAs(flu);
    }

    @Test
    @DisplayName("should return no mapping for missing or unknown prevention codes")
    void shouldReturnNoMapping_whenCodeIsAbsent() {
        CVCMappingDao dao = dao(List.of("Unknown"));
        assertThat(dao.findByPreventionType(null)).isNull();
        assertThat(dao.findByPreventionType("Unknown")).isNull();
        assertThat(dao.findMultipleByOscarName(null)).isEmpty();
    }

    @Test
    @DisplayName("should preserve the agreed mapping when both names have the same code and preference")
    void shouldReturnConsistentMapping_whenBothNamesAgree() {
        CVCMapping flu = mapping("Flu", "123", true);
        CVCMapping current = mapping("Inf", "123", true);
        CVCMappingDao dao = dao(List.of("Inf", "Flu"), flu, current);
        assertThat(dao.findByPreventionType("Inf")).isSameAs(current);
        assertThat(dao.findByPreventionType("Flu")).isSameAs(flu);
        assertThat(dao.findMultipleByOscarName("Inf")).containsExactly(current);
        assertThat(dao.findAmbiguousPreventionTypes()).isEmpty();
        assertThat(dao.findMultipleByOscarName("Flu")).containsExactly(flu);
        assertThat(dao.findByOscarName("Inf")).isSameAs(current);
    }

    @Test
    @DisplayName("should open the configured prevention directly for duplicate retired mappings")
    void shouldKeepOneChoice_whenOnlyRetiredRowsAgree() {
        CVCMapping first = mapping("Flu", "123", false);
        CVCMappingDao dao = dao(List.of("Inf", "Flu"), first, mapping("Flu", "123", false));
        assertThat(dao.findMultipleByOscarName("Inf")).containsExactly(first);
        assertThat(dao.findByPreventionType("Inf")).isSameAs(first);
        assertThat(dao.findByOscarName("Inf")).isNull();
    }

    @Test
    @DisplayName("should expose both options without choosing a conflicting code or preference")
    void shouldRequireDisambiguation_whenStoredNamesDisagree() {
        CVCMapping flu = mapping("Flu", "123", true);
        for (CVCMapping other : List.of(mapping("Inf", "456", true), mapping("Inf", "123", false))) {
            CVCMappingDao dao = dao(List.of("Inf", "Flu"), flu, other);
            assertThat(dao.findByPreventionType("Inf")).isNull();
            assertThat(dao.findAmbiguousPreventionTypes()).containsExactlyInAnyOrder("Inf", "Flu");
            assertThat(dao.findMultipleByOscarName("Inf")).containsExactly(flu, other);
        }
    }

    @Test
    @DisplayName("should distinguish dTap from DTaP even on a case-insensitive database")
    void shouldKeepPediatricCodeSeparate_whenCollationIgnoresCase() {
        CVCMapping pediatric = mapping("DTaP", "123", true);
        CVCMapping adult = mapping("dTap", "456", true);
        assertThat(dao(List.of("Tdap", "dTap"), pediatric, adult).findAmbiguousPreventionTypes()).isEmpty();
        assertThat(dao(List.of("Tdap", "dTap"), pediatric, adult).findByPreventionType("Tdap")).isSameAs(adult);
        assertThat(dao(List.of("DTaP"), pediatric, adult).findByPreventionType("DTaP")).isSameAs(pediatric);
    }
}
