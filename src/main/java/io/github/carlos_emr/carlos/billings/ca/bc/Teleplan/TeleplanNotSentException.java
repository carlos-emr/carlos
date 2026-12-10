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
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.IOException;

/**
 * A request to Teleplan failed before any of it was written to Teleplan: the host name did not resolve, the
 * connection was refused or timed out, the TLS handshake failed, or no connection could be had. Teleplan cannot
 * have received anything, so a claim batch whose upload failed this way may simply be sent again.
 *
 * <p>Thrown only by {@link TeleplanAPI#putMSPFileForSend}; a failure after the request was written is never
 * reported this way, because the request may have reached Teleplan.</p>
 *
 * @since 2026-12-08
 */
public class TeleplanNotSentException extends IOException {

    private static final long serialVersionUID = 1L;

    public TeleplanNotSentException(Throwable cause) {
        super("The request did not reach Teleplan", cause);
    }
}
