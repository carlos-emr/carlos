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

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * What the script of the page "Configure Fax" gets after an operation.
 *
 * @param accountId the account that was saved, if it was only one
 * @param message   what the page shows; it never contains a password or a text of the provider
 * @since 2026-12-31
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FaxSettingsAnswerDto(boolean success, Integer accountId, String message) {

    static FaxSettingsAnswerDto done(String message) {
        return new FaxSettingsAnswerDto(true, null, message);
    }

    static FaxSettingsAnswerDto refused(String message) {
        return new FaxSettingsAnswerDto(false, null, message);
    }
}
