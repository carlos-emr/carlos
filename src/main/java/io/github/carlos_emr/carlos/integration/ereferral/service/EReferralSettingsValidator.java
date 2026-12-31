/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;

import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Checks the settings of eReferral that an administrator has entered.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class EReferralSettingsValidator {

    /** The names of the fields, under which the page finds what is wrong with them. */
    private static final String FHIR_BASE_URL = "fhirBaseUrl";
    private static final String PCCG_ENDPOINT_URL = "pccgEndpointUrl";
    private static final String PARTNER_CREDENTIAL = "partnerCredential";

    private static final String REFUSED_ADDRESS = "ereferral.admin.error.address";
    /** The credential travels in an HTTP header, which cannot carry spaces, line breaks or accents. */
    private static final Pattern HEADER_TEXT = Pattern.compile("[\\x21-\\x7E]{1,8192}");

    private final SmartOriginValidator addresses;
    private final EReferralPartnerCredentialService credentials;

    public EReferralSettingsValidator(SmartOriginValidator addresses, EReferralPartnerCredentialService credentials) {
        this.addresses = addresses;
        this.credentials = credentials;
    }

    /**
     * What the check came to.
     *
     * @param settings         the entries, with the origins of the partners in their usual spelling
     * @param sealedCredential the new credential, encrypted, or {@code null} to keep the stored one
     * @param refused          for each field that cannot be saved the key of the text that says why
     */
    public record Checked(EReferralConfig settings, String sealedCredential, Map<String, String> refused) {

        /** Leaves the credential out, although it is encrypted. */
        @Override
        public String toString() {
            return "Checked[refused=" + refused + ']';
        }
    }

    /** @param credential a new credential of the partner; blank to keep the stored one */
    public Checked check(EReferralConfig entered, String credential) {
        Map<String, String> refused = new HashMap<>();
        checkAddress(FHIR_BASE_URL, entered.getFhirBaseUrl(), refused);
        if ((entered.isContextualLaunchEnabled() || entered.isDirectMessagingEnabled())
                && entered.getFhirBaseUrl() == null) {
            refused.put(FHIR_BASE_URL, "ereferral.admin.error.fhirBaseUrlRequired");
        }
        checkAddress("otnhubLaunchUrl", entered.getOtnhubLaunchUrl(), refused);
        if (StringUtils.startsWith(entered.getPccgEndpointUrl(), "/")) {
            refused.put(PCCG_ENDPOINT_URL, "ereferral.admin.error.gatewayPath");
        } else {
            checkAddress(PCCG_ENDPOINT_URL, entered.getPccgEndpointUrl(), refused);
        }
        String origins = null;
        try {
            origins = canonicalOrigins(entered.getAllowedPartnerOrigins());
        } catch (SmartProtocolException _) {
            refused.put("allowedPartnerOrigins", REFUSED_ADDRESS);
        }
        String sealed = seal(StringUtils.trimToNull(credential), entered.isDirectMessagingEnabled(), refused);
        if (refused.isEmpty()) {
            entered.setAllowedPartnerOrigins(origins);
        }
        return new Checked(entered, sealed, refused);
    }

    private String seal(String credential, boolean needed, Map<String, String> refused) {
        if (credential == null) {
            if (needed && !credentials.isStored()) {
                refused.put(PARTNER_CREDENTIAL, "ereferral.admin.error.partnerCredentialRequired");
            }
            return null;
        }
        if (!HEADER_TEXT.matcher(credential).matches()) {
            refused.put(PARTNER_CREDENTIAL, "ereferral.admin.error.partnerCredentialInvalid");
            return null;
        }
        try {
            return credentials.seal(credential);
        } catch (IllegalStateException _) {
            // The server has no key to encrypt it with.
            refused.put(PARTNER_CREDENTIAL, "ereferral.admin.error.partnerCredentialNotStored");
            return null;
        }
    }

    private void checkAddress(String field, String address, Map<String, String> refused) {
        if (address == null) {
            return;
        }
        try {
            URI validated = addresses.validateHttpsUri(address, field);
            if (PCCG_ENDPOINT_URL.equals(field) && validated.getRawQuery() != null) {
                refused.put(field, REFUSED_ADDRESS);
            }
        } catch (SmartProtocolException _) {
            refused.put(field, REFUSED_ADDRESS);
        }
    }

    private String canonicalOrigins(String entered) {
        List<String> canonical = new ArrayList<>();
        for (String origin : StringUtils.trimToEmpty(entered).split("[\\s,;]+")) {
            if (!origin.isEmpty()) {
                canonical.add(addresses.canonicalOrigin(
                        addresses.validateHttpsUri(origin, "allowed_partner_origins")));
            }
        }
        return canonical.isEmpty() ? null : String.join("\n", canonical);
    }
}
