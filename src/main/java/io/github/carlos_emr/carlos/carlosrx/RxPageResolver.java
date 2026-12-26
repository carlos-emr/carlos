/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/** Selects the signed-in provider's Rx entry points. Each destination still checks patient access. */
public final class RxPageResolver {
    public static final String PROPERTY = "carlosrx.enabled";

    private RxPageResolver() {
    }

    /** Only an explicit personal opt-in enables CARLOS Rx. Never use a chart or appointment provider. */
    public static boolean enabled(LoggedInInfo info) {
        String providerNo = info == null ? null : info.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        try {
            UserProperty preference = SpringUtils.getBean(UserPropertyDAO.class).getProp(providerNo, PROPERTY);
            return preference != null && "true".equals(preference.getValue());
        } catch (RuntimeException ex) {
            MiscUtils.getLogger().warn("Could not read CARLOS Rx preference, using legacy Rx ({})", ex.getClass().getSimpleName());
            return false;
        }
    }

    /** Context-relative base for shared route names, such as the saved prescription view. */
    public static String modulePath(LoggedInInfo info) {
        return enabled(info) ? "/carlosrx" : "/rx";
    }

    /** Context-relative prescribing entry point. */
    public static String prescribe(LoggedInInfo info) {
        return enabled(info) ? "/carlosrx/prescribe" : "/rx/choosePatient";
    }

    /** Context-relative allergy entry point. */
    public static String allergies(LoggedInInfo info) {
        return enabled(info) ? "/carlosrx/allergies" : "/rx/showAllergy";
    }
}
