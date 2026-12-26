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
import jakarta.xml.ws.WebServiceException;
import java.util.ArrayList;
import java.util.List;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.binding.soap.Soap11;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.endpoint.ClientLifeCycleListener;
import org.apache.cxf.endpoint.ClientLifeCycleManager;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
    void shouldReleaseEachClient_whenOnlineValidationReturnsASoapFault() {
        CarlosProperties configuration = onlineProperties();
        Bus previousBus = BusFactory.getThreadDefaultBus(false);
        Bus bus = BusFactory.newInstance().createBus();
        BusFactory.setThreadDefaultBus(bus);
        ClientLifeCycleManager lifecycle = bus.getExtension(ClientLifeCycleManager.class);
        List<Client> created = new ArrayList<>();
        List<Client> destroyed = new ArrayList<>();
        ClientLifeCycleListener listener = new ClientLifeCycleListener() {
            @Override
            public void clientCreated(Client client) {
                created.add(client);
                client.getOutInterceptors().add(new AbstractPhaseInterceptor<Message>(Phase.SETUP) {
                    @Override
                    public void handleMessage(Message message) {
                        throw new SoapFault(SYNTHETIC_FAULT, Soap11.getInstance().getSender());
                    }
                });
            }

            @Override
            public void clientDestroyed(Client client) {
                destroyed.add(client);
            }
        };
        lifecycle.registerListener(listener);

        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            HCValidator validator = HCValidationFactory.getHCValidator();
            int clientsBeforeValidation = created.size();

            for (int attempt = 0; attempt < 2; attempt++) {
                HCValidationResult result = validator.validate("0000000000", "ZZ");
                // Code 05 would say that the number does not have ten digits.
                assertNotChecked(result);
                assertThat(result.getEbsFault().getMessage()).isEqualTo(SYNTHETIC_FAULT);
                assertThat(destroyed).containsExactlyElementsOf(created);
            }

            assertThat(created).hasSize(2).doesNotHaveDuplicates();
            assertThat(clientsBeforeValidation).isZero();
        } finally {
            lifecycle.unRegisterListener(listener);
            created.stream().filter(client -> !destroyed.contains(client)).forEach(Client::destroy);
            BusFactory.setThreadDefaultBus(previousBus);
            bus.shutdown(true);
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

    private static void assertNotChecked(HCValidationResult result) {
        assertThat(result).isNotNull().hasFieldOrPropertyWithValue("checked", false);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getResponseCode()).isNull();
    }

    /** The answer for one card when the Ministry's service fails this way; null stands for an empty answer. */
    private static HCValidationResult validateWhenTheService(Exception fails) throws Exception {
        CarlosProperties configuration = onlineProperties();
        HCValidation vendor = mock(HCValidation.class);
        if (fails == null) {
            when(vendor.validate(any(), eq("en"))).thenReturn(new HcvResults());
        } else {
            when(vendor.validate(any(), eq("en"))).thenThrow(fails);
        }
        try (var properties = mockStatic(CarlosProperties.class);
             var builder = mockConstruction(EdtClientBuilder.class,
                     (mock, context) -> when(mock.build(HCValidation.class)).thenReturn(vendor));
             var proxy = mockStatic(ClientProxy.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            proxy.when(() -> ClientProxy.getClient(vendor)).thenReturn(mock(Client.class));
            return HCValidationFactory.getHCValidator().validate("0000000000", "ZZ");
        }
    }

    @Test
    void shouldReleaseClient_andReturnVendorBatchResult() throws Exception {
        CarlosProperties configuration = onlineProperties();
        HCValidation vendor = mock(HCValidation.class);
        Client client = mock(Client.class);
        Requests requests = new Requests();
        HcvResults vendorResults = new HcvResults();
        when(vendor.validate(requests, "fr")).thenReturn(vendorResults);

        try (var properties = mockStatic(CarlosProperties.class);
             var builder = mockConstruction(EdtClientBuilder.class,
                     (mock, context) -> when(mock.build(HCValidation.class)).thenReturn(vendor));
             var proxy = mockStatic(ClientProxy.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            proxy.when(() -> ClientProxy.getClient(vendor)).thenReturn(client);

            assertThat(HCValidationFactory.getHCValidator().validate(requests, "fr")).isSameAs(vendorResults);
            verify(client).destroy();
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
