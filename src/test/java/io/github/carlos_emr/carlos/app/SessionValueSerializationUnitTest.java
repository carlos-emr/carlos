/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.CsnData;
import ca.ontario.health.edt.ResourceAccess;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;

import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListUserDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.commn.model.QuickListUser;
import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBeanHandler;
import io.github.carlos_emr.carlos.providers.bean.ProviderNameBean;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Lists of definitions that pages keep in the session say that they are {@code Serializable}: each of them has to come
 * back whole, with everything it holds.
 *
 * @since 2026-12-29
 */
@Tag("unit")
class SessionValueSerializationUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldKeepTheDiagnosisQuickLists_whenCopiedBySerialization() {
        var quickLists = createAndRegisterMock(QuickListDao.class);
        var lastUsed = createAndRegisterMock(QuickListUserDao.class);
        var list = new QuickList();
        list.setQuickListName("FAKE list");
        list.setCreatedByProvider("999901");
        when(quickLists.findByCodingSystem(null)).thenReturn(List.of(list));
        when(quickLists.findResearchCodeAndCodingSystemDescriptionByCodingSystem("icd9", "FAKE list"))
                .thenReturn(List.<Object[]>of(new Object[] {"250", "FAKE diabetes"}));

        dxQuickListBeanHandler lists = SerializationUtils.clone(new dxQuickListBeanHandler("999901"));
        dxQuickListItemsHandler items = SerializationUtils.clone(new dxQuickListItemsHandler("FAKE list", "999901"));

        assertThat(lists.getLastUsedQuickList()).isEqualTo("FAKE list");
        assertThat((Object[]) lists.getDxQuickListBeanVector().toArray()).extracting("quickListName", "createdBy", "lastUsed")
                .containsExactly(tuple("FAKE list", "999901", "Selected"));
        assertThat(items.getDxQuickListItemsVector())
                .extracting(dxCodeSearchBean::getDxSearchCode, dxCodeSearchBean::getDescription, dxCodeSearchBean::getType)
                .containsExactly(tuple("250", "FAKE diabetes", "icd9"));
        verify(lastUsed).persist(any(QuickListUser.class));
        assertThat(SerializationUtils.clone(new dxQuickListBean("FAKE list")).getQuickListName()).isEqualTo("FAKE list");
        assertThat(SerializationUtils.clone(new dxResearchCodingSystem()).getCodingSystems())
                .containsExactly(new dxResearchCodingSystem().getCodingSystems());
    }

    @Test
    void shouldKeepTheStyleSheets_whenCopiedBySerialization() {
        var location = new MeasurementCSSLocation();
        location.setId(3);
        location.setLocation("FAKE.css");
        when(createAndRegisterMock(MeasurementCSSLocationDao.class).findAll()).thenReturn(new ArrayList<>(List.of(location)));

        assertThat(SerializationUtils.clone(new EctStyleSheetBeanHandler()).getStyleSheetNameVector())
                .extracting(EctStyleSheetBean::getCssId, EctStyleSheetBean::getStyleSheetName)
                .containsExactly(tuple(3, "FAKE.css"));
    }

    @Test
    void shouldKeepTheProviderNames_whenCopiedBySerialization() {
        var name = SerializationUtils.clone(new ProviderNameBean("FAKE, Provider", "999901"));

        assertThat(name.getProviderName()).isEqualTo("FAKE, Provider");
        assertThat(name.getProviderID()).isEqualTo("999901");
    }

    @Test
    void shouldKeepTheResourceTypesOfTheClaimsService_whenCopiedBySerialization() {
        var answer = new CommonResult();
        answer.setCode("IEDTS0001");
        var number = new CsnData();
        number.setSoloCsn("FAKE");
        var type = new TypeListData();
        type.setAccess(ResourceAccess.UPLOAD);
        type.setResourceType("CL");
        type.setResult(answer);
        type.getCsns().add(number);
        var types = new TypeListResult();
        types.setAuditID("FAKE-AUDIT");
        types.getData().add(type);

        assertThat(SerializationUtils.clone(types)).usingRecursiveComparison().isNotSameAs(types).isEqualTo(types);
    }
}
