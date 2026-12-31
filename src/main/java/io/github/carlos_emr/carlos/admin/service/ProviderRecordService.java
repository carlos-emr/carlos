/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.admin.web.ProviderRecordForm;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Adds and changes the records of providers: the number is checked against the ranges of the installation, the record is stored,
 * and then the log, ONE ID and SMART hear about it.
 */
@Service
public class ProviderRecordService {

    private final ProviderNumberRangeValidator ranges;
    private final ProviderSitePersister sites;
    private final ProviderRecordPersister records;
    private final PrivilegeChangeNotificationService notices;

    public ProviderRecordService(ProviderNumberRangeValidator ranges, ProviderSitePersister sites,
                                 ProviderRecordPersister records, PrivilegeChangeNotificationService notices) {
        this.ranges = ranges;
        this.sites = sites;
        this.records = records;
        this.notices = notices;
    }

    /**
     * @param started told in the transaction, before anything is written
     * @return why the number was refused, and nothing is stored; or nothing
     */
    public Optional<ProviderNumberRefusal> add(LoggedInInfo user, CheckedProviderRecord checked, ProviderRecordForm form,
                                               String ip, Runnable started) {
        String number = checked.provider().getProviderNo();
        Optional<ProviderNumberRefusal> refusal = ranges.check(number, form.provider_type(), form.workingSites());
        if (refusal.isPresent()) {
            return refusal;
        }
        if (!records.add(user, checked, form, started)) {
            return Optional.of(ProviderNumberRefusal.inUse());
        }
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.ADD, "adminAddUser", number, ip);
        return Optional.empty();
    }

    /**
     * @param session the administrator's own, which goes on
     * @return why the number was refused, and nothing is stored; or nothing
     */
    public Optional<ProviderNumberRefusal> update(LoggedInInfo user, CheckedProviderRecord checked, ProviderRecordForm form,
                                                  String ip, HttpSession session) {
        String number = checked.provider().getProviderNo();
        Set<Integer> working = new LinkedHashSet<>(sites.keptSites(user, number));
        working.addAll(form.workingSites());
        Optional<ProviderNumberRefusal> refusal = ranges.check(number, form.provider_type(), working);
        if (refusal.isPresent()) {
            return refusal;
        }
        boolean signInsEnded = records.update(user, checked, form, session);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.UPDATE, "adminUpdateUser", number, ip);
        // The end of the sign-ins has told ONE ID and SMART already.
        if (!signInsEnded) {
            notices.providerChanged(number, user, ip);
        }
        return Optional.empty();
    }
}
