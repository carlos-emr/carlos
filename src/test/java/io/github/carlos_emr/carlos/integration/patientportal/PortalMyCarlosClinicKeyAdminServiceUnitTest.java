/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosClinicKeyAdminService.Outcome;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosClinicKeyAdminService.Publication;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The clinic-key admin page's service: what it shows, and when it adds the first key. */
@Tag("unit")
class PortalMyCarlosClinicKeyAdminServiceUnitTest {
    private PortalMyCarlosKeyInventoryService inventory;
    private PortalMyCarlosKeyProvisioningService provisioning;
    private SecurityInfoManager security;
    private LoggedInInfo admin;
    private AtomicReference<String> clinic;
    private AtomicReference<PatientPortalClinicKeysPublishRequest.Key> signer;
    private AtomicReference<Optional<PortalMyCarlosPublicationState.Target>> target;
    private PortalMyCarlosClinicKeyAdminService service;

    @BeforeEach
    void setUp() {
        inventory = mock(PortalMyCarlosKeyInventoryService.class);
        provisioning = mock(PortalMyCarlosKeyProvisioningService.class);
        security = mock(SecurityInfoManager.class);
        admin = mock(LoggedInInfo.class);
        clinic = new AtomicReference<>(CLINIC);
        signer = new AtomicReference<>(FIRST);
        target = new AtomicReference<>(Optional.of(TARGET_A));
        when(security.hasPrivilege(admin, "_admin", SecurityInfoManager.READ, null)).thenReturn(true);
        when(security.hasPrivilege(admin, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(inventory.read()).thenReturn(Optional.empty());
        service = new PortalMyCarlosClinicKeyAdminService(inventory, provisioning, security, clinic::get, () -> {
            var key = signer.get();
            if (key == null) throw new IllegalStateException("myCarlos document signing identity is unavailable");
            return key;
        }, target::get);
    }

    @Test
    void shouldOfferTheFirstKey_whenNoInventoryExists() {
        var view = service.view(admin);

        assertThat(view.clinicId()).isEqualTo(CLINIC);
        assertThat(view.signerKid()).isEqualTo(FIRST.kid());
        assertThat(view.generation()).isZero();
        assertThat(view.keys()).isEmpty();
        assertThat(view.publication()).isEqualTo(Publication.NO_INVENTORY);
        assertThat(view.canAddFirstKey()).isTrue();
    }

    @Test
    void shouldShowTheInventory_withPublicationStateForTheCurrentTarget() {
        when(inventory.read()).thenReturn(Optional.of(catalogue()));
        when(inventory.isPublished(TARGET_A)).thenReturn(false);

        var view = service.view(admin);

        assertThat(view.generation()).isEqualTo(1);
        assertThat(view.keys()).containsExactly(new PortalMyCarlosClinicKeyAdminService.KeyRow(FIRST.kid(), "active", null));
        assertThat(view.signerListed()).isTrue();
        assertThat(view.publication()).isEqualTo(Publication.WAITING);
        assertThat(view.canAddFirstKey()).isFalse();

        when(inventory.isPublished(TARGET_A)).thenReturn(true);
        assertThat(service.view(admin).publication()).isEqualTo(Publication.PUBLISHED);
        target.set(Optional.empty());
        assertThat(service.view(admin).publication()).isEqualTo(Publication.PORTAL_NOT_CONFIGURED);
    }

    @Test
    void shouldSayTheSignerIsMissing_whenTheInventoryHoldsAnotherKey() {
        when(inventory.read()).thenReturn(Optional.of(catalogue()));
        signer.set(SECOND);

        var view = service.view(admin);

        assertThat(view.signerKid()).isEqualTo(SECOND.kid());
        assertThat(view.signerListed()).isFalse();
        assertThat(view.canAddFirstKey()).isFalse();
    }

    @Test
    void shouldNotOfferTheFirstKey_withoutAClinicIdOrSigningKey() {
        clinic.set("not a valid clinic id!");
        var invalid = service.view(admin);
        assertThat(invalid.clinicId()).isNull();
        assertThat(invalid.canAddFirstKey()).isFalse();

        clinic.set(CLINIC);
        signer.set(null);
        var unsigned = service.view(admin);
        assertThat(unsigned.signerKid()).isNull();
        assertThat(unsigned.canAddFirstKey()).isFalse();
    }

    @Test
    void shouldRefuseTheView_withoutAdminRead() {
        when(security.hasPrivilege(admin, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);

        assertThatThrownBy(() -> service.view(admin))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(inventory, provisioning);
    }

    @Test
    void shouldRefuseTheAdd_withoutAdminWrite() {
        when(security.hasPrivilege(admin, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(false);

        assertThatThrownBy(() -> service.addFirstKey(admin, 0, true))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(inventory, provisioning);
    }

    @Test
    void shouldAddTheCurrentSigner_asTheOnlyActiveKey() {
        assertThat(service.addFirstKey(admin, 0, true)).isEqualTo(Outcome.ADDED);

        verify(provisioning).provision(admin, 0, List.of(FIRST), true);
    }

    @Test
    void shouldWriteNothing_whenAPreconditionFails() {
        assertThat(service.addFirstKey(admin, 0, false)).isEqualTo(Outcome.STATEMENT_REQUIRED);
        clinic.set(" ");
        assertThat(service.addFirstKey(admin, 0, true)).isEqualTo(Outcome.NO_CLINIC_ID);
        clinic.set(CLINIC);
        signer.set(null);
        assertThat(service.addFirstKey(admin, 0, true)).isEqualTo(Outcome.NO_SIGNING_KEY);
        signer.set(FIRST);
        assertThat(service.addFirstKey(admin, 3, true)).isEqualTo(Outcome.CHANGED);

        verify(provisioning, never()).provision(any(), anyLong(), anyList(), anyBoolean());
    }

    @Test
    void shouldReportAlreadyListedOrChanged_whenAnInventoryExists() {
        when(inventory.read()).thenReturn(Optional.of(catalogue()));
        assertThat(service.addFirstKey(admin, 0, true)).isEqualTo(Outcome.ALREADY_LISTED);

        signer.set(SECOND);
        assertThat(service.addFirstKey(admin, 0, true)).isEqualTo(Outcome.CHANGED);

        verify(provisioning, never()).provision(any(), anyLong(), anyList(), anyBoolean());
    }

    @Test
    void shouldReportAlreadyListed_whenAnotherRequestAddedTheKeyFirst() {
        when(inventory.read()).thenReturn(Optional.empty(), Optional.of(catalogue()));
        when(provisioning.provision(admin, 0, List.of(FIRST), true))
                .thenThrow(new PortalMyCarlosKeyGenerationChangedException());

        assertThat(service.addFirstKey(admin, 0, true)).isEqualTo(Outcome.ALREADY_LISTED);
    }

    @Test
    void shouldRethrowAnotherStateFailure_evenWhenTheKeyIsListedAfterwards() {
        // The key was added, and something after the commit (the audit write) failed with the same base type as the
        // generation race. That is a fault to show, not "already listed".
        when(inventory.read()).thenReturn(Optional.empty(), Optional.of(catalogue()));
        var fault = new IllegalStateException("FAKE audit write failed after the commit");
        when(provisioning.provision(admin, 0, List.of(FIRST), true)).thenThrow(fault);

        assertThatThrownBy(() -> service.addFirstKey(admin, 0, true)).isSameAs(fault);
    }

    @Test
    void shouldFlagAClinicMismatch_whenTheInventoryWasMadeForAnotherClinicId() {
        when(inventory.read()).thenReturn(Optional.of(catalogue()));
        clinic.set("fake-clinic-renamed");

        var renamed = service.view(admin);

        assertThat(renamed.clinicId()).isEqualTo("fake-clinic-renamed");
        assertThat(renamed.inventoryClinicId()).isEqualTo(CLINIC);
        assertThat(renamed.clinicMismatch()).isTrue();

        clinic.set(" ");
        assertThat(service.view(admin).clinicMismatch()).as("an inventory with no clinic id configured").isTrue();

        clinic.set(CLINIC);
        var same = service.view(admin);
        assertThat(same.inventoryClinicId()).isEqualTo(CLINIC);
        assertThat(same.clinicMismatch()).isFalse();
    }

    @Test
    void shouldFlagNoClinicMismatch_whenThereIsNoInventory() {
        clinic.set("fake-clinic-renamed");

        var view = service.view(admin);

        assertThat(view.inventoryClinicId()).isNull();
        assertThat(view.clinicMismatch()).isFalse();
    }

    @Test
    void shouldRethrow_whenProvisioningFailsWithoutAnInventoryAppearing() {
        var fault = new IllegalStateException("key provisioning requires transaction synchronization");
        when(provisioning.provision(admin, 0, List.of(FIRST), true)).thenThrow(fault);

        assertThatThrownBy(() -> service.addFirstKey(admin, 0, true)).isSameAs(fault);
    }
}
