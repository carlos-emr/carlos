/*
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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;

/**
 * What a user wants a tickler to be.
 *
 * @param ticklerNo           the tickler
 * @param assignedTo          the number of the provider who has to do it
 * @param comment             a comment to add; empty or {@code null} for none
 * @param version             the version of the tickler that the form showed, see {@link TicklerEditVersion}; empty or
 *                            {@code null} if the form does not say
 * @param attachments         the attachments it has to have; {@code null} leaves them as they are
 * @param renderedAttachments the attachments that the form showed; {@code null} if the form does not say
 */
public record TicklerEditCommand(Integer ticklerNo, Tickler.STATUS status, Tickler.PRIORITY priority, String assignedTo,
                                 Date serviceDate, String comment, String version,
                                 Map<DocumentType, Set<String>> attachments,
                                 Map<DocumentType, Set<String>> renderedAttachments) {
}
