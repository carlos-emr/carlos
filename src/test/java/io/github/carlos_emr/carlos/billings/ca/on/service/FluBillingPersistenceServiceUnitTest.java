/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.on.web.FluBillForm;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FluBillingPersistenceService} — the atomic
 * Billing+BillingDetail persist pair. Pins:
 * <ul>
 *   <li>parent persists before child, and the FK is stamped from the
 *       generated parent id on the child</li>
 *   <li>what a form becomes, and that an incomplete one saves nothing</li>
 *   <li>a child-persist failure propagates so the @Transactional proxy can
 *       roll the parent back</li>
 * </ul>
 */
@DisplayName("FluBillingPersistenceService")
@Tag("unit")
@Tag("billing")
class FluBillingPersistenceServiceUnitTest extends CarlosUnitTestBase {

    @Mock private BillingDao billingDao;
    @Mock private BillingDetailDao billingDetailDao;

    @Mock private BillingServiceDao serviceCodes;

    private FluBillingPersistenceService svc;
    private AutoCloseable mockitoCloseable;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        svc = new FluBillingPersistenceService(billingDao, billingDetailDao, serviceCodes);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldPersistBillingThenDetailWithGeneratedFk_whenPersistFluBilling() {
        Billing billing = new Billing();
        BillingDetail detail = new BillingDetail();

        // Simulate Hibernate id-generation: Billing has no public setId, so
        // reflect onto the field directly to mimic the post-persist state.
        doAnswer(inv -> {
            assignIdField(inv.getArgument(0), 4242);
            return null;
        }).when(billingDao).persist(same(billing));

        Integer returnedId = svc.persistFluBilling(billing, detail);

        assertThat(returnedId).isEqualTo(4242);
        // FK stamped from the parent's generated id BEFORE the detail persist.
        assertThat(detail.getBillingNo()).isEqualTo(4242);
        InOrder order = inOrder(billingDao, billingDetailDao);
        order.verify(billingDao).persist(same(billing));
        order.verify(billingDetailDao).persist(same(detail));
    }

    @Test
    void shouldPropagate_whenDetailPersistThrows() {
        Billing billing = new Billing();
        BillingDetail detail = new BillingDetail();
        doAnswer(inv -> {
            assignIdField(inv.getArgument(0), 7);
            return null;
        }).when(billingDao).persist(same(billing));
        doThrow(new RuntimeException("detail-fail"))
                .when(billingDetailDao).persist(same(detail));

        assertThatThrownBy(() -> svc.persistFluBilling(billing, detail))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("detail-fail");

        // Parent persist DID happen — Spring's @Transactional rolls it back, NOT the service.
        verify(billingDao).persist(same(billing));
    }

    private static void assignIdField(Object entity, int id) {
        try {
            java.lang.reflect.Field f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Billing.id field structure changed?", e);
        }
    }

    private static final Map<String, Object> SENT = Map.ofEntries(Map.entry("functionid", 101),
            Map.entry("svcCode", "G590A"), Map.entry("dxCode", "896"), Map.entry("providers", "123456##999998"),
            Map.entry("clinicNo", 1), Map.entry("appointment_no", 0), Map.entry("apptDate", "2026-10-05"),
            Map.entry("docdate", "2026-10-06"), Map.entry("start_time", "09:15"), Map.entry("xml_billtype", "O"),
            Map.entry("xml_visittype", "00"), Map.entry("demo_name", "FAKE,Patient"), Map.entry("demo_sex", "F"),
            Map.entry("rd", "FAKE <Smith> & \"O'Neil\""), Map.entry("rdohip", "654321"));

    private static FluBillForm form(String... changes) {
        Map<String, Object> values = new HashMap<>(SENT);
        for (int i = 0; i < changes.length; i += 2) {
            values.put(changes[i], changes[i + 1]);
        }
        return Forms.of(FluBillForm.class, values);
    }

    private void storeFee(String... values) {
        List<BillingService> fees = new ArrayList<>();
        for (String value : values) {
            BillingService fee = new BillingService();
            fee.setValue(value);
            fee.setDescription("FAKE flu shot");
            fees.add(fee);
        }
        when(serviceCodes.findByServiceCode("G590A")).thenReturn(fees);
        doAnswer(call -> {
            assignIdField(call.getArgument(0), 4242);
            return null;
        }).when(billingDao).persist(any());
    }

    @Test
    void shouldSaveTheBillWithItsService_forACompleteForm() {
        storeFee("12.34");

        assertThat(svc.save(form(), "999998")).isTrue();

        ArgumentCaptor<Billing> bill = ArgumentCaptor.forClass(Billing.class);
        ArgumentCaptor<BillingDetail> detail = ArgumentCaptor.forClass(BillingDetail.class);
        verify(billingDao).persist(bill.capture());
        verify(billingDetailDao).persist(detail.capture());
        assertThat(bill.getValue()).satisfies(saved -> {
            assertThat(saved.getDemographicNo()).isEqualTo(101);
            assertThat(saved.getClinicNo()).isEqualTo(1);
            assertThat(saved.getAppointmentNo()).isZero();
            assertThat(saved.getProviderNo()).isEqualTo("999998");
            assertThat(saved.getProviderOhipNo()).isEqualTo("123456");
            assertThat(saved.getCreator()).isEqualTo("999998");
            assertThat(saved.getTotal()).isEqualTo("12.34");
            assertThat(saved.getStatus()).isEqualTo("O");
            assertThat(saved.getVisitType()).isEqualTo("00");
            assertThat(saved.getOrganizationSpecCode()).isEqualTo("V03G");
            assertThat(saved.getBillingDate()).isEqualTo(java.sql.Date.valueOf("2026-10-05"));
            assertThat(saved.getUpdateDate()).isEqualTo(java.sql.Date.valueOf("2026-10-06"));
            assertThat(saved.getContent()).isEqualTo("<rdohip>654321</rdohip>"
                    + "<rd>FAKE &lt;Smith&gt; &amp; &quot;O&apos;Neil&quot;</rd><hctype>ON</hctype>"
                    + "<demosex>F</demosex><specialty>flu</specialty>");
        });
        assertThat(detail.getValue()).satisfies(saved -> {
            assertThat(saved.getServiceCode()).isEqualTo("G590A");
            assertThat(saved.getServiceDesc()).isEqualTo("FAKE flu shot");
            assertThat(saved.getBillingAmount()).isEqualTo("1234");
            assertThat(saved.getBillingUnit()).isEqualTo("1");
            assertThat(saved.getDiagnosticCode()).isEqualTo("896");
            assertThat(saved.getStatus()).isEqualTo("O");
        });
    }

    @Test
    void shouldReadTheWordNullAsNothing_forTheReferralAndTheProvince() {
        storeFee("12.34");

        svc.save(form("rd", "null", "rdohip", "null", "demo_hctype", "null", "demo_sex", null), "999998");

        ArgumentCaptor<Billing> bill = ArgumentCaptor.forClass(Billing.class);
        verify(billingDao).persist(bill.capture());
        assertThat(bill.getValue().getContent()).isEqualTo("<rdohip>000000</rdohip><rd></rd><hctype>ON</hctype>"
                + "<demosex></demosex><specialty>flu</specialty>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123456", "123456##", "AB##CDEFGH", "12345##999998"})
    void shouldSaveNothing_whenNoProviderIsChosen(String providers) {
        storeFee("12.34");

        assertThat(svc.save(form("providers", providers), "999998")).isFalse();

        verifyNoInteractions(billingDao, billingDetailDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"functionid", "clinicNo", "appointment_no", "providers"})
    void shouldSaveNothing_whenAValueIsMissing(String missing) {
        storeFee("12.34");

        assertThat(svc.save(form(missing, null), "999998")).isFalse();

        verifyNoInteractions(billingDao, billingDetailDao);
    }

    @Test
    void shouldSaveNothing_whenTheFeeIsUnclear() {
        assertThat(svc.save(form(), "999998")).as("no row").isFalse();
        storeFee("12.34", "56.78");
        assertThat(svc.save(form(), "999998")).as("two rows").isFalse();
        storeFee("12");
        assertThat(svc.save(form(), "999998")).as("no cents").isFalse();
        storeFee((String) null);
        assertThat(svc.save(form(), "999998")).as("no amount").isFalse();

        verifyNoInteractions(billingDao, billingDetailDao);
    }

    @Test
    void shouldPropagate_whenParentPersistThrows() {
        Billing billing = new Billing();
        BillingDetail detail = new BillingDetail();
        doThrow(new RuntimeException("parent-fail"))
                .when(billingDao).persist(same(billing));

        assertThatThrownBy(() -> svc.persistFluBilling(billing, detail))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("parent-fail");

        verify(billingDetailDao, never()).persist(same(detail));
    }
}
