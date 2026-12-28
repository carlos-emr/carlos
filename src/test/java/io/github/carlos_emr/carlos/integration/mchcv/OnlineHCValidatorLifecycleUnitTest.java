/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Licensed under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.integration.mchcv;

import ca.ontario.health.ebs.EbsFault;
import ca.ontario.health.hcv.Faultexception;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HcvResults;
import ca.ontario.health.hcv.Requests;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPFaultException;
import java.io.Closeable;
import javax.xml.namespace.QName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@Tag("unit")
@Tag("integration-ebs")
class OnlineHCValidatorLifecycleUnitTest {
    private static final String SYNTHETIC_FAULT = "Synthetic local HCV fault";

    @Test
    void shouldReleaseEachClient_whenOnlineValidationReturnsASoapFault() throws Exception {
        CarlosProperties configuration = onlineProperties();
        HCValidation first = mock(HCValidation.class, withSettings().extraInterfaces(Closeable.class));
        HCValidation second = mock(HCValidation.class, withSettings().extraInterfaces(Closeable.class));
        var fault = SOAPFactory.newInstance().createFault(SYNTHETIC_FAULT,
                new QName("http://schemas.xmlsoap.org/soap/envelope/", "Server", "s"));
        try (var properties = mockStatic(CarlosProperties.class);
             var builder = mockConstruction(EdtClientBuilder.class,
                     (mock, context) -> when(mock.build(HCValidation.class)).thenReturn(first, second))) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            HCValidator validator = HCValidationFactory.getHCValidator();
            for (var port : java.util.List.of(first, second)) {
                when(port.validate(any(Requests.class), eq("en"))).thenThrow(new SOAPFaultException(fault));
                HCValidationResult result = validator.validate("0000000000", "ZZ");
                // Code 05 would say that the number does not have ten digits.
                assertNotChecked(result);
                assertThat(result.getEbsFault().getMessage()).isEqualTo(SYNTHETIC_FAULT);
                verify((Closeable) port).close();
            }
        }
    }

    @Test
    void shouldSayTheCardWasNotChecked_whenTheMinistryRefusesTheClinicsLogin() throws Exception {
        EbsFault refused = new EbsFault();
        refused.setCode("EHCAU0015");
        refused.setMessage("Expired credentials");

        HCValidationResult result = validateWhenTheService(new Faultexception("", refused));

        assertNotChecked(result);
        assertThat(result.getEbsFaultCode()).isEqualTo("EHCAU0015");
        assertThat(result.getEbsFaultDescription()).isEqualTo("Expired credentials");
    }

    @Test
    void shouldSayTheCardWasNotChecked_whenTheServiceAnswersWithAPlainHttpError() throws Exception {
        assertNotChecked(validateWhenTheService(new WebServiceException("HTTP response '503'")));
    }

    @Test
    void shouldSayTheCardWasNotChecked_whenTheAnswerNamesNoCard() throws Exception {
        assertNotChecked(validateWhenTheService(null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "https:/missing-host", "http://example.invalid/service", "bad url"})
    void shouldReportNotCheckedAndFailBatchExplicitly_whenTheServiceUrlIsMissingOrInvalid(String url) {
        CarlosProperties configuration = onlineProperties();
        when(configuration.getProperty("hcv.service.url")).thenReturn(url);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            var validator = new OnlineHCValidator();
            assertNotChecked(validator.validate("0000000000", "ZZ"));
            assertThatThrownBy(() -> validator.validate(new Requests(), "en"))
                    .isInstanceOf(WebServiceException.class)
                    .hasMessage("Configure an absolute HTTPS URL for the Ontario service");
        }
    }

    private static void assertNotChecked(HCValidationResult result) {
        assertThat(result).isNotNull().hasFieldOrPropertyWithValue("checked", false);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getResponseCode()).isNull();
    }

    /** The answer for one card when the Ministry's service fails this way; null stands for an empty answer. */
    private static HCValidationResult validateWhenTheService(Exception fails) throws Exception {
        CarlosProperties configuration = onlineProperties();
        HCValidation vendor = mock(HCValidation.class, withSettings().extraInterfaces(Closeable.class));
        if (fails == null) {
            when(vendor.validate(any(), eq("en"))).thenReturn(new HcvResults());
        } else {
            when(vendor.validate(any(), eq("en"))).thenThrow(fails);
        }
        try (var properties = mockStatic(CarlosProperties.class);
             var builder = mockConstruction(EdtClientBuilder.class,
                     (mock, context) -> when(mock.build(HCValidation.class)).thenReturn(vendor))) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            HCValidationResult result = HCValidationFactory.getHCValidator().validate("0000000000", "ZZ");
            verify((Closeable) vendor).close();
            return result;
        }
    }

    @Test
    void shouldReleaseClient_andReturnVendorBatchResult() throws Exception {
        CarlosProperties configuration = onlineProperties();
        HCValidation vendor = mock(HCValidation.class, withSettings().extraInterfaces(Closeable.class));
        Requests requests = new Requests();
        HcvResults vendorResults = new HcvResults();
        when(vendor.validate(requests, "fr")).thenReturn(vendorResults);

        try (var properties = mockStatic(CarlosProperties.class);
             var builder = mockConstruction(EdtClientBuilder.class,
                     (mock, context) -> when(mock.build(HCValidation.class)).thenReturn(vendor))) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);

            assertThat(HCValidationFactory.getHCValidator().validate(requests, "fr")).isSameAs(vendorResults);
            verify((Closeable) vendor).close();
        }
    }

    @Test
    void shouldForwardConfiguredKeystorePathEvenWhenMissing_soSigningFailsClosed(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) {
        CarlosProperties blankConfig = onlineProperties();
        when(blankConfig.getProperty("hcv.service.clientKeystore.properties")).thenReturn("   ");
        CarlosProperties missingConfig = onlineProperties();
        java.nio.file.Path missingPath = tempDir.resolve("missing-hcv.properties");
        when(missingConfig.getProperty("hcv.service.clientKeystore.properties")).thenReturn(missingPath.toString());

        try (var properties = mockStatic(CarlosProperties.class);
             var builder = mockConstruction(EdtClientBuilder.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(blankConfig, missingConfig);
            new OnlineHCValidator();
            new OnlineHCValidator();

            verify(builder.constructed().get(0), org.mockito.Mockito.never()).setClientKeystoreFilename(any());
            verify(builder.constructed().get(1)).setClientKeystoreFilename(missingPath.toFile().toURI().toString());
        }
    }

    private static CarlosProperties onlineProperties() {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("hcv.type")).thenReturn("online");
        when(properties.getProperty("hcv.service.url")).thenReturn("http://127.0.0.1:1/synthetic-5907");
        when(properties.getProperty("hcv.service.id")).thenReturn("synthetic-5907");
        when(properties.getProperty("hcv.service.conformanceKey")).thenReturn("synthetic-5907");
        when(properties.getProperty("hcv.logging.skip")).thenReturn("true");
        return properties;
    }
}
