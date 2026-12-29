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
 */
package io.github.carlos_emr.carlos.webserv.rest;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PharmacyInfoConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.OscarSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PharmacyInfoTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Defines service contract for create/read/update/delete operations on pharmacies.
 * <p>
 * TODO: switch DAOs to PharmacyManager
 */
@Component("pharmacyService")
// XML stays first so a request without an explicit Accept keeps the representation the
// XML-only AbstractServiceImpl contract gave legacy callers; JSON is negotiated, not default.
@RequestMapping(value = "/pharmacies",
        consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
public class PharmacyService extends AbstractServiceImpl {

    /** Security object guarding pharmacy management, matching the Rx pharmacy actions. */
    private static final String SECURITY_OBJECT = "_rx";

    private final PharmacyInfoDao pharmacyInfoDao;

    private final SecurityInfoManager securityInfoManager;

    @Autowired
    public PharmacyService(PharmacyInfoDao pharmacyInfoDao, SecurityInfoManager securityInfoManager) {
        this.pharmacyInfoDao = pharmacyInfoDao;
        this.securityInfoManager = securityInfoManager;
    }

    private PharmacyInfoConverter converter = new PharmacyInfoConverter();

    /**
     * Lists pharmacy records of every status, including inactive (soft-deleted) entries.
     * <p/>
     * A null offset starts at the first row; a null limit uses the DAO maximum (5000).
     * A zero limit returns an empty page. Negative values and limits above the maximum
     * are rejected with HTTP 400.
     *
     * @param offset First record in the entire result set to be returned
     * @param limit  Maximum total number of records that should be returned
     * @return OscarSearchResponse&lt;PharmacyInfoTo1&gt; containing a page of records; status "1" is active and status "0" is inactive
     * @throws RestBadRequestException if pagination is negative or the limit exceeds the DAO maximum
     */
    @GetMapping
    public OscarSearchResponse<PharmacyInfoTo1> getPharmacies(
            @RequestParam(value = "offset", required = false) Integer offset,
            @RequestParam(value = "limit", required = false) Integer limit) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECURITY_OBJECT, "r", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }
        // Reject client errors before the DAO can throw an uncaught select-limit exception.
        if ((offset != null && offset < 0)
                || (limit != null && (limit < 0 || limit > AbstractDao.MAX_LIST_RETURN_SIZE))) {
            throw new RestBadRequestException("Invalid pharmacy pagination");
        }
        OscarSearchResponse<PharmacyInfoTo1> result = new OscarSearchResponse<PharmacyInfoTo1>();
        result.getContent().addAll(converter.getAllAsTransferObjects(getLoggedInInfo(), pharmacyInfoDao.findAll(offset, limit)));
        return result;
    }

    /**
     * Finds pharmacy with the specified id.
     *
     * @param id Id of the pharmacy to be found
     * @return Returns the pharmacy or null if it can not be found
     */
    @GetMapping("/{pharmacyId}")
    public PharmacyInfoTo1 getPharmacy(@PathVariable("pharmacyId") Integer id) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECURITY_OBJECT, "r", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }
        return converter.getAsTransferObject(getLoggedInInfo(), pharmacyInfoDao.find(id));
    }

    /**
     * Adds pharmacy to the system
     *
     * @param pharmacyInfo Pharmacy info to be added
     * @return Returns the added pharmacy info
     */
    @PostMapping
    @Transactional
    public PharmacyInfoTo1 addPharmacy(@RequestBody(required = false) PharmacyInfoTo1 pharmacyInfo) {
        return savePharmacy(pharmacyInfo);
    }

    /**
     * Updates pharmacy on the system
     *
     * @param pharmacyInfo Pharmacy info to be updated
     * @return Returns the updated pharmacy info
     */
    @PutMapping
    @Transactional
    public PharmacyInfoTo1 updatePharmacy(@RequestBody(required = false) PharmacyInfoTo1 pharmacyInfo) {
        return savePharmacy(pharmacyInfo);
    }

    private PharmacyInfoTo1 savePharmacy(PharmacyInfoTo1 pharmacyInfo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECURITY_OBJECT, "w", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "w");
        }
        var row = pharmacyInfo.getId() == null ? null : pharmacyInfoDao.find(pharmacyInfo.getId());
        if (row == null) row = new PharmacyInfo();
        String notes = pharmacyInfo.getNotes() == null ? row.getNotes() : pharmacyInfo.getNotes();
        converter.applyNonPhoneFields(row, pharmacyInfo);
        var inputs = new java.util.ArrayList<MachinePhoneInput>();
        if (pharmacyInfo.getPhone1() != null) {
            var input = MachinePhoneInput.read("pharmacyInfo", "phone1", row.phone1AsNumber().stored(), pharmacyInfo.getPhone1());
            if (input.changed()) row.setPhone1(input.normalized());
            inputs.add(input);
        }
        if (pharmacyInfo.getPhone2() != null) {
            var input = MachinePhoneInput.read("pharmacyInfo", "phone2", row.phone2AsNumber().stored(), pharmacyInfo.getPhone2());
            if (input.changed()) row.setPhone2(input.normalized());
            inputs.add(input);
        }
        if (pharmacyInfo.getFax() != null) {
            var input = MachinePhoneInput.read("pharmacyInfo", "fax", row.faxAsNumber().stored(), pharmacyInfo.getFax());
            if (input.changed()) row.setFax(input.normalized());
            inputs.add(input);
        }
        row.setNotes(MachinePhoneInput.append(notes, inputs));
        var saved = pharmacyInfoDao.saveEntity(row);
        var originals = new java.util.ArrayList<PhoneOriginalRow>();
        for (var input : inputs) input.archive(originals, saved.getId(), input.normalized(), false);
        MachinePhoneInput.archiveNote(originals, saved.getId(), notes, saved.getNotes(), inputs);
        if (!originals.isEmpty()) io.github.carlos_emr.carlos.utility.SpringUtils.getBean(PhoneOriginalDao.class)
                .save(originals, saved.getId().toString());
        return converter.getAsTransferObject(getLoggedInInfo(), saved);
    }

    /**
     * Deletes pharmacy from the system
     *
     * @param id ID of the pharmacy to be deleted
     * @return Returns the deleted pharmacy info
     */
    @DeleteMapping("/{pharmacyId}")
    public PharmacyInfoTo1 removePharmacy(@PathVariable("pharmacyId") Integer id) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECURITY_OBJECT, "w", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "w");
        }
        PharmacyInfo pharmacyInfo = pharmacyInfoDao.find(id);
        pharmacyInfo.setStatus(PharmacyInfo.DELETED);
        return converter.getAsTransferObject(getLoggedInInfo(), pharmacyInfoDao.saveEntity(pharmacyInfo));

    }

}
