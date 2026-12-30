/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;
import java.util.ArrayList;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingEdtObecOutputSpecificationRecordDto;
import io.github.carlos_emr.carlos.commn.dao.BatchEligibilityDao;
import io.github.carlos_emr.carlos.commn.model.BatchEligibility;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
/**
 * Parses fixed-format Ontario EDT OBEC output specification files.
 *
 * <p>The parser models report data so callers can inspect and render records
 * without duplicating report conventions in JSPs.</p>
 */

public class BillingEdtObecOutputSpecificationParser {

    /** OBEC unauthorized-validation-user codes 9A-9M (case-sensitive); not numeric, but valid. */
    private static final Pattern UNAUTHORIZED_USER_CODE = Pattern.compile("9[A-M]");

    private final BatchEligibilityDao batchEligibilityDao;
    private final DemographicManager demographicManager;
    private final ProviderDao providerDao;

    ArrayList<BillingEdtObecOutputSpecificationRecordDto> edtObecOutputSpecificationRecords = new ArrayList<BillingEdtObecOutputSpecificationRecordDto>();
    public boolean verdict = true;
    // A truncated record can mean the entire file is unreliable. Count all
    // candidate records, but expose no rows for application after a failure.
    private int attemptedRecordCount;
    private String failureReason;

    public BillingEdtObecOutputSpecificationParser(LoggedInInfo loggedInInfo, FileInputStream file,
                                                        BatchEligibilityDao batchEligibilityDao,
                                                        DemographicManager demographicManager,
                                                        ProviderDao providerDao) {
        this(loggedInInfo, file, batchEligibilityDao, demographicManager, providerDao, "unknown");
    }

    public BillingEdtObecOutputSpecificationParser(LoggedInInfo loggedInInfo, FileInputStream file,
                                                        BatchEligibilityDao batchEligibilityDao,
                                                        DemographicManager demographicManager,
                                                        ProviderDao providerDao,
                                                        String sourceName) {
        this.batchEligibilityDao = batchEligibilityDao;
        this.demographicManager = demographicManager;
        this.providerDao = providerDao;
        init(loggedInInfo, file, sourceName);
    }

    public boolean init(LoggedInInfo loggedInInfo, FileInputStream file) {
        return init(loggedInInfo, file, "unknown");
    }

    public boolean init(LoggedInInfo loggedInInfo, FileInputStream file, String sourceName) {

        String nextline;
        attemptedRecordCount = 0;
        verdict = true;
        failureReason = null;
        edtObecOutputSpecificationRecords.clear();

        try (BufferedReader input = new BufferedReader(new InputStreamReader(file))) {

            while ((nextline = input.readLine()) != null) {
                if (!nextline.isBlank()) {
                    attemptedRecordCount++;
                    if (!verdict) {
                        continue;
                    }
                    // CARLOS accepts the short response plus space padding, or the
                    // extended layout through column 105. Never shift field offsets.
                    if (nextline.length() < 14 || (nextline.length() < 105
                            && !nextline.substring(14).matches(" *"))) {
                        reject("Invalid record length at record " + attemptedRecordCount);
                        continue;
                    }
                    String obecHIN = nextline.substring(0, 10);
                    String obecVer = nextline.substring(10, 12);
                    String obecResponse = nextline.substring(12, 14);
                    boolean unauthorized = UNAUTHORIZED_USER_CODE.matcher(obecResponse).matches();
                    if (!unauthorized && !obecResponse.matches("[0-9]{2}")) {
                        reject("Invalid response code at record " + attemptedRecordCount);
                        continue;
                    }
                    BillingEdtObecOutputSpecificationRecordDto osBean = new BillingEdtObecOutputSpecificationRecordDto(obecHIN, obecVer, obecResponse);

                    List<Demographic> demos = demographicManager.searchByHealthCard(loggedInInfo, obecHIN);
                    if (!demos.isEmpty()) {
                        Demographic demo = demos.get(0);
                        osBean.setLastName(demo.getLastName());
                        osBean.setFirstName(demo.getFirstName());
                        osBean.setDOB(demo.getDateOfBirth());
                        osBean.setSex(demo.getSex());

                        Provider provider = providerDao.getProvider(StringUtils.trimToNull(demo.getProviderNo()));

                        if (provider != null) {
                            osBean.setIdentifier(provider.getLastName());
                        }
                    }
                    // Retain 9A-9M for the apply report without a numeric lookup.
                    if (!unauthorized) {
                        BatchEligibility batchEligibility = batchEligibilityDao.find(Integer.parseInt(obecResponse));

                        if (batchEligibility != null) {
                            osBean.setMOH(batchEligibility.getMOHResponse());
                        }
                    }

                    if (nextline.length() >= 105) {
                        osBean.setExpiry(nextline.substring(27, 35));
                        osBean.setSecondName(nextline.substring(85, 105));
                    }

                    edtObecOutputSpecificationRecords.add(osBean);
                }
            }
        } catch (IOException ioe) {
            reject("Read failed after " + attemptedRecordCount + " record(s)");
            MiscUtils.getLogger().error("EDT/OBEC read failed (file={}, records={})",
                    LogSafe.sanitize(sourceName), attemptedRecordCount, ioe);
        }
        return verdict;
    }

    private void reject(String reason) {
        verdict = false;
        edtObecOutputSpecificationRecords.clear();
        failureReason = reason;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public java.util.List<BillingEdtObecOutputSpecificationRecordDto> getEdtObecOutputSpecificationRecords() {
        return edtObecOutputSpecificationRecords;
    }

    public int getAttemptedRecordCount() {
        return attemptedRecordCount;
    }

}
