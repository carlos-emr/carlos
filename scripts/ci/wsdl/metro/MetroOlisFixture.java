/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.olis.soap;

import java.time.Clock;

/** Run the identical OLIS transport assertions on the independent loopback peer. */
public final class MetroOlisFixture {
    public static void verify() throws Exception {
        OlisSoapTransportIntegrationTest.verifyTransport(new MetroOlisSoapClient(Clock.systemUTC(), false));
        System.out.println("OLIS dispatch: Metro passed mTLS, SOAPAction, signature, success, fault and both response limits");
    }
}
