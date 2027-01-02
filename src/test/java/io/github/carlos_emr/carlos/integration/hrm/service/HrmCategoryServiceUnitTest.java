/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

/**
 * Changes of the categories of hospital reports, each with its row in the audit log.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Changes of the HRM categories")
class HrmCategoryServiceUnitTest {

    private final HRMCategoryDao categories = mock(HRMCategoryDao.class);
    private final HrmFacilitySubClassRuleRepository mappings = mock(HrmFacilitySubClassRuleRepository.class);
    private final HrmCategoryService service = new HrmCategoryService(categories, mappings);
    private final LoggedInInfo user = new LoggedInInfo();
    private final Runnable storing = mock(Runnable.class);
    private final MockedStatic<LogAction> audit = mockStatic(LogAction.class);

    @AfterEach
    void close() {
        audit.close();
    }

    @Test
    void shouldAddACategory_whenNoStoredOneIsNamed() {
        doAnswer(call -> {
            call.<HRMCategory>getArgument(0).setId(12);
            return null;
        }).when(categories).persist(any(HRMCategory.class));

        assertThat(service.saveCategory(user, null, "FAKE Imaging", "DI", "FAKE-HOSP", storing)).isTrue();

        InOrder order = inOrder(storing, categories);
        order.verify(storing).run();
        order.verify(categories).persist(any(HRMCategory.class));
        verifyAudited("add", 12, "hrm.category.save");
    }

    @Test
    void shouldChangeTheStoredCategory_whenItIsNamed() {
        HRMCategory stored = category(11);
        when(categories.find(Integer.valueOf(11))).thenReturn(stored);

        assertThat(service.saveCategory(user, 11, "FAKE Imaging", null, null, storing)).isTrue();

        assertThat(stored.getCategoryName()).isEqualTo("FAKE Imaging");
        verify(categories).merge(stored);
        verifyAudited("update", 11, "hrm.category.save");
    }

    @Test
    void shouldSaveNothing_whenTheCategoryIsGone() {
        assertThat(service.saveCategory(user, 11, "FAKE Imaging", null, null, storing)).isFalse();
        assertThat(service.saveMapping(user, mapping(), 11)).isFalse();

        verifyNoInteractions(storing);
        verify(categories, never()).persist(any(HRMCategory.class));
        verify(mappings, never()).persist(any());
        verifyNothingAudited();
    }

    @Test
    void shouldAddAMapping_whenTheseReportsHaveNone() {
        HRMCategory category = category(11);
        when(categories.find(Integer.valueOf(11))).thenReturn(category);
        HrmFacilitySubClassRule mapping = mapping();
        doAnswer(_ -> {
            mapping.setId(22);
            return null;
        }).when(mappings).persist(mapping);

        assertThat(service.saveMapping(user, mapping, 11)).isTrue();

        assertThat(mapping.getHrmCategory()).isSameAs(category);
        verifyAudited("add", 22, "hrm.subclass.mapping.save");
    }

    @Test
    void shouldReplaceTheMapping_thatTheseReportsHave() {
        when(categories.find(Integer.valueOf(11))).thenReturn(category(11));
        HrmFacilitySubClassRule stored = mapping();
        stored.setId(21);
        when(mappings.findExact("Diagnostic Imaging Report", "CT", "FAKE-HOSP", "CT1")).thenReturn(stored);
        HrmFacilitySubClassRule mapping = mapping();

        assertThat(service.saveMapping(user, mapping, 11)).isTrue();

        assertThat(mapping.getId()).isEqualTo(21);
        verify(mappings).merge(mapping);
        verifyAudited("update", 21, "hrm.subclass.mapping.save");
    }

    @Test
    void shouldAuditADeletion_onlyIfThereWasSomethingToDelete() {
        assertThat(service.deleteMapping(user, 21)).isFalse();
        verifyNothingAudited();

        when(mappings.remove(21)).thenReturn(true);
        assertThat(service.deleteMapping(user, 21)).isTrue();
        verifyAudited("delete", 21, "hrm.subclass.mapping.delete");
    }

    private void verifyAudited(String action, int id, String operation) {
        audit.verify(() -> LogAction.addLogSynchronous(user, action, "hrm", String.valueOf(id), null, operation));
    }

    private void verifyNothingAudited() {
        audit.verifyNoInteractions();
    }

    private static HRMCategory category(int id) {
        HRMCategory category = new HRMCategory();
        category.setId(id);
        return category;
    }

    private static HrmFacilitySubClassRule mapping() {
        HrmFacilitySubClassRule mapping = new HrmFacilitySubClassRule();
        mapping.setClassName("Diagnostic Imaging Report");
        mapping.setSubClassName("CT");
        mapping.setSendingFacilityId("FAKE-HOSP");
        mapping.setSubClassMnemonic("CT1");
        return mapping;
    }
}
