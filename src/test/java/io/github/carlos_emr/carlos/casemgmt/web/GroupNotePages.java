/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** The group note window for tests with a database: its saves run in the transactions that the persister declares. */
final class GroupNotePages {

    private GroupNotePages() {
    }

    static GroupNoteSelectController controller(PlatformTransactionManager transactions, SecurityInfoManager security,
            CaseManagementManager notes, DemographicDao demographics, GroupNoteDao links, SystemPreferencesDao preferences) {
        ProxyFactory persister = new ProxyFactory(new GroupNotePersister(links, demographics, security, notes));
        persister.setProxyTargetClass(true);
        persister.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return new GroupNoteSelectController(security, notes, demographics, links, preferences,
                (GroupNotePersister) persister.getProxy());
    }
}
