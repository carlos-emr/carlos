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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The administrator's view of the clinic's myCarlos signing key, and the one change it offers: give a clinic that has no
 * key inventory yet its first key, the clinic's current PDF-signing key. Phones cannot link until the clinic has one
 * (the portal answers {@code clinic_keys_missing}).
 *
 * <p>The key itself is not created here. It is the PDF-signing keystore's key ({@code pdf.signing.*}), set up by the
 * installer; an audited "create the clinic signing key" action is planned separately (carlos-emr/carlos#7021). Adding a
 * key to an inventory that already has one is not offered either: a new key should be vouched for by the old one
 * ({@link PortalMyCarlosKeyProvisioningService#provisionWithReplacement}), otherwise every linked phone is told of an
 * unsigned key change.
 *
 * <p>Writing goes through {@link PortalMyCarlosKeyProvisioningService#provision}, which checks {@code _admin} write,
 * holds the inventory's generation lock, requires the current signer to be the new active key, and writes the audit
 * entry after the commit. The background publication job then sends the inventory to the portal.
 */
@Service
public class PortalMyCarlosClinicKeyAdminService {
    /** Where the inventory stands with the portal. */
    public enum Publication { NO_INVENTORY, WAITING, PUBLISHED, PORTAL_NOT_CONFIGURED }

    /**
     * What an add request did. A repeat of a request that already added the key (a double click, a reload, a second
     * tab) reports {@link #ALREADY_LISTED}; a page shown before someone else changed the inventory reports
     * {@link #CHANGED}.
     */
    public enum Outcome { ADDED, ALREADY_LISTED, CHANGED, STATEMENT_REQUIRED, NO_CLINIC_ID, NO_SIGNING_KEY }

    /** One key of the inventory, for display; never private material. */
    public record KeyRow(String kid, String status, String replacesKid) {}

    /**
     * The page's state.
     *
     * @param clinicId the configured clinic id, or null when {@code patient_portal.clinic_id} is not set or not valid
     * @param signerKid the current PDF-signing key's id (its public key's SHA-256, base64url), or null when no usable
     *     P-256 signing key is configured
     * @param generation the inventory's generation, 0 when there is none
     * @param canAddFirstKey true when the add action applies: a clinic id, a signing key, and no inventory yet
     * @param inventoryClinicId the clinic id the stored inventory was made for, or null when there is no inventory
     * @param clinicMismatch true when there is an inventory and the configured clinic id is not the one it was made for
     *     (or is not set or not valid): {@code patient_portal.clinic_id} changed after the clinic got its keys, and the
     *     background publication refuses to send that inventory until the two agree again
     */
    public record View(String clinicId, String signerKid, long generation, List<KeyRow> keys, boolean signerListed,
            Publication publication, boolean canAddFirstKey, String inventoryClinicId, boolean clinicMismatch) {}

    private final PortalMyCarlosKeyInventoryService inventory;
    private final PortalMyCarlosKeyProvisioningService provisioning;
    private final SecurityInfoManager security;
    private final Supplier<String> clinicId;
    private final Supplier<PatientPortalClinicKeysPublishRequest.Key> signer;
    private final Supplier<Optional<PortalMyCarlosPublicationState.Target>> target;

    @Autowired
    public PortalMyCarlosClinicKeyAdminService(PortalMyCarlosKeyInventoryService inventory,
            PortalMyCarlosKeyProvisioningService provisioning, SecurityInfoManager security) {
        this(inventory, provisioning, security,
                () -> PatientPortalSettings.rawProperty(PatientPortalSettings.CLINIC_ID_KEY),
                PortalMyCarlosSigningIdentity::currentPublicKey,
                () -> PatientPortalSettings.isConfigured()
                        ? Optional.of(SpringUtils.getBean(PatientPortalService.class).clinicKeysPublicationTarget())
                        : Optional.empty());
    }

    PortalMyCarlosClinicKeyAdminService(PortalMyCarlosKeyInventoryService inventory,
            PortalMyCarlosKeyProvisioningService provisioning, SecurityInfoManager security, Supplier<String> clinicId,
            Supplier<PatientPortalClinicKeysPublishRequest.Key> signer,
            Supplier<Optional<PortalMyCarlosPublicationState.Target>> target) {
        this.inventory = Objects.requireNonNull(inventory);
        this.provisioning = Objects.requireNonNull(provisioning);
        this.security = Objects.requireNonNull(security);
        this.clinicId = Objects.requireNonNull(clinicId);
        this.signer = Objects.requireNonNull(signer);
        this.target = Objects.requireNonNull(target);
    }

    /** The current state, for an administrator with {@code _admin} read. */
    public View view(LoggedInInfo info) {
        require(info, SecurityInfoManager.READ);
        return read();
    }

    /**
     * Gives the clinic its first key inventory: the current PDF-signing key, active. {@code expectedGeneration} is the
     * generation the page showed (0: no inventory). The provisioning service re-checks it under the inventory's lock,
     * so of two requests racing from the same page one adds the key and the other reports
     * {@link Outcome#ALREADY_LISTED}.
     *
     * @param declaredComplete the administrator's statement that this clinic never used another myCarlos key
     * @return what happened; nothing is written unless the result is {@link Outcome#ADDED}
     * @throws SecurityException without {@code _admin} write
     */
    public Outcome addFirstKey(LoggedInInfo info, long expectedGeneration, boolean declaredComplete) {
        require(info, SecurityInfoManager.WRITE);
        if (!declaredComplete) return Outcome.STATEMENT_REQUIRED;
        if (configuredClinic() == null) return Outcome.NO_CLINIC_ID;
        var key = currentSigner().orElse(null);
        if (key == null) return Outcome.NO_SIGNING_KEY;
        var stored = inventory.read();
        if (stored.isPresent()) return listed(stored.get(), key) ? Outcome.ALREADY_LISTED : Outcome.CHANGED;
        if (expectedGeneration != 0) return Outcome.CHANGED;
        try {
            provisioning.provision(info, 0, List.of(key), true);
            return Outcome.ADDED;
        } catch (PortalMyCarlosKeyGenerationChangedException refused) {
            // The generation check under the lock: another request created the inventory after the read above. Only
            // this type: any other failure (a missing transaction, a failing audit write) is a fault, not "already
            // listed", even when the key did get added.
            var now = inventory.read();
            if (now.isEmpty()) throw refused; // Not a race: a transaction or configuration fault, not hidden.
            return listed(now.get(), key) ? Outcome.ALREADY_LISTED : Outcome.CHANGED;
        }
    }

    private View read() {
        String clinic = configuredClinic();
        var key = currentSigner().orElse(null);
        var stored = inventory.read().orElse(null);
        List<KeyRow> keys = stored == null ? List.of() : stored.publication().keys().stream()
                .map(row -> new KeyRow(row.kid(), row.status(), row.replacesKid())).toList();
        boolean listed = stored != null && key != null && listed(stored, key);
        String inventoryClinic = stored == null ? null : stored.clinicId();
        return new View(clinic, key == null ? null : key.kid(), stored == null ? 0 : stored.generation(), keys, listed,
                publication(stored), clinic != null && key != null && stored == null, inventoryClinic,
                inventoryClinic != null && !inventoryClinic.equals(clinic));
    }

    private Publication publication(PortalMyCarlosKeyInventory stored) {
        if (stored == null) return Publication.NO_INVENTORY;
        Optional<PortalMyCarlosPublicationState.Target> current;
        try {
            current = target.get();
        } catch (RuntimeException unavailable) {
            current = Optional.empty();
        }
        if (current.isEmpty()) return Publication.PORTAL_NOT_CONFIGURED;
        return inventory.isPublished(current.get()) ? Publication.PUBLISHED : Publication.WAITING;
    }

    /** The configured clinic id, or null when it is not set or not one the portal accepts. */
    private String configuredClinic() {
        String configured = clinicId.get();
        if (configured == null || configured.isBlank()) return null;
        try {
            PatientPortalSettings.validateClinicId(configured.trim());
            return configured.trim();
        } catch (PatientPortalConfigurationException invalid) {
            return null;
        }
    }

    private Optional<PatientPortalClinicKeysPublishRequest.Key> currentSigner() {
        try {
            return Optional.ofNullable(signer.get());
        } catch (IllegalStateException unavailable) {
            // No keystore, a wrong password, or a key that is not EC P-256: no details cross this boundary.
            return Optional.empty();
        }
    }

    private static boolean listed(PortalMyCarlosKeyInventory stored, PatientPortalClinicKeysPublishRequest.Key key) {
        return stored.publication().keys().stream().anyMatch(row -> "active".equals(row.status())
                && row.kid().equals(key.kid()) && row.spki().equals(key.spki()));
    }

    private void require(LoggedInInfo info, String rights) {
        if (!security.hasPrivilege(info, "_admin", rights, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
    }
}
