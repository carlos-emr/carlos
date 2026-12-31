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

import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd10Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.IchppccodeDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.SnomedCoreDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService.Result;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The dates themselves are in {@link DxRegistryStartDateIntegrationTest}. */
@DisplayName("Disease registry of a patient")
@Tag("unit")
@Tag("dxresearch")
class DxRegistryServiceUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 12345;

    private final DxresearchDAO diagnoses = mock(DxresearchDAO.class);
    private final PartialDateDao dates = mock(PartialDateDao.class);
    private final Icd9Dao icd9 = mock(Icd9Dao.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final DxRegistryService registry = new DxRegistryService(diagnoses, new CodeSystemDaoResolver(icd9,
            mock(Icd10Dao.class), mock(IchppccodeDao.class), mock(DiagnosticCodeDao.class), mock(SnomedCoreDao.class)), dates);

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(icd9.findByCode("250")).thenReturn(new Icd9());
    }

    /** Diagnosis 11 of a patient. */
    private Dxresearch stored(int patient, char status) {
        Dxresearch diagnosis = new Dxresearch();
        diagnosis.setDxresearchNo(11);
        diagnosis.setDemographicNo(patient);
        diagnosis.setStatus(status);
        when(diagnoses.findForUpdate(11)).thenReturn(diagnosis);
        return diagnosis;
    }

    @Test
    void shouldAddAnActiveDiagnosisAndItsAuditEntry_forACodeThatExists() {
        doAnswer(added -> {
            added.<Dxresearch>getArgument(0).setDxresearchNo(501);
            return null;
        }).when(diagnoses).persist(any());

        assertThat(registry.add(user, PATIENT, "icd9", "250")).isTrue();

        ArgumentCaptor<Dxresearch> added = ArgumentCaptor.forClass(Dxresearch.class);
        verify(diagnoses).persist(added.capture());
        assertThat(added.getValue()).extracting(Dxresearch::getDemographicNo, Dxresearch::getCodingSystem,
                        Dxresearch::getDxresearchCode, Dxresearch::getStatus, Dxresearch::getProviderNo)
                .containsExactly(PATIENT, "icd9", "250", 'A', "999998");
        logActionMock.verify(() -> LogAction.addLogStrict(user, LogConst.ADD, "DX", "501", "12345", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @CsvSource({"icd9, NO-SUCH-CODE", "no-such-system, 250"})
    void shouldAddNothing_whenTheCodingSystemHasNoSuchCode(String codingSystem, String code) {
        assertThat(registry.add(user, PATIENT, codingSystem, code)).isFalse();

        verify(diagnoses, never()).persist(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldMakeAResolvedDiagnosisActiveAgain_whenItsCodeIsAdded() {
        Dxresearch resolved = stored(PATIENT, 'C');
        when(diagnoses.findByDemographicNoResearchCodeAndCodingSystem(PATIENT, "250", "icd9")).thenReturn(List.of(resolved));

        assertThat(registry.add(user, PATIENT, "icd9", "250")).isTrue();

        assertThat(resolved.getStatus()).isEqualTo('A');
        verify(diagnoses).merge(resolved);
        verify(diagnoses, never()).persist(any());
        logActionMock.verify(() -> LogAction.addLogStrict(user, LogConst.UPDATE, "DX", "11", "12345", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldRecordOnlyWhatWasAdded_whenAPatientHasTheActiveDiagnosis() {
        doAnswer(added -> {
            added.<Dxresearch>getArgument(0).setDxresearchNo(501);
            return 501;
        }).doReturn(null).when(diagnoses).persistActiveIfAbsent(any());

        assertThat(registry.addUnlessActive(user, PATIENT, "icd9", "250")).isTrue();
        assertThat(registry.addUnlessActive(user, PATIENT, "icd9", "250")).isFalse();

        logActionMock.verify(() -> LogAction.addLogStrict(user, LogConst.ADD, "DX", "501", "12345", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @CsvSource({"C, C", "D, D", "'', A"})
    void shouldStoreTheStatusAndAnAuditEntry_forAChange(String status, char expected) {
        Dxresearch diagnosis = stored(PATIENT, 'A');

        assertThat(registry.change(user, PATIENT, 11, status, "")).isEqualTo(Result.SAVED);

        assertThat(diagnosis.getStatus()).isEqualTo(expected);
        verify(diagnoses).merge(diagnosis);
        logActionMock.verify(() -> LogAction.addLogStrict(user, LogConst.UPDATE, "DX", "11", "12345", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldLeaveTheDiagnosisOfAnotherPatient_whenItsNumberIsSent() {
        Dxresearch diagnosis = stored(67890, 'A');

        assertThat(registry.change(user, PATIENT, 11, "D", "2019")).isEqualTo(Result.NOT_FOUND);

        assertThat(diagnosis.getStatus()).isEqualTo('A');
        verify(diagnoses, never()).merge(any());
        verifyNoInteractions(dates);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRollBackTheChange_whenItsAuditEntryCannotBeWritten() {
        stored(PATIENT, 'A');
        logActionMock.when(() -> LogAction.addLogStrict(user, LogConst.UPDATE, "DX", "11", "12345", null))
                .thenThrow(new IllegalStateException("FAKE failure of the audit log"));
        RecordingTransactionManager transactions = new RecordingTransactionManager();
        ProxyFactory transactional = new ProxyFactory(registry);
        transactional.setProxyTargetClass(true);
        transactional.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));

        assertThatThrownBy(() -> ((DxRegistryService) transactional.getProxy()).change(user, PATIENT, 11, "C", ""))
                .isInstanceOf(IllegalStateException.class);

        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }
}
