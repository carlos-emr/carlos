/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import com.fasterxml.jackson.databind.module.SimpleModule;

import java.util.Date;

/**
 * Jackson module that registers the SmartDateSerializer (and its inverse
 * SmartDateDeserializer) for automatic date/datetime format differentiation
 */
public class SmartDateModule extends SimpleModule {

    public SmartDateModule() {
        super("SmartDateModule");
        addSerializer(Date.class, new SmartDateSerializer());
        // Inverse of the serializer so Date values can round-trip through the REST API
        // (e.g. a "HH:mm:ss" startTime echoed back to updateAppointment).
        addDeserializer(Date.class, new SmartDateDeserializer());
    }
}