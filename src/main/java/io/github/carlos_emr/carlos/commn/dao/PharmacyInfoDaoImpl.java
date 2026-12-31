/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import org.springframework.stereotype.Repository;

@Repository
public class PharmacyInfoDaoImpl extends AbstractDaoImpl<PharmacyInfo> implements PharmacyInfoDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.PHARMACY);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.PHARMACY);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.PHARMACY, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.PHARMACY, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.PHARMACY, patient, rowId, column, offset, length);
    }



    public PharmacyInfoDaoImpl() {
        super(PharmacyInfo.class);
    }

    @Override
    synchronized public void addPharmacy(String name, String address, String city, String province, String postalCode, String phone1, String phone2, String fax, String email, String serviceLocationIdentifier, String notes) {
        PharmacyInfo pharmacyInfo = new PharmacyInfo();

        pharmacyInfo.setName(name);
        pharmacyInfo.setAddress(address);
        pharmacyInfo.setCity(city);
        pharmacyInfo.setProvince(province);
        pharmacyInfo.setPostalCode(postalCode);
        pharmacyInfo.setPhone1(phone1);
        pharmacyInfo.setPhone2(phone2);
        pharmacyInfo.setFax(fax);
        pharmacyInfo.setEmail(email);
        pharmacyInfo.setServiceLocationIdentifier(serviceLocationIdentifier);
        pharmacyInfo.setNotes(notes);
        pharmacyInfo.setStatus(PharmacyInfo.ACTIVE);
        pharmacyInfo.setAddDate(new Date());
        persist(pharmacyInfo);
    }

    @Override
    public void updatePharmacy(Integer ID, String name, String address, String city, String province, String postalCode, String phone1, String phone2, String fax, String email, String serviceLocationIdentifier, String notes) {
        PharmacyInfo pharmacyInfo = find(ID);
        if (pharmacyInfo == null) {
            // Retain the legacy merge behavior when the caller names a missing row.
            pharmacyInfo = new PharmacyInfo();
            pharmacyInfo.setId(ID);
        }
        pharmacyInfo.setName(name);
        pharmacyInfo.setAddress(address);
        pharmacyInfo.setCity(city);
        pharmacyInfo.setProvince(province);
        pharmacyInfo.setPostalCode(postalCode);
        pharmacyInfo.setPhone1(phone1);
        pharmacyInfo.setPhone2(phone2);
        pharmacyInfo.setFax(fax);
        pharmacyInfo.setEmail(email);
        pharmacyInfo.setServiceLocationIdentifier(serviceLocationIdentifier);
        pharmacyInfo.setNotes(notes);
        pharmacyInfo.setStatus(PharmacyInfo.ACTIVE);
        pharmacyInfo.setAddDate(new Date());
        merge(pharmacyInfo);
    }

    @Override
    public void deletePharmacy(Integer ID) {
        String sql = "update PharmacyInfo set status = ?1 where id = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, PharmacyInfo.DELETED);
        query.setParameter(2, ID);
        query.executeUpdate();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PharmacyInfo> getPharmacies(List<Integer> idList) {
        String sql = "select x from PharmacyInfo x where x.id in (?1)";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, idList);

        return query.getResultList();
    }

    @Override
    public PharmacyInfo getPharmacy(Integer ID) {
        return find(ID);
    }

    @Override
    public PharmacyInfo findForShare(Integer id) {
        return entityManager.find(PharmacyInfo.class, id, LockModeType.PESSIMISTIC_READ);
    }

    @Override
    public PharmacyInfo getPharmacyByRecordID(Integer recordID) {
        String sql = "SELECT x FROM  PharmacyInfo x where x.id = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, recordID);
        @SuppressWarnings("unchecked")
        List<PharmacyInfo> results = query.getResultList();
        if (results.size() > 0) {
            return results.get(0);
        }
        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PharmacyInfo> getAllPharmacies() {
        List<PharmacyInfo> pharmacyList = new ArrayList<PharmacyInfo>();
        String sql = "select x from PharmacyInfo x where x.status = ?1 order by name";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, PharmacyInfo.ACTIVE);

        pharmacyList = query.getResultList();

        return pharmacyList;
    }

    /**
     * Searches active pharmacies using the legacy LIKE-pattern contract.
     * Unlike {@link #searchFaxablePharmacies}, {@code %} and {@code _} retain
     * their wildcard meaning; {@code !} is a literal character.
     *
     * @param name name or address pattern, matched as a substring
     * @param city city pattern, matched as a substring
     * @return matching active pharmacies ordered by name and address
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<PharmacyInfo> searchPharmacyByNameAddressCity(String name, String city) {
        String sql = "select x from PharmacyInfo x where x.status = ?1 and (x.name like ?2 or x.address like ?3) and x.city like ?4 order by x.name, x.address";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, PharmacyInfo.ACTIVE);
        query.setParameter(2, "%" + name + "%");
        query.setParameter(3, "%" + name + "%");
        query.setParameter(4, "%" + city + "%");
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PharmacyInfo> searchFaxablePharmacies(String keyword, String city, int maxResults) {
        // The fax filter belongs in the query, not the caller: setMaxResults caps rows at the
        // database, so skipping fax-less rows afterwards let a run of them eat the whole limit.
        String sql = "select x from PharmacyInfo x where x.status = ?1"
                + " and (x.name like ?2 escape '!' or x.address like ?3 escape '!')"
                + " and x.city like ?4 escape '!'"
                + " and x.fax is not null and trim(x.fax) <> ''"
                + " order by x.name, x.address";
        Query query = entityManager.createQuery(sql);
        // Escape LIKE metacharacters: an unescaped % or _ typed into the recipient picker would
        // act as a wildcard and return pharmacies the user never asked for.
        String kw = "%" + escapeLike(keyword) + "%";
        query.setParameter(1, PharmacyInfo.ACTIVE);
        query.setParameter(2, kw);
        query.setParameter(3, kw);
        query.setParameter(4, "%" + escapeLike(city) + "%");
        if (maxResults > 0) {
            query.setMaxResults(maxResults);
        }
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> searchPharmacyByCity(String city) {

        String sql = "select distinct x.city from PharmacyInfo x where x.status = ?1 and x.city like ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, PharmacyInfo.ACTIVE);
        query.setParameter(2, "%" + city + "%");

        return query.getResultList();

    }

    //  @Override
    //  public PharmacyInfo find(Integer id){
    //     return this.entityManager.find(PharmacyInfo.class, id);
    //  }

    //  @Override
    // public void persist(PharmacyInfo pharmacyInfo){
    //     return this.entityManager.persist(pharmacyInfo);
    // }

    // @Override
    // public void merge(PharmacyInfo pharmacyInfo){
    //     return this.entityManager.merge(pharmacyInfo);
    // }

    // @Override
    // public List<PharmacyInfo> findAll(){
    //     Query query = this.entityManager.createQuery("SELECT x FROM PharmacyInf x", PharmacyInfo.class);
    //     return query.getResultList();
    // }

    // @Override
    // public PharmacyInfo saveEntity(PharmacyInfo pharmacyInfo){
    //     return this.entityManager.saveEntity(pharmacyInfo);
    // }


    /** Neutralises LIKE metacharacters so a typed % or _ matches itself. */
    private static String escapeLike(String raw) {
        return raw == null ? "" : raw.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
