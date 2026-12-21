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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import java.io.IOException;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Tag("unit")
@Tag("cds-export")
class CdsExportDrugReferenceLookupServiceUnitTest {
    static Hashtable<String, Object> product() {
        var component = new Hashtable<String, Object>();
        component.put("name", "Native ingredient");
        component.put("strength", "5");
        component.put("unit", "mg");
        var result = new Hashtable<String, Object>();
        result.put("regional_identifier", "00123456");
        result.put("product", "Native reference tablet");
        result.put("components", new Vector<>(List.of(component)));
        return result;
    }

    @AfterEach
    void clear() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void shouldFetchOnlyThePublicDin_withoutSendingAnyPatientOrPrescriptionData() throws Exception {
        var client = mock(RxDrugRef.class);
        when(client.getDrugByDIN("00123456", Boolean.FALSE)).thenReturn(product());
        var value = new CdsExportDrugReferenceLookupService(client).read("00123456");
        assertThat(value.din()).isEqualTo("00123456");
        assertThat(value.components().getFirst().strength()).isEqualTo("5");
        verify(client).getDrugByDIN("00123456", Boolean.FALSE);
        verifyNoMoreInteractions(client);
    }

    @Test
    void shouldReportAMismatchedOrMalformedProductAndAnUnknownDin_asNoUsableReference()
            throws Exception {
        // DrugRef's answer is reference data, not the chart: an answer the reference cannot
        // describe held the prescription's patient (CDS_EXPORT_DRUG_REFERENCE_REQUIRES_REVIEW).
        // It is now no usable reference, and the prescription is exported unqualified, as for a
        // DIN DrugRef does not know.
        var negative = new Hashtable<String, Object>();
        negative.put("name", "Native ingredient");
        negative.put("strength", -5.0d);
        negative.put("unit", "mg");
        var unnamed = new Hashtable<String, Object>();
        unnamed.put("strength", "5");
        unnamed.put("unit", "mg");
        for (var change :
                List.of(
                        Map.<String, Object>of("regional_identifier", "99999999"),
                        Map.<String, Object>of("components", "bad"),
                        Map.<String, Object>of("product", 17),
                        Map.<String, Object>of("components", new Vector<>(List.of(new Hashtable<>(Map.of(
                                "name", "Recorded ingredient", "unit", 7, "strength", "5"))))),
                        Map.<String, Object>of("components", new Vector<>(List.of(new Hashtable<>(Map.of(
                                "name", "Recorded ingredient", "unit", "mg", "strength", Boolean.TRUE))))),
                        Map.<String, Object>of("product", " "),
                        Map.<String, Object>of("components", new Vector<>(List.of(negative))),
                        Map.<String, Object>of("components", new Vector<>(List.of(unnamed))),
                        Map.<String, Object>of("components", new Vector<>(List.of("bad"))))) {
            var product = product();
            product.putAll(change);
            var client = mock(RxDrugRef.class);
            when(client.getDrugByDIN("00123456", Boolean.FALSE)).thenReturn(product);
            assertThat(new CdsExportDrugReferenceLookupService(client).read("00123456"))
                    .as(change.keySet().toString())
                    .isNull();
        }
        // A21: DrugRef answers a DIN it no longer holds with no product (RxDrugRef returns null);
        // that is reported as absent, so the prescription is exported unqualified, not held.
        var missing = mock(RxDrugRef.class);
        assertThat(new CdsExportDrugReferenceLookupService(missing).read("00123456")).isNull();
    }

    @Test
    void shouldReadEveryIngredient_ofAProductWithMoreThanSixtyFourOfThem() throws Exception {
        // A product with more than 64 active ingredients (some natural and homeopathic products
        // list well over a hundred) held its prescription's patient
        // (CDS_EXPORT_DRUG_REFERENCE_REQUIRES_REVIEW). The DPD bounds no such count.
        var product = product();
        var components = new Vector<Object>();
        for (int i = 0; i < 150; i++) {
            var component = new Hashtable<String, Object>();
            component.put("name", "Ingredient " + i);
            component.put("strength", Integer.toString(i + 1));
            component.put("unit", "mg");
            components.add(component);
        }
        product.put("components", components);
        var client = mock(RxDrugRef.class);
        when(client.getDrugByDIN("00123456", Boolean.FALSE)).thenReturn(product);
        var value = new CdsExportDrugReferenceLookupService(client).read("00123456");
        assertThat(value.components()).hasSize(150);
        assertThat(value.components().getFirst().strength()).isEqualTo("1");
    }

    @Test
    void shouldPublishTextStrengthsThatAreNumbers_withoutATrailingZero() throws Exception {
        // DrugRef holds the strength as a float and sends that float's text: "250.0" for 250 mg.
        var product = product();
        var components = new java.util.Vector<java.util.Hashtable<String, Object>>();
        var component = new java.util.Hashtable<String, Object>();
        component.put("name", "AMOXICILLIN");
        component.put("unit", "MG");
        component.put("strength", "250.0");
        components.add(component);
        product.put("components", components);
        var client = mock(RxDrugRef.class);
        when(client.getDrugByDIN("00123456", Boolean.FALSE)).thenReturn(product);

        var value = new CdsExportDrugReferenceLookupService(client).read("00123456");

        assertThat(value.components().getFirst().strength()).isEqualTo("250");
        assertThat(CdsExportDrugReferenceLookupService.strength("500.0")).isEqualTo("500");
        assertThat(CdsExportDrugReferenceLookupService.strength("1.0E7")).isEqualTo("10000000");
        assertThat(CdsExportDrugReferenceLookupService.strength("0.5")).isEqualTo("0.5");
        assertThat(CdsExportDrugReferenceLookupService.strength("5")).isEqualTo("5");
        // A number is the same number as text or as a double: a negative strength is no usable
        // reference either way. Text that is not a number is kept, whatever it starts with.
        assertThat(CdsExportDrugReferenceLookupService.strength("-1.5")).isNull();
        assertThat(CdsExportDrugReferenceLookupService.strength("-250.0")).isNull();
        assertThat(CdsExportDrugReferenceLookupService.strength("-1E100")).isNull();
        assertThat(CdsExportDrugReferenceLookupService.strength("-0.0")).isEqualTo("0");
        assertThat(CdsExportDrugReferenceLookupService.strength("- as directed")).isEqualTo("- as directed");
    }

    @Test
    void shouldPublishNumericStrengthsAsExactPlainDecimals_withoutATrailingZero() throws Exception {
        assertThat(CdsExportDrugReferenceLookupService.strength(500.0d)).isEqualTo("500");
        assertThat(CdsExportDrugReferenceLookupService.strength(1.0E7d)).isEqualTo("10000000");
        assertThat(CdsExportDrugReferenceLookupService.strength(0.125d)).isEqualTo("0.125");
        assertThat(CdsExportDrugReferenceLookupService.strength(0.0d)).isEqualTo("0");
        assertThat(CdsExportDrugReferenceLookupService.strength("2.5 mg/mL")).isEqualTo("2.5 mg/mL");
        // No ingredient has a negative or non-finite strength: no usable reference.
        assertThat(CdsExportDrugReferenceLookupService.strength(Double.NaN)).isNull();
        for (String invalid : java.util.List.of("NaN", "Infinity", "-Infinity", "-1E9999999999")) {
            assertThat(CdsExportDrugReferenceLookupService.strength(invalid)).isNull();
        }
        assertThat(CdsExportDrugReferenceLookupService.strength(-1.5d)).isNull();
        assertThat(CdsExportDrugReferenceLookupService.strength(-1E100d)).isNull();
    }

    @Test
    void shouldRefuseNetworkWorkInsideADatabaseTransaction_beforeCallingDrugRef() {
        var client = mock(RxDrugRef.class);
        var service = new CdsExportDrugReferenceLookupService(client);
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThatThrownBy(() -> service.read("00123456"))
                .hasMessage("CDS_EXPORT_REFERENCE_LOOKUP_INSIDE_TRANSACTION_REFUSED");
        TransactionSynchronizationManager.setActualTransactionActive(false);
        assertThatThrownBy(() -> service.read(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DRUG_REFERENCE_DIN_INVALID");
        assertThatThrownBy(() -> service.read("123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DRUG_REFERENCE_DIN_INVALID");
        verifyNoInteractions(client);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldPreserveCancellation_whenTheReferenceOrRequestThreadIsInterrupted(boolean clientInterrupted) throws Exception {
        var client = mock(RxDrugRef.class);
        Exception failure = clientInterrupted ? new InterruptedException() : new IOException("transport stopped");
        when(client.getDrugByDIN("00123456", Boolean.FALSE)).thenThrow(failure);
        var service = new CdsExportDrugReferenceLookupService(client);
        try {
            if (!clientInterrupted) Thread.currentThread().interrupt();
            assertThatThrownBy(() -> service.read("00123456")).isInstanceOf(java.util.concurrent.CancellationException.class)
                    .hasMessage("CDS_EXPORT_REFERENCE_LOOKUP_INTERRUPTED");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldSurfaceReferenceServiceFailures_withoutSourceExceptionMessages() throws Exception {
        var client = mock(RxDrugRef.class);
        when(client.getDrugByDIN("00123456", Boolean.FALSE))
                .thenThrow(new IllegalStateException("private endpoint"));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(CdsExportDrugReferenceLookupService.class)) {
            assertThatThrownBy(() -> new CdsExportDrugReferenceLookupService(client).read("00123456"))
                    .hasMessage("CDS_EXPORT_DRUG_REFERENCE_UNAVAILABLE")
                    .hasNoCause();
            assertThat(String.join("\n", logs.messages())).contains("IllegalStateException")
                    .doesNotContain("private endpoint", "00123456");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }
}
