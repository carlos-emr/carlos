/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.service;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the categories of hospital reports, and the mappings that say which reports of a hospital belong to them.
 *
 * @since 2026-12-29
 */
@Service
@Transactional
public class HrmCategoryService {

    private final HRMCategoryDao categories;
    private final HrmFacilitySubClassRuleRepository mappings;

    public HrmCategoryService(HRMCategoryDao categories, HrmFacilitySubClassRuleRepository mappings) {
        this.categories = categories;
        this.mappings = mappings;
    }

    /**
     * Adds a category or changes a stored one.
     *
     * @param id {@code null} for a new category
     * @param beforeStoring runs in the transaction, before the category is stored
     * @return {@code false} if there is no category with that id
     */
    public boolean saveCategory(LoggedInInfo user, Integer id, String name, String mnemonic, String facilityId,
            Runnable beforeStoring) {
        HRMCategory category = id == null ? new HRMCategory() : categories.find(id);
        if (category == null) {
            return false;
        }
        beforeStoring.run();
        category.setCategoryName(name);
        category.setSubClassNameMnemonic(mnemonic);
        category.setSendingFacilityId(facilityId);
        if (id == null) {
            categories.persist(category);
        } else {
            categories.merge(category);
        }
        audit(user, id == null ? LogConst.ADD : LogConst.UPDATE, category.getId(), "hrm.category.save");
        return true;
    }

    /**
     * Stores a mapping, in the place of the one for the same reports of the same hospital if there is one.
     *
     * @return {@code false} if there is no category with that id
     */
    public boolean saveMapping(LoggedInInfo user, HrmFacilitySubClassRule mapping, Integer categoryId) {
        // Before the first reading: a transaction of MariaDB keeps the state that it has read first.
        categories.lockAll();
        HRMCategory category = categories.find(categoryId);
        if (category == null) {
            return false;
        }
        mapping.setHrmCategory(category);
        HrmFacilitySubClassRule stored = mappings.findExact(mapping.getClassName(), mapping.getSubClassName(),
                mapping.getSendingFacilityId(), mapping.getSubClassMnemonic());
        if (stored == null) {
            mappings.persist(mapping);
        } else {
            mapping.setId(stored.getId());
            mappings.merge(mapping);
        }
        audit(user, stored == null ? LogConst.ADD : LogConst.UPDATE, mapping.getId(), "hrm.subclass.mapping.save");
        return true;
    }

    /** @return {@code false} if there is no mapping with that id */
    public boolean deleteMapping(LoggedInInfo user, Integer id) {
        categories.lockAll();
        boolean deleted = mappings.remove(id);
        if (deleted) {
            audit(user, LogConst.DELETE, id, "hrm.subclass.mapping.delete");
        }
        return deleted;
    }

    private static void audit(LoggedInInfo user, String action, Integer id, String operation) {
        LogAction.addLogSynchronous(user, action, LogConst.CON_HRM, String.valueOf(id), null, operation);
    }
}
