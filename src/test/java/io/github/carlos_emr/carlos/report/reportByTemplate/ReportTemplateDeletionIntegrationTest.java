/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/** Deleting a report template in the database, with a transaction of its own as in the application. */
@Tag("integration")
@Tag("report")
@Tag("delete")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReportTemplateDeletionIntegrationTest extends CarlosTestBase {

    private static final String GROUP = "FAKE group of a deleted template";

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private ReportTemplatesDao templates;
    @Autowired
    private RBTGroupDao groups;
    @Autowired
    private SecurityInfoManager rights;
    @Autowired
    private PlatformTransactionManager transactions;

    private final LoggedInInfo author = new LoggedInInfo();
    private int template;

    @BeforeEach
    void storeATemplateInAGroup() {
        ReportTemplates stored = new ReportTemplates();
        stored.setTemplateTitle("FAKE template");
        stored.setTemplateDescription("FAKE description");
        stored.setTemplateSql("SELECT 1");
        stored.setTemplateXml("<report/>");
        stored.setActive(1);
        stored.setType("");
        templates.persist(stored);
        template = stored.getId();
        for (int number : new int[] {0, template, template + 1}) {
            RBTGroup member = new RBTGroup();
            member.setGroupName(GROUP);
            member.setTemplateId(number);
            groups.persist(member);
        }
    }

    @AfterEach
    void removeTheRest() {
        groups.deleteByName(GROUP);
        if (templates.find(template) != null) {
            templates.remove((Object) template);
        }
    }

    @Test
    void shouldTakeTheTemplateOutOfItsGroups_whenItIsDeleted() {
        ReportManager manager = beans.createBean(ReportManager.class);

        assertThat(manager.deleteTemplate(String.valueOf(template), author)).isEmpty();

        assertThat(templates.find(template)).isNull();
        assertThat(groups.getByGroupName(GROUP)).extracting(RBTGroup::getTemplateId)
                .containsExactlyInAnyOrder(0, template + 1);
    }

    @Test
    void shouldKeepTheTemplateAndItsGroups_whenTheDeletionFailsHalfWay() {
        ReportTemplatesDao failing = mock(ReportTemplatesDao.class, AdditionalAnswers.delegatesTo(templates));
        doThrow(new IllegalStateException("FAKE failure")).when(failing).remove((Object) template);
        ReportManager manager = new ReportManager(failing, groups, rights, transactions);

        assertThatThrownBy(() -> manager.deleteTemplate(String.valueOf(template), author)).hasMessage("FAKE failure");

        assertThat(templates.find(template)).isNotNull();
        assertThat(groups.getByGroupName(GROUP)).extracting(RBTGroup::getTemplateId)
                .containsExactlyInAnyOrder(0, template, template + 1);
    }
}
