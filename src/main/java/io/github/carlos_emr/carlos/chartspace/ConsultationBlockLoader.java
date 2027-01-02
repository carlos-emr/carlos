/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.chartspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.function.BiFunction;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctViewConsultationRequestsUtil;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Consultations block (#4349).
 *
 * <p>Lists what the legacy eChart's Consultations box lists ({@code EctDisplayConsultController}): the
 * patient's consultation requests in that box's order, each labelled "Service - Specialist" and
 * dated by its referral date. A request older than the provider's warning period
 * ({@link UserProperty#CONSULTATION_TIME_PERIOD_WARNING}) that is not completed is flagged
 * {@link RowFlag#OVERDUE}. Each opens the legacy request.</p>
 *
 * @since 2026-11-30
 */
@Service
public class ConsultationBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "consultations";

    /** The legacy "completed" status, which never shows as overdue. */
    static final String COMPLETED = "4";

    private final SecurityInfoManager securityInfoManager;
    private final UserPropertyDAO userPropertyDao;
    private final BiFunction<LoggedInInfo, Integer, EctViewConsultationRequestsUtil> requests;

    @Autowired
    public ConsultationBlockLoader(SecurityInfoManager securityInfoManager, UserPropertyDAO userPropertyDao,
                                   ConsultationRequestDao consultationRequestDao,
                                   DemographicManager demographicManager,
                                   ProviderDao providerDao,
                                   ConsultationRequestExtDao consultationRequestExtDao) {
        this(securityInfoManager, userPropertyDao, (info, demographicNo) -> {
            EctViewConsultationRequestsUtil util = new EctViewConsultationRequestsUtil(
                    consultationRequestDao, demographicManager, providerDao, consultationRequestExtDao);
            // false only when the read failed (loadFailed): the box says so rather than show none.
            return util.estConsultationVecByDemographic(info, String.valueOf(demographicNo)) ? util : null;
        });
    }

    /** Test seam: {@code requests} replaces the consultation read; it answers {@code null} when the read failed. */
    ConsultationBlockLoader(SecurityInfoManager securityInfoManager, UserPropertyDAO userPropertyDao,
                            BiFunction<LoggedInInfo, Integer, EctViewConsultationRequestsUtil> requests) {
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDao = userPropertyDao;
        this.requests = requests;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_con", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        EctViewConsultationRequestsUtil found = requests.apply(info, demographicNo);
        if (found == null) {
            return new RowBlockDto(BlockStatus.ERROR, List.of());
        }
        Date cutoff = cutoff(info.getLoggedInProviderNo());
        List<RowBlockDto.Row> rows = new ArrayList<>();
        int count = found.ids == null ? 0 : found.ids.size();
        // The legacy box lists the requests from the last one read to the first.
        for (int idx = count - 1; idx >= 0; --idx) {
            String status = at(found.status, idx);
            Date date = referralDate(at(found.date, idx));
            List<RowFlag> flags = date != null && date.before(cutoff) && !COMPLETED.equals(status)
                    ? List.of(RowFlag.OVERDUE) : List.of();
            String path = "/encounter/ViewRequest?de=" + demographicNo + "&requestId="
                    + URLEncoder.encode(at(found.ids, idx), StandardCharsets.UTF_8);
            rows.add(new RowBlockDto.Row(
                    EctViewConsultationRequestsUtil.referralLabel(at(found.service, idx), at(found.vSpecialist, idx)),
                    "", RowBlockDto.isoDay(date), "", path, flags, List.of(
                            new RowBlockDto.Detail("service", at(found.service, idx)),
                            new RowBlockDto.Detail("consultant", at(found.vSpecialist, idx)),
                            new RowBlockDto.Detail("consultStatus", status),
                            new RowBlockDto.Detail("urgency", at(found.urgency, idx)),
                            new RowBlockDto.Detail("appointment", at(found.apptDate, idx)))));
        }
        return RowBlockDto.of(rows);
    }

    /** The start of the provider's warning period: requests referred before it are overdue. */
    private Date cutoff(String providerNo) {
        UserProperty period = userPropertyDao.getProp(providerNo, UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
        String value = period == null ? null : period.getValue();
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.MONTH, -ConsultationWarningPeriod.monthsOrDefault(
                value == null || value.isBlank() ? null : value));
        return calendar.getTime();
    }

    private static Date referralDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(value);
        } catch (ParseException unparseable) {
            return null;
        }
    }

    private static String at(List<String> values, int idx) {
        return values == null || idx >= values.size() || values.get(idx) == null ? "" : values.get(idx);
    }
}
