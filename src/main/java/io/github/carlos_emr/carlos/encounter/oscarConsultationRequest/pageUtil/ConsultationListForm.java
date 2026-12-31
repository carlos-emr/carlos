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


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

/**
 * What limits and sorts the list of consultation requests. The page reads the numbers for its pages itself.
 *
 * @param sendTo           the team, {@code -1} for requests without one
 * @param searchDate       {@code 1} when the dates limit the appointment, else they limit the referral
 * @param consultantId     text, so that a value that names no consultant is ignored instead of refused
 * @param filterProviderNo the provider who is responsible for the patient
 */
public record ConsultationListForm(String sendTo, String startDate, String endDate, String orderby, String desc,
                                   String searchDate, String consultantId, String filterProviderNo) {
}
