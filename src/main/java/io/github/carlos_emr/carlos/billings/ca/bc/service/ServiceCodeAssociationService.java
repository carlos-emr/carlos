/**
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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingAssociationPersistence.java,
 * SaveAssoc2Action.java and SupServiceCodeAssoc2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.CtlServiceCodesDxCodesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.CtlServiceCodesDxCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.ServiceCodeAssociation;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.QueryPage;

/**
 * What a bill form of British Columbia proposes together with a service code: its diagnoses, and the tray fee of a
 * procedure.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class ServiceCodeAssociationService {

    private final CtlServiceCodesDxCodesDao associations;
    private final SupServiceCodeAssocDAO trayFees;
    private final BillingServiceDao serviceCodes;
    private final DiagnosticCodeDao diagnoses;

    public ServiceCodeAssociationService(CtlServiceCodesDxCodesDao associations,
            @Qualifier("supServiceCodeAssocDAO") SupServiceCodeAssocDAO trayFees, BillingServiceDao serviceCodes, DiagnosticCodeDao diagnoses) {
        this.associations = associations;
        this.trayFees = trayFees;
        this.serviceCodes = serviceCodes;
        this.diagnoses = diagnoses;
    }

    @Transactional(readOnly = true)
    public boolean serviceCodeExists(String code) {
        return !serviceCodes.findByServiceCode(code).isEmpty();
    }

    @Transactional(readOnly = true)
    public boolean diagnosisExists(String code) {
        return !diagnoses.findByDiagnosticCode(code).isEmpty();
    }

    /** @return every service code that has diagnoses, once */
    @Transactional(readOnly = true)
    public List<ServiceCodeAssociation> all() {
        Map<String, List<String>> byCode = new LinkedHashMap<>();
        for (CtlServiceCodesDxCodes row : associations.findAll()) {
            byCode.computeIfAbsent(row.getServiceCode(), _ -> new ArrayList<>()).add(row.getDxCode());
        }
        return byCode.entrySet().stream().map(code -> new ServiceCodeAssociation(code.getKey(), code.getValue())).toList();
    }

    /** @return the service code with its diagnoses, or nothing if it has none */
    @Transactional(readOnly = true)
    public Optional<ServiceCodeAssociation> find(String serviceCode) {
        List<String> dxCodes = associations.findByServiceCode(serviceCode).stream().map(CtlServiceCodesDxCodes::getDxCode)
                .toList();
        return dxCodes.isEmpty() ? Optional.empty() : Optional.of(new ServiceCodeAssociation(serviceCode, dxCodes));
    }

    /** Adds the diagnoses to those that the service code has. */
    public void add(ServiceCodeAssociation association) {
        for (String dxCode : association.dxCodes()) {
            CtlServiceCodesDxCodes row = new CtlServiceCodesDxCodes();
            row.setServiceCode(association.serviceCode());
            row.setDxCode(dxCode);
            associations.persist(row);
        }
    }

    /** Gives the service code these diagnoses instead of those that it has. */
    public void replace(ServiceCodeAssociation association) {
        remove(association.serviceCode());
        add(association);
    }

    /** Takes all diagnoses from the service code. */
    public void remove(String serviceCode) {
        associations.findByServiceCode(serviceCode).forEach(row -> associations.remove(row.getId()));
    }

    /** @return fifty procedures with their tray fees, as {@link SupServiceCodeAssocDAO} describes them */
    @Transactional(readOnly = true)
    public QueryPage<Map<String, String>> trayFees(int page) {
        return trayFees.getServiceCodeAssociationsPage(page);
    }

    /** Gives the procedure this tray fee, instead of the one that it has. */
    public void saveTrayFee(String procedure, String trayFee) {
        trayFees.saveOrUpdateServiceCodeAssociation(procedure, trayFee);
    }

    /** Takes the tray fee from a procedure. An association that is gone already is no failure. */
    public void removeTrayFee(int id) {
        trayFees.deleteServiceCodeAssociation(String.valueOf(id));
    }
}
