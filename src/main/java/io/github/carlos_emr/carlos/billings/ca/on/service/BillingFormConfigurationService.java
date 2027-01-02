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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlBillingType;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;

/**
 * Atomic boundary for the {@code Manage Billing Form / Location}
 * configuration mutations. Each method bundles the multi-row write under a
 * single {@code @Transactional} boundary so a mid-loop failure rolls every
 * write back rather than leaving the table inconsistent.
 *
 * @since 2026-04-30
 */
@Service
@Transactional
public class BillingFormConfigurationService {

    /** What a new form starts with: it can be edited only if each of its groups has a service code. */
    private static final String FIRST_SERVICE_CODE = "A007A";
    private static final String FIRST_DIAGNOSIS = "000";
    private static final String ACTIVE = "A";

    private final CtlBillingServiceDao ctlBillingServiceDao;
    private final CtlDiagCodeDao ctlDiagCodeDao;
    private final CtlBillingTypeDao ctlBillingTypeDao;
    private final CtlBillingServicePremiumDao ctlBillingServicePremiumDao;
    private final ClinicLocationDao clinicLocationDao;

    public BillingFormConfigurationService(CtlBillingServiceDao ctlBillingServiceDao,
                                           CtlDiagCodeDao ctlDiagCodeDao,
                                           CtlBillingTypeDao ctlBillingTypeDao,
                                           CtlBillingServicePremiumDao ctlBillingServicePremiumDao,
                                           ClinicLocationDao clinicLocationDao) {
        this.ctlBillingServiceDao = ctlBillingServiceDao;
        this.ctlDiagCodeDao = ctlDiagCodeDao;
        this.ctlBillingTypeDao = ctlBillingTypeDao;
        this.ctlBillingServicePremiumDao = ctlBillingServicePremiumDao;
        this.clinicLocationDao = clinicLocationDao;
    }

    /**
     * Atomically remove every CtlBillingService + CtlDiagCode +
     * CtlBillingType row for the given service-type id. Mid-loop failure
     * rolls back every prior remove.
     */
    public void deleteServiceTypeAndCascade(String typeid) {
        for (CtlBillingService b : ctlBillingServiceDao.findByServiceType(typeid)) {
            ctlBillingServiceDao.remove(b.getId());
        }
        for (CtlDiagCode d : ctlDiagCodeDao.findByServiceType(typeid)) {
            ctlDiagCodeDao.remove(d.getId());
        }
        ctlBillingTypeDao.remove(typeid);
    }

    /**
     * Atomically replace every CtlBillingService row for the
     * given service-type id with the supplied list.
     */
    public void replaceServiceCodes(String typeid, List<CtlBillingService> replacement) {
        for (CtlBillingService b : ctlBillingServiceDao.findByServiceType(typeid)) {
            ctlBillingServiceDao.remove(b.getId());
        }
        for (CtlBillingService cbs : replacement) {
            ctlBillingServiceDao.persist(cbs);
        }
    }

    /**
     * Atomically replace every CtlDiagCode row for the given
     * service-type id with the supplied list.
     */
    public void replaceDiagCodes(String typeid, List<CtlDiagCode> replacement) {
        for (CtlDiagCode d : ctlDiagCodeDao.findByServiceType(typeid)) {
            ctlDiagCodeDao.remove(d.getId());
        }
        for (CtlDiagCode cdc : replacement) {
            ctlDiagCodeDao.persist(cdc);
        }
    }

    /**
     * Atomically persist a batch of premium service-code rows.
     */
    public void addPremiumServiceCodes(List<CtlBillingServicePremium> premiums) {
        for (CtlBillingServicePremium p : premiums) {
            ctlBillingServicePremiumDao.persist(p);
        }
    }

    /**
     * Atomically remove every premium row matching any of the
     * given service codes.
     */
    public void removePremiumServiceCodes(List<String> serviceCodes) {
        for (String code : serviceCodes) {
            for (CtlBillingServicePremium b : ctlBillingServicePremiumDao.findByServiceCode(code)) {
                ctlBillingServicePremiumDao.remove(b.getId());
            }
        }
    }

    /**
     * Adds a form with one service code in each of its groups, one diagnosis and, unless it is "no", a type of bill.
     *
     * @return {@code false} if there is a form with this id already; nothing is changed then
     */
    public boolean add(String typeId, String name, List<String> groupNames, String billType) {
        if (!ctlBillingServiceDao.findByServiceTypeId(typeId).isEmpty()) {
            return false;
        }
        int group = 0;
        for (String groupName : groupNames) {
            CtlBillingService service = new CtlBillingService();
            service.setServiceTypeName(name);
            service.setServiceType(typeId);
            service.setServiceCode(FIRST_SERVICE_CODE);
            service.setServiceGroupName(groupName);
            service.setServiceGroup("Group" + ++group);
            service.setStatus(ACTIVE);
            service.setServiceOrder(1);
            ctlBillingServiceDao.persist(service);
        }
        CtlDiagCode diagnosis = new CtlDiagCode();
        diagnosis.setServiceType(typeId);
        diagnosis.setDiagnosticCode(FIRST_DIAGNOSIS);
        diagnosis.setStatus(ACTIVE);
        ctlDiagCodeDao.persist(diagnosis);
        if (!"no".equals(billType)) {
            CtlBillingType type = new CtlBillingType();
            type.setId(typeId);
            type.setBillType(billType);
            ctlBillingTypeDao.persist(type);
        }
        return true;
    }

    /**
     * Atomically persist a batch of clinic-location rows.
     */
    public void saveLocations(List<ClinicLocation> locations) {
        for (ClinicLocation loc : locations) {
            clinicLocationDao.persist(loc);
        }
    }

    public void deleteLocation(String locationNo) {
        clinicLocationDao.removeByClinicLocationNo(locationNo);
    }

    /**
     * Atomically update the bill-type association for a service
     * type.
     *
     * @return {@code false} when an update was requested for a missing row
     */
    public boolean updateBillingTypeAssociation(String serviceType, String billType, String oldBillType) {
        if ("no".equals(billType)) {
            ctlBillingTypeDao.remove(serviceType);
            return true;
        }

        if ("no".equals(oldBillType)) {
            CtlBillingType cbt = new CtlBillingType();
            cbt.setId(serviceType);
            cbt.setBillType(billType);
            ctlBillingTypeDao.persist(cbt);
            return true;
        }

        CtlBillingType cbt = ctlBillingTypeDao.find(serviceType);
        if (cbt == null) {
            return false;
        }
        cbt.setBillType(billType);
        ctlBillingTypeDao.merge(cbt);
        return true;
    }
}
