/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.model.Clinic;

/**
 * {@link ClinicData} adapter backed by an already-loaded {@link Clinic} entity so Spring-managed
 * assemblers avoid {@code SpringUtils.getBean} calls when delegating to
 * {@code BcPayeeAndClinicDisplayResolver}.
 *
 * @since 2027-01-01
 */
final class ClinicDataSnapshot extends ClinicData {

    private final Clinic clinic;

    ClinicDataSnapshot(Clinic clinic) {
        this.clinic = clinic;
    }

    @Override
    public String getClinicNo() {
        return clinic == null || clinic.getId() == null ? null : clinic.getId().toString();
    }

    @Override
    public String getClinicName() {
        return clinic == null || clinic.getClinicName() == null ? "" : clinic.getClinicName();
    }

    @Override
    public String getClinicAddress() {
        return clinic == null ? null : clinic.getClinicAddress();
    }

    @Override
    public String getClinicCity() {
        return clinic == null ? null : clinic.getClinicCity();
    }

    @Override
    public String getClinicProvince() {
        return clinic == null ? null : clinic.getClinicProvince();
    }

    @Override
    public String getClinicPostal() {
        return clinic == null ? null : clinic.getClinicPostal();
    }

    @Override
    public String getClinicPhone() {
        return clinic == null ? null : clinic.getClinicPhone();
    }

    @Override
    public String getClinicFax() {
        return clinic == null ? null : clinic.getClinicFax();
    }

    @Override
    public String getClinicLocationCode() {
        return clinic == null ? null : clinic.getClinicLocationCode();
    }

    @Override
    public String getClinicDelimPhone() {
        return clinic == null ? null : clinic.getClinicDelimPhone();
    }

    @Override
    public String getClinicDelimFax() {
        return clinic == null ? null : clinic.getClinicDelimFax();
    }
}
