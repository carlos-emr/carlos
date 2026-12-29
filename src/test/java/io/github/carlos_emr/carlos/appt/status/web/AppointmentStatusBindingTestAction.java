/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.appt.status.web;

/**
 * Test-only action that lets the real Struts interceptor stack bind inherited
 * appointment-status properties without executing production action logic.
 */
public class AppointmentStatusBindingTestAction extends AppointmentStatus2Action {

    @Override
    public String execute() {
        return NONE;
    }
}
