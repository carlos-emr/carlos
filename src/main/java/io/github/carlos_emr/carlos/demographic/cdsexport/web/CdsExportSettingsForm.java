/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportClinicSettings;

/** Browser values only. The installer chooses the settings store and supplies any private key. */
public record CdsExportSettingsForm(String enabled, String namespace, String clinic, String contact,
        String audit, String recipient, String certificate, String allowUnprotected) {

    CdsExportClinicSettings.Policy policy() {
        if (certificate == null) {
            throw new IllegalArgumentException();
        }
        String body = certificate.replace("-----BEGIN CERTIFICATE-----", "")
                .replace("-----END CERTIFICATE-----", "").replaceAll("\\s", "");
        return new CdsExportClinicSettings.Policy("yes".equals(enabled), namespace, clinic, contact,
                audit, recipient, body, "yes".equals(allowUnprotected));
    }

    @Override
    public String toString() {
        return "CdsExportSettingsForm[protected]";
    }
}
