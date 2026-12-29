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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.SearchRefDocViewModel;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewSearchRefDocController} verifying empty search results do not fall back to {@code findAll()}
 * (#6912 MED1-D02-03).
 *
 * @since 2026-12-13
 */
@DisplayName("ViewSearchRefDocController unit tests")
@Tag("unit")
@Tag("billing")
class ViewSearchRefDocControllerUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should return empty results without calling findAll when search matches no specialists")
    void shouldReturnEmptyListWithoutFindAllFallback_whenSearchMatchesNoSpecialists() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProfessionalSpecialistDao specialistDao = mock(ProfessionalSpecialistDao.class);
        when(specialistDao.findByLastName("NoSuchSpecialist")).thenReturn(Collections.emptyList());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("submit", "Search");
        request.setParameter("search_mode", "search_name");
        request.setParameter("keyword", "NoSuchSpecialist");

        ViewSearchRefDocController action = new ViewSearchRefDocController(securityInfoManager, specialistDao);
        SearchRefDocViewModel model = action.assembleViewModel(request);

        assertThat(model.getSpecialists()).isEmpty();
        verify(specialistDao).findByLastName("NoSuchSpecialist");
        verify(specialistDao, never()).findAll();
    }

    @Test
    @DisplayName("should return empty results without calling findAll when DAO returns null for zero matches")
    void shouldReturnEmptyListWithoutFindAllFallback_whenDaoReturnsNull() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProfessionalSpecialistDao specialistDao = mock(ProfessionalSpecialistDao.class);
        when(specialistDao.findByLastName("NoSuchSpecialist")).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("submit", "Search");
        request.setParameter("search_mode", "search_name");
        request.setParameter("keyword", "NoSuchSpecialist");

        ViewSearchRefDocController action = new ViewSearchRefDocController(securityInfoManager, specialistDao);
        SearchRefDocViewModel model = action.assembleViewModel(request);

        assertThat(model.getSpecialists()).isEmpty();
        verify(specialistDao).findByLastName("NoSuchSpecialist");
        verify(specialistDao, never()).findAll();
    }

    @Test
    @DisplayName("should preserve commas in first name portion when splitting specialist search keyword")
    void shouldPreserveCommasInFirstName_whenSplittingKeyword() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProfessionalSpecialistDao specialistDao = mock(ProfessionalSpecialistDao.class);
        when(specialistDao.findByFullName(any(), any())).thenReturn(Collections.emptyList());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("submit", "Search");
        request.setParameter("search_mode", "search_name");
        request.setParameter("keyword", "Smith, John, Jr");

        ViewSearchRefDocController action = new ViewSearchRefDocController(securityInfoManager, specialistDao);
        action.assembleViewModel(request);

        verify(specialistDao).findByFullName("Smith", "John, Jr");
        verify(specialistDao, never()).findAll();
    }
}
