/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import org.springframework.web.bind.annotation.BindParam;

/**
 * Whose claims of which days a simulation reads.
 *
 * @param providers   the number of one provider, or "all"
 * @param today       stands in for an end that is left empty
 * @param summaryView "on" for one line for each provider
 */
public record OhipSimulationForm(String providers, @BindParam("xml_vdate") String start,
                                 @BindParam("xml_appointment_date") String end, @BindParam("curDate") String today,
                                 String summaryView) {

    public boolean isSummary() {
        return "on".equals(summaryView);
    }
}
