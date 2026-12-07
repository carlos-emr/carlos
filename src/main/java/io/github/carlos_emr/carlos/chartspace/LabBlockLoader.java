/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayLabAction22Action;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Labs block (#4349).
 *
 * <p>Lists what the legacy eChart's Lab Result box lists ({@link EctDisplayLabAction22Action}): the
 * latest visible version of each of the patient's labs, in that box's order, with the abnormal
 * flag, whether the signed-in provider has opened it, and the legacy viewer for its lab type.</p>
 *
 * <p>Reads go through {@link CommonLabResultData}, as the legacy box's do; nothing is logged here.</p>
 *
 * @since 2026-11-30
 */
@Service
public class LabBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "labs";

    private final SecurityInfoManager securityInfoManager;
    private final LabReads reads;

    @Autowired
    public LabBlockLoader(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao) {
        this(securityInfoManager, new LegacyLabReads(oscarLogDao));
    }

    /** Test seam: {@code reads} replaces the lab reads. */
    LabBlockLoader(SecurityInfoManager securityInfoManager, LabReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_lab", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        // The legacy box's order: the latest visible versions, in LabResultData's own order.
        List<LabResultData> labs = new ArrayList<>(reads.latestLabs(info, demographicNo));
        Collections.sort(labs);
        String providerNo = info.getLoggedInProviderNo();
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (LabResultData lab : labs) {
            Date date = reads.serviceDate(info, lab);
            List<RowFlag> flags = new ArrayList<>();
            if (lab.isAbnormal()) {
                flags.add(RowFlag.ABNORMAL);
            }
            if (!reads.hasRead(providerNo, lab.getSegmentID())) {
                flags.add(RowFlag.UNREAD);
            }
            rows.add(new RowBlockDto.Row(displayName(lab), "",
                    date == null ? "" : new SimpleDateFormat("yyyy-MM-dd").format(date), "",
                    viewerPath(lab, demographicNo, providerNo), flags, List.of(
                            new RowBlockDto.Detail("discipline", lab.getDiscipline()),
                            new RowBlockDto.Detail("orderedBy", lab.getRequestingClient()))));
        }
        return RowBlockDto.of(rows);
    }

    static String displayName(LabResultData lab) {
        String label = lab.getLabel();
        return label == null || label.isEmpty() ? lab.getDiscipline() : label;
    }

    /** The legacy box's viewer for the lab's type. */
    static String viewerPath(LabResultData lab, int demographicNo, String providerNo) {
        String common = "demographicId=" + demographicNo + "&providerNo=" + enc(providerNo)
                + "&segmentID=" + enc(lab.getSegmentID()) + "&multiID=" + enc(lab.multiLabId);
        if (lab.isMDS()) {
            return "/oscarMDS/ViewSegmentDisplay?" + common + "&status=" + enc(lab.getReportStatus());
        }
        if (lab.isCML()) {
            return "/lab/CA/ON/ViewCMLDisplay?" + common;
        }
        if (lab.isHL7TEXT()) {
            return "/lab/CA/ALL/ViewLabDisplay?" + common;
        }
        return "/lab/CA/BC/ViewLabDisplay?" + common;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    /** The reads the block makes, so a unit test can supply them. */
    interface LabReads {

        List<LabResultData> latestLabs(LoggedInInfo info, int demographicNo);

        /** The lab's service date, else its stored date; {@code null} when neither is known. */
        Date serviceDate(LoggedInInfo info, LabResultData lab);

        boolean hasRead(String providerNo, String segmentId);
    }

    /** The legacy box's reads. Stateless: the loader is a shared bean. */
    static final class LegacyLabReads implements LabReads {

        private final OscarLogDao oscarLogDao;

        LegacyLabReads(OscarLogDao oscarLogDao) {
            this.oscarLogDao = oscarLogDao;
        }

        @Override
        public List<LabResultData> latestLabs(LoggedInInfo info, int demographicNo) {
            List<LabResultData> all = new CommonLabResultData().populateLabResultsData(info, "",
                    String.valueOf(demographicNo), "", "", "", "U");
            return CommonLabResultData.latestVisibleVersions(all);
        }

        @Override
        public Date serviceDate(LoggedInInfo info, LabResultData lab) {
            Date date = new EctDisplayLabAction22Action.ServiceDateLoader(lab).determineResultDate(info);
            return date != null ? date : lab.getDateObj();
        }

        @Override
        public boolean hasRead(String providerNo, String segmentId) {
            return oscarLogDao.hasRead(providerNo, "lab", segmentId);
        }
    }
}
