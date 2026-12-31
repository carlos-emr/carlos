/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListUserDao;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.commn.model.QuickListUser;
import io.github.carlos_emr.carlos.dxresearch.service.DxQuickListService.Item;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.DATE;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A change to a quick list is stored whole or not at all. The test has no transaction of its own, so that the service
 * begins and ends its transactions as in the application.
 *
 * @since 2026-12-31
 */
@DisplayName("Transactions of the quick lists of the disease registry")
@Tag("integration")
@Tag("dxresearch")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DxQuickListServiceIntegrationTest extends CarlosTestBase {

    private static final String LIST = "FAKE transactions";
    private static final String USED_NAME = "FAKE trans";
    private static final String PROVIDER = "999998";
    private static final Item FIRST = new Item("icd9", "FAKE1");
    private static final Item SECOND = new Item("icd9", "FAKE2");

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private QuickListDao lists;
    @Autowired
    private QuickListUserDao uses;
    @Autowired
    private Icd9Dao codes;
    @Autowired
    private DataSource dataSource;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final List<Icd9> storedCodes = List.of(new Icd9(), new Icd9());
    private DxQuickListService quickLists;

    @BeforeEach
    void storeTwoCodes() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        JdbcTemplate synonyms = new JdbcTemplate(dataSource);
        synonyms.update("INSERT INTO Icd9Synonym (id, dxCode, patientFriendly) VALUES (990001, ?, 'FAKE')", FIRST.code());
        synonyms.update("INSERT INTO Icd9Synonym (id, dxCode, patientFriendly) VALUES (990002, ?, 'FAKE')", SECOND.code());
        storedCodes.getFirst().setIcd9(FIRST.code());
        storedCodes.getLast().setIcd9(SECOND.code());
        storedCodes.forEach(codes::persist);
        quickLists = (DxQuickListService) beans.applyBeanPostProcessorsAfterInitialization(
                new DxQuickListService(lists, uses, beans.createBean(CodeSystemDaoResolver.class)), "dxQuickListService");
    }

    @AfterEach
    void removeWhatWasStored() {
        quickLists.remove(LIST, List.of(FIRST, SECOND));
        for (String provider : List.of(PROVIDER, "999997")) {
            uses.findByNameAndProviderNo(USED_NAME, provider).forEach(use -> uses.remove(use.getId()));
        }
        storedCodes.forEach(code -> codes.remove(code.getId()));
        new JdbcTemplate(dataSource).update("DELETE FROM Icd9Synonym WHERE id IN (990001, 990002)");
    }

    @Test
    void shouldAddNothing_whenALaterDiagnosisBreaksOff() {
        List<Item> breaksOff = List.of(FIRST, new Item("FAKE system", "1"));

        assertThatThrownBy(() -> quickLists.add(user, LIST, breaksOff)).isInstanceOf(IllegalArgumentException.class);

        assertThat(stored(FIRST)).isEmpty();
    }

    @Test
    void shouldAddTheOthersAndNameTheUnknown_whenACodeDoesNotExist() {
        Item unknown = new Item("icd9", "FAKE9");

        assertThat(quickLists.add(user, LIST, List.of(FIRST, unknown, SECOND))).containsExactly(unknown);

        assertThat(stored(FIRST)).singleElement().extracting(QuickList::getCreatedByProvider).isEqualTo(PROVIDER);
        assertThat(stored(SECOND)).hasSize(1);
    }

    @Test
    void shouldRemoveNothing_whenALaterDiagnosisBreaksOff() {
        quickLists.add(user, LIST, List.of(FIRST));
        List<Item> breaksOff = Arrays.asList(FIRST, null);

        assertThatThrownBy(() -> quickLists.remove(LIST, breaksOff)).isInstanceOf(NullPointerException.class);

        assertThat(stored(FIRST)).hasSize(1);
    }

    @Test
    void shouldKeepOneUseOfAList_forEachProvider() {
        quickLists.noteUse(PROVIDER, LIST);
        quickLists.noteUse("999997", LIST);
        QuickListUser earlier = uses.findByNameAndProviderNo(USED_NAME, PROVIDER).getFirst();
        Date before = Timestamp.valueOf("2020-01-02 03:04:05");
        earlier.setLastUsed(before);
        uses.merge(earlier);

        quickLists.noteUse(PROVIDER, LIST);

        assertThat(uses.findByNameAndProviderNo(USED_NAME, PROVIDER)).singleElement()
                .extracting(QuickListUser::getLastUsed).asInstanceOf(DATE).isAfter(before);
        assertThat(uses.findByNameAndProviderNo(USED_NAME, "999997")).hasSize(1);
    }

    private List<QuickList> stored(Item item) {
        return lists.findByNameResearchCodeAndCodingSystem(LIST, item.code(), item.codingSystem());
    }
}
