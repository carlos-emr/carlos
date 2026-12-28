/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.sec;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ReflectionConstants;

import io.github.carlos_emr.CarlosProperties;
import java.util.concurrent.atomic.AtomicReference;

public abstract class SecurityTokenManager {

    private static final Object INSTANCE_LOCK = new Object();
    // A published configuration with no manager is distinct from an uninitialized one.
    private record Configuration(SecurityTokenManager manager) { }
    private static final AtomicReference<Configuration> CONFIGURATION = new AtomicReference<>();

    /**
     * Allowed package prefix for SecurityTokenManager implementation class loading.
     *
     * <p>The implementation class name is read from {@code sec.token.manager} in the
     * server-side properties file. This prefix check is a defence-in-depth measure
     * to prevent arbitrary class instantiation if the properties file is tampered with.</p>
     *
     * @see ReflectionConstants#CARLOS_PACKAGE_PREFIX
     */
    private static final String ALLOWED_PACKAGE_PREFIX = ReflectionConstants.CARLOS_PACKAGE_PREFIX;

    public static SecurityTokenManager getInstance() {
        Configuration current = CONFIGURATION.get();
        if (current != null) {
            return current.manager();
        }
        synchronized (INSTANCE_LOCK) {
            current = CONFIGURATION.get();
            if (current == null) {
                current = new Configuration(loadManager());
                CONFIGURATION.set(current);
            }
            return current.manager();
        }
    }

    private static SecurityTokenManager loadManager() {
        String managerName = CarlosProperties.getInstance().getProperty("sec.token.manager");
        if (managerName != null) {
            managerName = managerName.trim();
            if (managerName.isEmpty()) {
                return null;
            }
            if (!managerName.startsWith(ALLOWED_PACKAGE_PREFIX)) {
                MiscUtils.getLogger().error("Rejected token manager class outside allowed package: {}",
                        LogSafe.sanitize(managerName));
                throw new IllegalStateException("Configured token manager is outside the allowed package");
            }
            try {
                return (SecurityTokenManager) Class.forName(managerName) // nosemgrep: unsafe-reflection -- managerName is validated against ALLOWED_PACKAGE_PREFIX above
                        .getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
                MiscUtils.getLogger().error("Unable to load token manager: {}",
                        LogSafe.sanitize(managerName), e);
                throw new IllegalStateException("Unable to load configured token manager", e);
            }
        }
        return null;
    }

    static void resetForTesting() {
        synchronized (INSTANCE_LOCK) {
            CONFIGURATION.set(null);
        }
    }

    /**
     * Set the "token" attribute in the request if successful.
     *
     * @param request
     * @param response
     * @param chain
     * @throws IOException
     * @throws ServletException
     */
    public abstract void requestToken(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException;

    /**
     * Check token, do the login if successful.
     *
     * @param request
     * @param response
     * @param chain
     * @throws IOException
     * @throws ServletException
     */
    public abstract boolean handleToken(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException;

}
