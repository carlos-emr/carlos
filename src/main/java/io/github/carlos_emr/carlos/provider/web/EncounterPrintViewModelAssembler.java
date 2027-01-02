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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerencounterprint.jsp
 * and WEB-INF/jsp/provider/providerencountersingle.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringTokenizer;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Encounter;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.provider.web.EncounterSingleViewModel.Attachment;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles view models for the legacy single encounter and encounter print views.
 *
 * @since 2026-12-31
 */
@Service
public class EncounterPrintViewModelAssembler {

    private final EncounterTemplateDao encounterTemplateDao;

    /**
     * Creates a new assembler.
     *
     * @param encounterTemplateDao EncounterTemplateDao used when rendering encounter templates
     */
    public EncounterPrintViewModelAssembler(EncounterTemplateDao encounterTemplateDao) {
        this.encounterTemplateDao = encounterTemplateDao;
    }

    /**
     * Builds the view model for {@code provider/providerencountersingle.jsp}.
     *
     * @param encounter     Encounter authorized encounter entity
     * @param encounterNo   String requested {@code encounter_no} parameter
     * @param demographicNo String requested {@code demographic_no} parameter
     * @param username      String requested {@code username} parameter
     * @param templateName  String optional {@code template} parameter
     * @return EncounterSingleViewModel immutable page model
     */
    public EncounterSingleViewModel assembleSingle(
            Encounter encounter,
            String encounterNo,
            String demographicNo,
            String username,
            String templateName) {
        String content = encounter == null ? "" : Objects.toString(encounter.getContent(), "");
        String rawAttachment = encounter == null ? "" : Objects.toString(encounter.getEncounterAttachment(), "");
        String date = encounter == null || encounter.getEncounterDate() == null
                ? "" : Objects.toString(ConversionUtils.toDateString(encounter.getEncounterDate()), "");
        String time = encounter == null || encounter.getEncounterTime() == null
                ? "" : Objects.toString(ConversionUtils.toTimeString(encounter.getEncounterTime()), "");
        String subject = encounter == null ? "" : Objects.toString(encounter.getSubject(), "");
        String xmlContent = xmlField(content, "xml_content");
        String xmlUsername = xmlField(content, "xml_username");

        boolean showingTemplates = templateName != null && !".".equals(templateName);
        List<String> templateValues = showingTemplates ? loadTemplateValues(templateName) : List.of();
        String printPreviewUrl = LocalAddress.of("/provider/ViewProviderEncounterPrint")
                .with("encounter_no", Objects.toString(encounterNo, ""))
                .with("demographic_no", Objects.toString(demographicNo, ""))
                .with("username", Objects.toString(username, ""))
                .toString();

        return new EncounterSingleViewModel(
                date,
                time,
                subject,
                xmlUsername,
                parseAttachments(rawAttachment),
                showingTemplates,
                templateValues,
                xmlContent,
                printPreviewUrl);
    }

    /**
     * Builds the view model for {@code provider/providerencounterprint.jsp}.
     *
     * @param encounter Encounter authorized encounter entity
     * @return EncounterPrintViewModel immutable page model
     */
    public EncounterPrintViewModel assemblePrint(Encounter encounter) {
        String content = encounter == null ? "" : Objects.toString(encounter.getContent(), "");
        String subject = encounter == null ? null : encounter.getSubject();
        String date = encounter == null || encounter.getEncounterDate() == null
                ? "" : Objects.toString(ConversionUtils.toDateString(encounter.getEncounterDate()), "");
        String time = encounter == null || encounter.getEncounterTime() == null
                ? "" : Objects.toString(ConversionUtils.toTimeString(encounter.getEncounterTime()), "");
        String reason = subject != null && subject.length() >= 2
                ? subject.substring(2).replace("|", " ")
                : "";

        return new EncounterPrintViewModel(
                date,
                time,
                reason,
                xmlField(content, "xml_name"),
                xmlField(content, "xml_hp"),
                xmlField(content, "xml_address"),
                xmlField(content, "xml_dob"),
                xmlField(content, "xml_age"),
                xmlField(content, "xml_sex"),
                xmlField(content, "xml_roster"),
                xmlField(content, "xml_hin"),
                xmlField(content, "xml_ver"),
                xmlField(content, "xml_fd"),
                xmlField(content, "xml_Problem_List"),
                xmlField(content, "xml_Medication"),
                xmlField(content, "xml_Alert"),
                xmlField(content, "xml_Family_Social_History"),
                xmlField(content, "xml_content"),
                xmlField(content, "xml_username"));
    }

    private List<String> loadTemplateValues(String templateName) {
        List<EncounterTemplate> templates = encounterTemplateDao.findByName(templateName);
        if (templates == null || templates.isEmpty()) {
            return List.of();
        }
        List<String> values = new ArrayList<>(templates.size());
        for (EncounterTemplate template : templates) {
            if (template != null && template.getEncounterTemplateValue() != null) {
                values.add(template.getEncounterTemplateValue());
            }
        }
        return values;
    }

    /**
     * Parses legacy {@code <label>url>} attachment tokens while tolerating malformed input and rejecting unsafe schemes.
     *
     * @param encounterAttachment String raw {@code encounterattachment} column value
     * @return List&lt;Attachment&gt; parsed safe attachments
     */
    static List<Attachment> parseAttachments(String encounterAttachment) {
        if (encounterAttachment == null || encounterAttachment.isBlank()) {
            return List.of();
        }
        List<Attachment> attachments = new ArrayList<>();
        StringTokenizer tokenizer = new StringTokenizer(encounterAttachment);
        while (tokenizer.hasMoreTokens()) {
            String rawLabel = tokenizer.nextToken(">").trim();
            if (!tokenizer.hasMoreTokens()) {
                break;
            }
            String rawUrl = tokenizer.nextToken("<");
            if (rawLabel.length() < 2 || rawUrl.length() < 2) {
                if (tokenizer.hasMoreTokens()) {
                    tokenizer.nextToken(">");
                }
                continue;
            }
            String label = rawLabel.substring(1);
            String url = rawUrl.substring(1).trim();
            if (isSafeAttachmentUrl(url)) {
                attachments.add(new Attachment(label, url));
            }
            if (tokenizer.hasMoreTokens()) {
                tokenizer.nextToken(">");
            }
        }
        return attachments;
    }

    private static boolean isSafeAttachmentUrl(String url) {
        if (url.isEmpty() || url.startsWith("//") || url.startsWith("/\\") || url.startsWith("\\\\")
                || url.indexOf('\r') >= 0 || url.indexOf('\n') >= 0) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return true;
        }
        int colon = url.indexOf(':');
        if (colon < 0) {
            return true;
        }
        int firstDelimiter = firstDelimiterIndex(url);
        return firstDelimiter >= 0 && colon > firstDelimiter;
    }

    private static int firstDelimiterIndex(String value) {
        int best = -1;
        for (char delimiter : new char[] {'/', '?', '#'}) {
            int idx = value.indexOf(delimiter);
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }

    private static String xmlField(String content, String tagName) {
        return Objects.toString(SxmlMisc.getXmlContent(content, tagName), "");
    }
}
