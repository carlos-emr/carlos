/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from TicklerList2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.dto.TicklerLinkDTO;
import io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO;
import io.github.carlos_emr.carlos.tickler.service.TicklerListViewModel.Link;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What a user sees of the attachments of ticklers. It is made for one page of the list and asks each question once: the
 * ticklers of a page are often about the same patients.
 */
final class TicklerLinkResolver {

    private static final String TICKLER = "_tickler";

    private final SecurityInfoManager security;
    private final TicklerAttachmentService attachments;
    private final LoggedInInfo user;
    private final Map<List<Object>, Boolean> answers = new HashMap<>();
    private final Map<Integer, Map<String, String>> formNames = new HashMap<>();

    TicklerLinkResolver(SecurityInfoManager security, TicklerAttachmentService attachments, LoggedInInfo user) {
        this.security = security;
        this.attachments = attachments;
        this.user = user;
    }

    /** The attachments to show. An item that was moved to another patient since it was attached is not among them. */
    List<Link> linksOf(TicklerListDTO tickler) {
        if (tickler.getLinks() == null) {
            return List.of();
        }
        Integer patient = tickler.getDemographicNo();
        return tickler.getLinks().stream().filter(link -> isStillOf(patient, link)).map(link -> shown(patient, link)).toList();
    }

    /** An attachment whose kind or number is not stored cannot be checked, and stays. */
    private boolean isStillOf(Integer patient, TicklerLinkDTO link) {
        DocumentType type = DocumentType.fromType(link.getDocType());
        if (type == null || link.getTableId() == null) {
            return true;
        }
        int item = link.getTableId().intValue();
        String source = String.valueOf(link.getLabType());
        return answers.computeIfAbsent(List.of("owner", type, item, source, String.valueOf(patient)),
                _ -> attachments.belongsToPatient(user, type, item, link.getLabType(), patient));
    }

    private Link shown(Integer patient, TicklerLinkDTO link) {
        if (!isReadable(patient, link)) {
            return Link.closed(link.getTableName());
        }
        String formName = TicklerLinkDTO.TABLE_NAME_FORM.equals(link.getTableName()) ? formName(patient, link) : null;
        return new Link(link.getTableName(), link.getId(), link.getTableId(), formName, null);
    }

    /**
     * An attachment is open to a user who may read ticklers of this patient and items of its kind. For a document its own
     * program and queue count too, as in its viewer.
     */
    private boolean isReadable(Integer patient, TicklerLinkDTO link) {
        if (!mayRead(TICKLER, patient)) {
            return false;
        }
        DocumentType type = DocumentType.fromType(link.getDocType());
        if (type == null) {
            return true;
        }
        if (!mayRead(TicklerAttachmentService.readSecurityObject(type), patient)) {
            return false;
        }
        return type != DocumentType.DOC || link.getTableId() != null && answers.computeIfAbsent(
                List.of("document", link.getTableId()), _ -> attachments.canReadDocument(user, link.getTableId().intValue()));
    }

    private boolean mayRead(String object, Integer patient) {
        String number = patient == null ? null : patient.toString();
        return answers.computeIfAbsent(List.of("right", object, String.valueOf(number)),
                _ -> security.hasPrivilege(user, object, SecurityInfoManager.READ, number));
    }

    /** The number of a form alone does not say which form it is. Without a name the page shows it without a link. */
    private String formName(Integer patient, TicklerLinkDTO link) {
        return patient == null ? null : formNames.computeIfAbsent(patient, _ -> attachments.formNamesByFormId(user, patient))
                .get(String.valueOf(link.getTableId()));
    }
}
