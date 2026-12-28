/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.hcv.Faultexception;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HcvResults;
import ca.ontario.health.hcv.ObjectFactory;
import ca.ontario.health.hcv.Requests;
import ca.ontario.health.hcv.ValidateResponse;
import org.apache.wss4j.common.crypto.Crypto;

import java.util.function.Supplier;
import javax.net.ssl.SSLSocketFactory;

/** Both published HCV ports use the same SOAP 1.1 binding and the clinic's configured address. */
final class HcvPort extends EbsSoapClient<Faultexception> implements HCValidation {
    private static final ObjectFactory HCV = new ObjectFactory();

    HcvPort(EdtClientBuilderConfig config, Supplier<Crypto> crypto, SSLSocketFactory tls) {
        super(config, crypto, tls, Faultexception::new);
    }

    /**
     * Submits a batch of health cards to Ontario's validation service.
     *
     * @param requests {@link Requests} containing the cards to validate
     * @param locale {@code String} specifying the requested response language
     * @return {@link HcvResults} containing the validation results for the batch
     * @throws Faultexception if the validation service returns a declared EBS fault
     */
    @Override public HcvResults validate(Requests requests, String locale) throws Faultexception {
        var request = HCV.createValidate();
        request.setRequests(requests);
        request.setLocale(locale);
        return call(HCV.createValidate(request), ValidateResponse.class).getResults();
    }
}
