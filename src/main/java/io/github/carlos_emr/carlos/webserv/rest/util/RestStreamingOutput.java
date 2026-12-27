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
package io.github.carlos_emr.carlos.webserv.rest.util;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Synchronous streaming response callback replacing JAX-RS {@code StreamingOutput}.
 *
 * <p>Unlike Spring's {@code StreamingResponseBody}, this executes synchronously on the servlet
 * thread inside {@code RestServlet}'s {@code ScopedValue} request binding without requiring
 * Servlet async dispatch.</p>
 *
 * @since 2026-12-27
 */
@FunctionalInterface
public interface RestStreamingOutput {

    /**
     * Writes streamed response bytes directly to the HTTP output stream.
     *
     * @param output OutputStream the target servlet output stream
     * @throws IOException if an I/O error occurs while streaming
     */
    void write(OutputStream output) throws IOException;
}
