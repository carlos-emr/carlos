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
package io.github.carlos_emr.carlos.sec;

import io.github.carlos_emr.CarlosProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Test token manager that refuses all legacy token authentication. */
public final class RejectingTokenManager extends SecurityTokenManager {
    private static final String PROPERTY = "sec.token.manager";

    /**
     * Enables the token manager for real servlet requests during a test.
     *
     * @return a handle that restores the previous configuration and clears the cached test manager
     */
    public static AutoCloseable configure() {
        CarlosProperties properties = CarlosProperties.getInstance();
        String previous = properties.getProperty(PROPERTY);
        properties.setProperty(PROPERTY, RejectingTokenManager.class.getName());
        resetForTesting();
        return () -> {
            if (previous == null) {
                properties.remove(PROPERTY);
            } else {
                properties.setProperty(PROPERTY, previous);
            }
            resetForTesting();
        };
    }

    /** {@inheritDoc} */
    @Override
    public void requestToken(HttpServletRequest request, HttpServletResponse response, FilterChain chain) {
        throw new UnsupportedOperationException("Unexpected legacy token request");
    }

    /** {@inheritDoc} */
    @Override
    public boolean handleToken(HttpServletRequest request, HttpServletResponse response, FilterChain chain) {
        return false;
    }
}
