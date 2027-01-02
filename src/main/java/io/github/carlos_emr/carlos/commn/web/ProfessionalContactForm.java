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
 * Modifications made by CARLOS Contributors in 2026: retain unknown contact consent through edits.
 * Modifications by CARLOS Contributors, 2026: rewritten from Contact2Action.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import java.util.Objects;

import io.github.carlos_emr.carlos.commn.model.DemographicContact;

/**
 * What the editor of a professional sends beside the fields of {@link ContactForm}.
 *
 * @param cpso                  the number at the college, or the referral number of a specialist
 * @param contactType           {@link DemographicContact#TYPE_CONTACT}, also when nothing was sent, or
 *                              {@link DemographicContact#TYPE_PROFESSIONALSPECIALIST}
 * @param demographicContactId  the member of a patient's health care team for whom the editor is open, 0 without one
 * @param specialistEditVersion the version of the specialist that the editor showed
 * @since 2026-12-29
 */
public record ProfessionalContactForm(String specialty, String cpso, String systemId, Integer contactType,
                                      Integer demographicContactId, String specialistEditVersion) {

    public ProfessionalContactForm {
        contactType = Objects.requireNonNullElse(contactType, DemographicContact.TYPE_CONTACT);
        demographicContactId = Objects.requireNonNullElse(demographicContactId, 0);
    }
}
