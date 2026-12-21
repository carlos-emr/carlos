/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class BillingCorrectionAccessServiceUnitTest {
    @Test
    void shouldAuthorizeSiteAndProvider_forStoredAndRequestedValues() {
        var actor = mock(LoggedInInfo.class);
        var policy = mock(BillingCorrectionAccessService.class, CALLS_REAL_METHODS);
        var scope = new BillingCorrectionAccessService.Scope("1", null, false, true, false, true,
                Set.of("1", "2"), List.of("North"));
        doReturn(scope).when(policy).resolve(actor);
        var bill = new BillingONCHeader1();
        bill.setClinic("North");
        bill.setProviderNo("1");
        policy.require(actor, bill, "2", "North");
        assertThrows(SecurityException.class, () -> policy.require(actor, bill, "3", "North"));
        assertThrows(SecurityException.class, () -> policy.require(actor, bill, "2", "South"));
        bill.setClinic("South");
        assertThrows(SecurityException.class, () -> policy.require(actor, bill, "1", "North"));
        bill.setClinic("North");
        bill.setProviderNo("3");
        assertThrows(SecurityException.class, () -> policy.require(actor, bill, "1", "North"));
    }
}
