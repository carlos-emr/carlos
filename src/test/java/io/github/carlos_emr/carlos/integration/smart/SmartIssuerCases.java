/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.params.provider.CsvSource;

/** Migration and admin edits must agree on the same canonical SMART issuers. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@CsvSource({
        "https://clinic.example/FHIR/R4, false",
        "https://clinic.example/fhir/r4, true",
        "HTTPS://Clinic.example/Carlos/fhir/r4, true",
        "https://clinic-1.example:8443/team%20one/emr/fhir/r4/, true",
        "https://8.8.8.8/fhir/r4, true",
        "https://[2606:4700:4700::1111]:443/fhir/r4, true",
        "https://clinic.example:bad/fhir/r4, false",
        "https://clinic.example:65536/fhir/r4, false",
        "https://clinic.example:65535/fhir/r4, true",
        "https://clinic.example:0/fhir/r4, false",
        "https://clinic.example:/fhir/r4, false",
        "https://clinic.example/./fhir/r4, false",
        "https://clinic.example//fhir/r4, false",
        "https://clinic.example/a/../fhir/r4, false",
        "https://clinic.example/a/%2E/fhir/r4, false",
        "https://clinic.example/%ZZ/fhir/r4, false",
        "https://bad_host.example/fhir/r4, false",
        "https://user@clinic.example/fhir/r4, false",
        "https://localhost/fhir/r4, false",
        "https://192.168.1.1/fhir/r4, false",
        "https://[::1]/fhir/r4, false",
        "HtTpS://Clinic.example/Carlos/fhir/R4, false",
        "http://clinic.example/fhir/r4, false",
        "https://clinic.example/québec/fhir/r4, true",
        "https://clinic.example/qué\u00a0bec/fhir/r4, false"
})
@interface SmartIssuerCases {
}
