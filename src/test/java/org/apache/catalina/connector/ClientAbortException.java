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
package org.apache.catalina.connector;

import java.io.EOFException;

/**
 * Test-only stand-in for Tomcat's {@code org.apache.catalina.connector.ClientAbortException}, which is
 * not on the test classpath (CARLOS compiles against tomcat-coyote only). Same fully qualified name and
 * superclass ({@link EOFException}), which is all {@code ClientAbort} matches on. It lives under
 * {@code src/test} and is never packaged.
 */
public class ClientAbortException extends EOFException {

    private static final long serialVersionUID = 1L;

    public ClientAbortException() {
        super();
    }

    public ClientAbortException(String message) {
        super(message);
    }
}
