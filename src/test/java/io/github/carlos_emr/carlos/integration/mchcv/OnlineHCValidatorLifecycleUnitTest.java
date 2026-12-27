/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Licensed under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.integration.mchcv;

import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HcvResults;
import ca.ontario.health.hcv.Requests;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import java.io.Closeable;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.soap.SOAPFaultException;
import javax.xml.namespace.QName;
import static org.mockito.Mockito.withSettings;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
                assertThat(result.getResponseCode()).isEqualTo(HCValidator.NOT_VALID_RESPONSE_CODE);
                assertThat(result.getEbsFault().getMessage()).isEqualTo(SYNTHETIC_FAULT);
                verify((Closeable) port).close();
            }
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
