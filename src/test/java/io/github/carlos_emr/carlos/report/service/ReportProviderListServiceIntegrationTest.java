/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService.Member;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** The list of a report is replaced as a whole. The service has its own transactions here, as in the application. */
@Tag("integration")
@Tag("report")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReportProviderListServiceIntegrationTest extends CarlosTestBase {

    private static final String REPORT = "FAKE visitreport";
    private static final String OTHER = "FAKE billingreport";

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private ReportProviderDao providers;
    private ReportProviderListService lists;

    @BeforeEach
    void storeTwoLists() {
        lists = beans.createBean(ReportProviderListService.class);
        lists.replace(REPORT, List.of(new Member("999998", "A"), new Member("999997", "B")));
        lists.replace(OTHER, List.of(new Member("999998", "A")));
    }

    @AfterEach
    void removeTheLists() {
        lists.replace(REPORT, List.of());
        lists.replace(OTHER, List.of());
    }

    @Test
    void shouldReplaceTheListOfTheReport_andLeaveTheOthers() {
        lists.replace(REPORT, List.of(new Member("999997", "C")));

        assertThat(stored(REPORT)).containsExactly("999997|C|A");
        assertThat(stored(OTHER)).containsExactly("999998|A|A");
    }

    private List<String> stored(String report) {
        return providers.findByAction(report).stream()
                .map((ReportProvider p) -> p.getProviderNo() + "|" + p.getTeam() + "|" + p.getStatus()).toList();
    }
}
