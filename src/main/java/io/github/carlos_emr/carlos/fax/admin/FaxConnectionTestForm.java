/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Portions contributed by Juno EMR.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 * Split off from ConfigureFaxController.java.
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.List;

/**
 * The account of "Configure Fax" whose number and password are to be tried. The page sends the whole form; what is not named
 * here has no meaning for the test.
 *
 * @param id          the stored account; a value that is no number of an account stands for a new one
 * @param faxPassword the password, or the stars that stand for the stored one
 * @since 2026-12-31
 */
public record FaxConnectionTestForm(String id, String faxUser, String faxPassword, List<String> providerType, String faxUrl,
        String siteUser, String sitePasswd) {

    /** @throws FaxAccountRefusedException if the form names another provider or a relay */
    void requireSrfax() {
        FaxAccountsForm.requireSrfax(providerType == null ? List.of() : providerType, faxUrl, siteUser, sitePasswd);
    }

    /** Names no value: it carries a password. */
    @Override
    public String toString() {
        return "FaxConnectionTestForm";
    }
}
