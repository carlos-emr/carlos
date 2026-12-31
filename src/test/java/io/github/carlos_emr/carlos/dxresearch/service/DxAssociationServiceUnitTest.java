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
package io.github.carlos_emr.carlos.dxresearch.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Taking stored associations away and the audit entry about it are one change: both are stored, or neither. */
@Tag("unit")
@Tag("dxresearch")
class DxAssociationServiceUnitTest extends CarlosUnitTestBase {

    private static final String TITLES = "Issue Type,Issue,Registry Type,Registry\n";
    private static final String TWO_ASSOCIATIONS = TITLES + "icd10,FAKE1,icd9,250\nonly,three,values\nicd10,FAKE2,icd9,401\n";

    private final DxDao associations = mock(DxDao.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private DxAssociationService service;

    @BeforeEach
    void setUp() {
        ProxyFactory transactional = new ProxyFactory(new DxAssociationService(associations));
        transactional.setProxyTargetClass(true);
        transactional.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        service = (DxAssociationService) transactional.getProxy();
        when(associations.removeAssociations()).thenReturn(7);
    }

    @Test
    void shouldRecordHowManyWereRemovedAndStored_whenAFileReplacesTheList() throws IOException {
        assertThat(service.importFrom(user, file(TWO_ASSOCIATIONS), true)).isEqualTo(2);

        logActionMock.verify(() -> LogAction.addLogStrict(user, LogConst.UPDATE, "DxAssociation", null, null,
                "replace removed=7 imported=2"));
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldStoreNothing_whenTheReplacementCannotBeRecorded() {
        failToRecord(LogConst.UPDATE, "replace removed=7 imported=2");

        assertThatThrownBy(() -> service.importFrom(user, file(TWO_ASSOCIATIONS), true))
                .isInstanceOf(IllegalStateException.class);

        assertRolledBack();
    }

    @Test
    void shouldKeepTheStoredList_whenTheFileHasNoAssociation() throws IOException {
        assertThat(service.importFrom(user, file(TITLES + "icd10;FAKE1;icd9;250\n"), true)).isZero();

        verify(associations, never()).removeAssociations();
        verify(associations, never()).persist(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRemoveNothing_whenClearingCannotBeRecorded() {
        failToRecord(LogConst.DELETE, "clear removed=7");

        assertThatThrownBy(() -> service.clear(user)).isInstanceOf(IllegalStateException.class);

        assertRolledBack();
    }

    private void failToRecord(String action, String what) {
        logActionMock.when(() -> LogAction.addLogStrict(user, action, "DxAssociation", null, null, what))
                .thenThrow(new IllegalStateException("FAKE failure of the audit log"));
    }

    private void assertRolledBack() {
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    private static InputStream file(String csv) {
        return new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8));
    }
}
