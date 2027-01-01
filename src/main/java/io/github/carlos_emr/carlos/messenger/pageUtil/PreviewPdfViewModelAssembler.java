/**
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles the view model for {@code messenger/generatePreviewPDF.jsp}, checking per-item
 * privileges before querying any patient name or legacy encounter metadata.
 *
 * @since 2026-12-31
 */
@Service
public class PreviewPdfViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final EChartDao eChartDao;

    /**
     * Creates a new preview-PDF chooser view model assembler.
     *
     * @param securityInfoManager SecurityInfoManager used for patient and per-item read checks
     * @param demographicManager  DemographicManager used to load the patient name when authorized
     * @param eChartDao           EChartDao used to inspect legacy encounter availability when authorized
     */
    public PreviewPdfViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DemographicManager demographicManager,
            EChartDao eChartDao) {
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.eChartDao = eChartDao;
    }

    /**
     * Checks whether the user may access the named patient's record.
     *
     * @param user          LoggedInInfo authenticated caller
     * @param demographicNo int validated patient identifier
     * @return boolean {@code true} when access to the patient record is permitted
     */
    public boolean canAccessPatient(LoggedInInfo user, int demographicNo) {
        return securityInfoManager.isAllowedAccessToPatientRecord(user, demographicNo);
    }

    /**
     * Builds the chooser view model for an authorized patient.
     *
     * @param user          LoggedInInfo authenticated caller
     * @param demographicNo int validated patient identifier
     * @param attachmentKey String raw compose-window key parameter, dropped when malformed
     * @param locale        Locale negotiated bundle locale matching {@link MsgAttachPDFController}
     * @param contextPath   String servlet context path
     * @return PreviewPdfViewModel ready for rendering
     */
    public PreviewPdfViewModel assemble(
            LoggedInInfo user,
            int demographicNo,
            String attachmentKey,
            Locale locale,
            String contextPath) {
        String canonicalNo = String.valueOf(demographicNo);
        boolean canDemographic = MsgPdfAttachmentResolver.canReadItem(
                securityInfoManager, user, MsgPdfAttachmentResolver.Item.DEMOGRAPHIC, demographicNo);
        boolean canCurrentEncounter = MsgPdfAttachmentResolver.canReadItem(
                securityInfoManager, user, MsgPdfAttachmentResolver.Item.CURRENT_ENCOUNTER, demographicNo);
        boolean canEncounter = MsgPdfAttachmentResolver.canReadItem(
                securityInfoManager, user, MsgPdfAttachmentResolver.Item.ENCOUNTER, demographicNo);
        boolean canPrescriptions = MsgPdfAttachmentResolver.canReadItem(
                securityInfoManager, user, MsgPdfAttachmentResolver.Item.PRESCRIPTIONS, demographicNo);

        String demoName = "";
        if (canDemographic) {
            Demographic demo = demographicManager.getDemographic(user, canonicalNo);
            if (demo != null) {
                demoName = demo.getLastName() + ", " + demo.getFirstName();
            }
        }

        Optional<MsgPdfAttachmentResolver.Attachment> encounter = canEncounter
                ? new MsgPdfAttachmentResolver(eChartDao).resolve(
                        MsgPdfAttachmentResolver.Item.ENCOUNTER,
                        demographicNo,
                        "",
                        MsgPdfAttachmentResolver.labels(locale))
                : Optional.empty();
        String encounterTitle = encounter.map(MsgPdfAttachmentResolver.Attachment::title).orElse("");
        String safeKey = MsgAttachmentStaging.isKey(attachmentKey) ? attachmentKey : "";
        String exitConfirm = LocaleUtils.getMessage(locale, "messenger.generatePreviewPDF.confirmClose");
        String ctx = contextPath == null ? "" : contextPath;
        PreviewPdfViewModel.Settings settings = new PreviewPdfViewModel.Settings(
                ctx + "/messenger/PreviewChartItem",
                ctx + "/messenger/Doc2PDF",
                exitConfirm);
        return new PreviewPdfViewModel(
                locale,
                locale.getLanguage(),
                canonicalNo,
                safeKey,
                demoName,
                canDemographic,
                canCurrentEncounter,
                encounter.isPresent(),
                encounterTitle,
                canPrescriptions,
                settings);
    }
}
