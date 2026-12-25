/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests covering the Wave 2b/3 batch DAO queries and optimized lookups:
 * {@link DemographicCustDao#findByDemographicNos}, {@link EFormDataDao#findLatestShowLatestFormOnlyIds},
 * {@link MeasurementDao#findLatestByDemographicId}, and {@link OscarLogDao#hasRead}.
 *
 * @since 2026-12-24
 */
@DisplayName("Wave 2b/3 batch DAO and sargable lookup integration")
@Tag("integration")
@Tag("dao")
@Transactional
class BatchDaoAndSargableLookupIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicCustDao demographicCustDao;

    @Autowired
    private EFormDataDao eFormDataDao;

    @Autowired
    private MeasurementDao measurementDao;

    @Autowired
    private OscarLogDao oscarLogDao;

    @Test
    @DisplayName("should batch-load DemographicCust rows by demographic numbers")
    void shouldBatchLoadDemographicCust_byDemographicNos() {
        int demo1 = 910101;
        int demo2 = 910102;
        DemographicCust c1 = new DemographicCust();
        c1.setId(demo1);
        c1.setNurse("990001");
        demographicCustDao.persist(c1);

        DemographicCust c2 = new DemographicCust();
        c2.setId(demo2);
        c2.setResident("990002");
        demographicCustDao.persist(c2);
        demographicCustDao.flush();

        Map<Integer, DemographicCust> rows = demographicCustDao.findByDemographicNos(List.of(demo1, demo2, 910199));
        assertThat(rows).containsOnlyKeys(demo1, demo2);
        assertThat(demographicCustDao.findByDemographicNos(List.of())).isEmpty();
    }

    @Test
    @DisplayName("should return only latest winning fdid per template for showLatestFormOnly eForms")
    void shouldReturnLatestWinningFdids_forShowLatestFormOnlyEForms() {
        int demoNo = 910201;
        Date older = new Date(1_700_000_000_000L);
        Date newer = new Date(1_710_000_000_000L);

        EFormData oldForm = new EFormData();
        oldForm.setFormId(77);
        oldForm.setDemographicId(demoNo);
        oldForm.setFormName("FAKE Form");
        oldForm.setSubject("older");
        oldForm.setFormDate(older);
        oldForm.setFormTime(older);
        oldForm.setCurrent(true);
        oldForm.setShowLatestFormOnly(true);
        oldForm.setFormData("<html>old</html>");
        oldForm.setProviderNo("999998");
        eFormDataDao.persist(oldForm);

        EFormData newForm = new EFormData();
        newForm.setFormId(77);
        newForm.setDemographicId(demoNo);
        newForm.setFormName("FAKE Form");
        newForm.setSubject("newer");
        newForm.setFormDate(newer);
        newForm.setFormTime(newer);
        newForm.setCurrent(true);
        newForm.setShowLatestFormOnly(true);
        newForm.setFormData("<html>new</html>");
        newForm.setProviderNo("999998");
        eFormDataDao.persist(newForm);

        EFormData trailingOlderForm = new EFormData();
        trailingOlderForm.setFormId(77);
        trailingOlderForm.setDemographicId(demoNo);
        trailingOlderForm.setFormName("FAKE Form");
        trailingOlderForm.setSubject("trailing-older");
        trailingOlderForm.setFormDate(older);
        trailingOlderForm.setFormTime(older);
        trailingOlderForm.setCurrent(true);
        trailingOlderForm.setShowLatestFormOnly(true);
        trailingOlderForm.setFormData("<html>older-2</html>");
        trailingOlderForm.setProviderNo("999998");
        eFormDataDao.persist(trailingOlderForm);

        EFormData normalForm = new EFormData();
        normalForm.setFormId(88);
        normalForm.setDemographicId(demoNo);
        normalForm.setFormName("FAKE Normal");
        normalForm.setSubject("normal");
        normalForm.setFormDate(newer);
        normalForm.setFormTime(newer);
        normalForm.setCurrent(true);
        normalForm.setShowLatestFormOnly(false);
        normalForm.setFormData("<html>normal</html>");
        normalForm.setProviderNo("999998");
        eFormDataDao.persist(normalForm);
        eFormDataDao.flush();

        Set<Integer> winningIds = eFormDataDao.findLatestShowLatestFormOnlyIds(demoNo);
        assertThat(winningIds).containsExactly(newForm.getId());
        assertThat(eFormDataDao.findLatestShowLatestFormOnlyIds(null)).isEmpty();
    }

    @Test
    @DisplayName("should return single newest measurement per type using chart ordering")
    void shouldReturnNewestMeasurementPerType_forDemographicId() {
        int demoNo = 910301;
        Date t1 = new Date(1_700_000_000_000L);
        Date t2 = new Date(1_710_000_000_000L);

        Measurement bpOld = new Measurement();
        bpOld.setDemographicId(demoNo);
        bpOld.setType("BP");
        bpOld.setDataField("120/80");
        bpOld.setDateObserved(t1);
        bpOld.setProviderNo("999998");
        measurementDao.persist(bpOld);

        Measurement bpNew = new Measurement();
        bpNew.setDemographicId(demoNo);
        bpNew.setType("BP");
        bpNew.setDataField("118/76");
        bpNew.setDateObserved(t2);
        bpNew.setProviderNo("999998");
        measurementDao.persist(bpNew);

        Measurement wt = new Measurement();
        wt.setDemographicId(demoNo);
        wt.setType("WT");
        wt.setDataField("70");
        wt.setDateObserved(t1);
        wt.setProviderNo("999998");
        measurementDao.persist(wt);
        measurementDao.flush();

        Map<String, Measurement> latest = measurementDao.findLatestByDemographicId(demoNo);
        assertThat(latest).containsOnlyKeys("BP", "WT");
        assertThat(latest.get("BP").getDataField()).isEqualTo("118/76");
        assertThat(latest.get("WT").getDataField()).isEqualTo("70");
        assertThat(measurementDao.findLatestByDemographicId(null)).isEmpty();
    }

    @Test
    @DisplayName("should return empty defaults from EFormDataDao and MeasurementDao batch interface methods")
    void shouldReturnEmptyDefaults_forBatchDaoInterfaceMethods() {
        EFormDataDao defaultEFormDao = (EFormDataDao) java.lang.reflect.Proxy.newProxyInstance(
                EFormDataDao.class.getClassLoader(),
                new Class<?>[]{EFormDataDao.class},
                (proxy, method, args) -> java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args));
        assertThat(defaultEFormDao.findLatestShowLatestFormOnlyIds(101)).isEmpty();

        MeasurementDao defaultMeasurementDao = (MeasurementDao) java.lang.reflect.Proxy.newProxyInstance(
                MeasurementDao.class.getClassLoader(),
                new Class<?>[]{MeasurementDao.class},
                (proxy, method, args) -> java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args));
        assertThat(defaultMeasurementDao.findLatestByDemographicId(101)).isEmpty();
    }

    @Test
    @DisplayName("should return true for existing read log entry and false otherwise via hasRead")
    void shouldDetectReadEntry_viaOptimizedHasReadQuery() {
        OscarLog entry = new OscarLog();
        entry.setAction("read");
        entry.setProviderNo("999055");
        entry.setContent("lab");
        entry.setContentId("887766");
        oscarLogDao.persist(entry);
        oscarLogDao.flush();

        assertThat(oscarLogDao.hasRead("999055", "lab", "887766")).isTrue();
        assertThat(oscarLogDao.hasRead("999055", "lab", "000000")).isFalse();
    }
}
