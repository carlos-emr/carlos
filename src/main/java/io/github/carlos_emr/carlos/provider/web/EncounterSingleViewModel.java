/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerencountersingle.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * View model for the legacy single encounter view ({@code provider/providerencountersingle.jsp}).
 *
 * @param encounterDate    String formatted encounter date
 * @param encounterTime    String formatted encounter time
 * @param subject          String encounter subject, or empty when the JSP should render the localized unknown label
 * @param xmlUsername      String recording provider username from {@code xml_username}
 * @param attachments      List&lt;Attachment&gt; validated attachment links parsed from {@code encounterattachment}
 * @param showingTemplates boolean whether template bodies are shown instead of {@code xmlContent}
 * @param templateValues   List&lt;String&gt; non-null encounter template bodies when {@code showingTemplates} is true
 * @param xmlContent       String encounter note content from {@code xml_content}
 * @param printPreviewUrl  String context-relative local address for the print preview popup
 * @since 2026-12-31
 */
public record EncounterSingleViewModel(
        String encounterDate,
        String encounterTime,
        String subject,
        String xmlUsername,
        List<Attachment> attachments,
        boolean showingTemplates,
        List<String> templateValues,
        String xmlContent,
        String printPreviewUrl) {

    public EncounterSingleViewModel {
        attachments = List.copyOf(attachments);
        templateValues = List.copyOf(templateValues);
    }

    /**
     * One validated encounter attachment link.
     *
     * @param label String display label
     * @param url   String validated HTTP(S) or relative URL
     */
    public record Attachment(String label, String url) {
    }
}
