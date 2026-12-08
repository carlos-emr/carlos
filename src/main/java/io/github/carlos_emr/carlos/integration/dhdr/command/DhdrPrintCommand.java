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
package io.github.carlos_emr.carlos.integration.dhdr.command;

import java.util.Objects;

/**
 * A request to print the result of a search the user ran a moment ago.
 *
 * @param providerNo    String the signed-in user, who must be the one who searched
 * @param demographicNo int the patient, who must be the one searched for
 * @param printToken    String the token the search answered with
 * @since 2026-12-08
 */
public record DhdrPrintCommand(String providerNo, int demographicNo, String printToken) {

    /** Requires every value. */
    public DhdrPrintCommand {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(printToken, "printToken");
        if (demographicNo <= 0) {
            throw new IllegalArgumentException("a printout is for one patient");
        }
    }
}
