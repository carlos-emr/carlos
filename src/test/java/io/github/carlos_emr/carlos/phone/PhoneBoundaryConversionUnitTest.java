/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.integration.fhir.model.Practitioner;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PharmacyInfoConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PharmacyInfoTo1;
import java.nio.file.Path;
import org.hl7.fhir.dstu3.model.ContactPoint;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class PhoneBoundaryConversionUnitTest {
    @Test
    void shouldRenderPractitionerWorkAndOtherLines_withoutChangingLegacyValues() {
        Provider provider = new Provider();
        provider.setProviderNo("42");
        provider.setFirstName("Example");
        provider.setLastName("Clinician");
        provider.setOhipNo("12342");
        provider.setWorkPhone("604.555.0123 x002*");
        provider.setPhone("*2505550199");

        var rows = new Practitioner(provider).getFhirResource().getTelecom();
        assertThat(rows).extracting(ContactPoint::getValue).containsExactly("604-555-0123 ext. 002", "250-555-0199");
        assertThat(rows).extracting(ContactPoint::getSystem).containsOnly(ContactPoint.ContactPointSystem.PHONE);
        assertThat(rows.getFirst().getUse()).isEqualTo(ContactPoint.ContactPointUse.WORK);
        assertThat(provider.getWorkPhone()).isEqualTo("604.555.0123 x002*");
        assertThat(provider.getPhone()).isEqualTo("*2505550199");
    }

    @Test
    void shouldRoundTripPharmacyContacts_andPreserveThemDuringANonPhoneEdit() throws Exception {
        var converter = new PharmacyInfoConverter();
        var input = new PharmacyInfoTo1();
        input.setId(7);
        input.setPhone1("(604) 555-0123 ext. 002");
        input.setPhone2("250.555.0199");
        input.setFax("1-416-555-0100 x03");
        var saved = converter.getAsDomainObject(null, input);

        var update = new PharmacyInfoTo1();
        update.setId(7);
        update.setName("Example Pharmacy");
        converter.applyNonPhoneFields(saved, update);
        assertThat(saved.phone1AsNumber().stored()).isEqualTo("+16045550123;ext=002");
        assertThat(saved.phone2AsNumber().stored()).isEqualTo("+12505550199");
        assertThat(saved.faxAsNumber().stored()).isEqualTo("+14165550100;ext=03");

        var output = converter.getAsTransferObject(null, saved);
        assertThat(output.getName()).isEqualTo("Example Pharmacy");
        assertThat(output.getPhone1()).isEqualTo("604-555-0123 ext. 002");
        assertThat(output.getPhone2()).isEqualTo("250-555-0199");
        assertThat(output.getFax()).isEqualTo("416-555-0100 ext. 03");
    }

    @Test
    void shouldResolveLegacyQueueText_onlyForTheConfiguredTransport() throws Exception {
        // The transport is an abstract method on a mock. No queue, file or network access.
        FaxProviderClient client = mock(FaxProviderClient.class, CALLS_REAL_METHODS);
        when(client.getProviderType()).thenReturn(FaxConfig.ProviderType.SRFAX);
        FaxConfig config = new FaxConfig();
        config.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        FaxJob job = new FaxJob();
        job.setDestination("+442079460100");
        Path path = Path.of("fictional.pdf");

        assertThatThrownBy(() -> client.sendFax(config, job, path)).isInstanceOf(IllegalArgumentException.class);
        verify(client, never()).sendFax(any(), any(), any(), any());
        config.setProviderType(FaxConfig.ProviderType.SRFAX);
        client.sendFax(config, job, path);
        var destination = ArgumentCaptor.forClass(PhoneNumber.class);
        verify(client).sendFax(same(config), same(job), same(path), destination.capture());
        assertThat(destination.getValue().e164()).isEqualTo("+442079460100");
        assertThat(destination.getValue().dialDigits()).isEqualTo("011442079460100");
        assertThat(job.getDestination()).isEqualTo("+442079460100");
    }
}
