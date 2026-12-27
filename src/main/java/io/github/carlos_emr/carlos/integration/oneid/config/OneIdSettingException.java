/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.config;

import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * A ONE ID setting in {@code carlos.properties} that cannot be used. The message names the setting
 * and the kind of mistake, never the value, so it may be logged.
 */
public class OneIdSettingException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /**
     * @param setting String name of the property
     * @param cause   Throwable what is wrong with it, with a message that holds no value
     */
    public OneIdSettingException(String setting, Throwable cause) {
        super(setting + ": " + cause.getMessage(), cause);
    }

    /**
     * Says for the log why a ONE ID bean could not be created.
     *
     * @param failure Throwable the failure, usually with this exception among its causes
     * @return String the wrong setting, or the trace without messages when it is something else
     */
    public static String describe(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof OneIdSettingException) {
                return cause.getMessage();
            }
        }
        return LogSafe.exceptionTrace(failure);
    }
}
