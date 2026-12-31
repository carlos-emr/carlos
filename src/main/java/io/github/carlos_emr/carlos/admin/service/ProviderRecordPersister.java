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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.web.ProviderRecordForm;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Stores a checked provider with everything that belongs to the record: the history, the phone numbers as they were typed, the
 * billing centre, the official names, the sites and the end of the sign-ins of somebody who no longer works here. All of it is
 * stored, or nothing.
 */
@Service
public class ProviderRecordPersister {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String INACTIVE = "0";
    private static final String COMMENTS = "comments";

    private final ProviderDao providers;
    private final ProviderArchiveDao history;
    private final PhoneOriginalDao phoneOriginals;
    private final ProviderBillCenterDao billCentres;
    private final UserPropertyDAO properties;
    private final ProviderSitePersister sites;
    private final AccountAccessRevocationService access;

    public ProviderRecordPersister(ProviderDao providers, ProviderArchiveDao history, PhoneOriginalDao phoneOriginals,
                                   ProviderBillCenterDao billCentres, UserPropertyDAO properties, ProviderSitePersister sites,
                                   AccountAccessRevocationService access) {
        this.providers = providers;
        this.history = history;
        this.phoneOriginals = phoneOriginals;
        this.billCentres = billCentres;
        this.properties = properties;
        this.sites = sites;
        this.access = access;
    }

    /**
     * @param started told in the transaction, before anything is written
     * @return {@code false} if the number is in use, and nothing is stored
     */
    @Transactional
    public boolean add(LoggedInInfo user, CheckedProviderRecord checked, ProviderRecordForm form, Runnable started) {
        Provider provider = checked.provider();
        String number = provider.getProviderNo();
        if (providers.providerExists(number)) {
            return false;
        }
        started.run();
        fill(provider, checked, form, user);
        providers.saveProvider(provider);
        storePhoneOriginals(checked);
        // The number that CARLOS chose, never the placeholder of the form. A provider who had this number before may have left
        // a billing centre and sites behind.
        storeBillCentre(number, form.billcenter());
        sites.replace(user, number, form.workingSites());
        return true;
    }

    /**
     * @param session the administrator's own, which goes on
     * @return whether the sign-ins of the provider ended, because the provider is no longer active or is active again
     */
    @Transactional
    public boolean update(LoggedInInfo user, CheckedProviderRecord checked, ProviderRecordForm form, HttpSession session) {
        Provider provider = checked.provider();
        String number = provider.getProviderNo();
        String statusBefore = provider.getStatus();
        fill(provider, checked, form, user);
        history.persist(checked.before());
        providers.updateProvider(provider);
        storePhoneOriginals(checked);
        storeBillCentre(number, form.billcenter());
        properties.saveProp(number, UserProperty.OFFICIAL_FIRST_NAME, form.officialFirstName());
        properties.saveProp(number, UserProperty.OFFICIAL_SECOND_NAME, form.officialSecondName());
        properties.saveProp(number, UserProperty.OFFICIAL_LAST_NAME, form.officialLastName());
        sites.replace(user, number, form.workingSites());
        access.revokeIfDeactivated(user, number, statusBefore, provider.getStatus(), session);
        return INACTIVE.equals(statusBefore) != INACTIVE.equals(provider.getStatus());
    }

    private static void fill(Provider provider, CheckedProviderRecord checked, ProviderRecordForm form, LoggedInInfo user) {
        provider.setLastName(form.last_name());
        provider.setFirstName(form.first_name());
        provider.setProviderType(form.provider_type());
        provider.setSpecialty(form.specialty());
        provider.setTeam(form.team());
        provider.setSex(form.sex());
        provider.setDob(checked.dateOfBirth());
        provider.setAddress(form.address());
        provider.setEmail(form.email());
        provider.setOhipNo(form.ohip_no());
        provider.setRmaNo(form.rma_no());
        provider.setBillingNo(form.billing_no());
        provider.setHsoNo(form.hso_no());
        provider.setStatus(form.status());
        provider.setProviderActivity(form.provider_activity());
        provider.setPractitionerNo(form.practitionerNo());
        provider.setPractitionerNoType(form.practitionerNoType());
        provider.setSupervisor(StringUtils.isEmpty(form.supervisor()) || "null".equals(form.supervisor()) ? null
                : form.supervisor());
        provider.setLastUpdateUser(user.getLoggedInProviderNo());
        provider.setLastUpdateDate(new Date());
        Map<String, String> phones = checked.phones().toStore();
        if (phones.containsKey("phone")) {
            provider.setPhone(phones.get("phone"));
        }
        if (phones.containsKey("workphone")) {
            provider.setWorkPhone(phones.get("workphone"));
        }
        if (!Objects.equals(checked.comments(), provider.getComments())) {
            provider.setComments(checked.comments());
        }
    }

    /** @param code not sent by every form; the billing centre stays as it is without it */
    private void storeBillCentre(String number, String code) {
        if (code == null) {
            return;
        }
        ProviderBillCenter centre = billCentres.find(number);
        if (centre == null) {
            centre = new ProviderBillCenter();
            centre.setProviderNo(number);
            centre.setBillCenterCode(code);
            billCentres.persist(centre);
        } else {
            centre.setBillCenterCode(code);
            billCentres.merge(centre);
        }
    }

    /** Where CARLOS corrected a phone number, what was typed is kept. The numbers in the comments share one row. */
    private void storePhoneOriginals(CheckedProviderRecord checked) {
        Provider provider = checked.provider();
        List<PhoneOriginalRow> originals = new ArrayList<>();
        ArrayNode tags = JsonNodeFactory.instance.arrayNode();
        PhoneOriginalRow inComments = null;
        for (PhoneOriginalRow fix : checked.phones().serverFixes()) {
            if (COMMENTS.equals(fix.field())) {
                inComments = fix;
                tags.addObject().put("tag", tagOf(fix)).put("fix", fix.fix());
            } else {
                String after = "phone".equals(fix.field()) ? provider.phoneAsNumber().stored()
                        : provider.workPhoneAsNumber().stored();
                originals.add(original(fix, provider, fix.before(), after, fix.detailJson()));
            }
        }
        if (inComments != null) {
            String detail = JsonNodeFactory.instance.objectNode().set("tags", tags).toString();
            originals.add(original(inComments, provider, checked.commentsAsEntered(), provider.getComments(), detail));
        }
        if (!originals.isEmpty()) {
            phoneOriginals.save(originals, provider.getProviderNo());
        }
    }

    /** The element of the comments that a correction is about. It has the name of the field in the form. */
    private static String tagOf(PhoneOriginalRow fix) {
        try {
            return JSON.readTree(fix.detailJson()).required("tag").asText();
        } catch (JsonProcessingException unreadable) {
            throw new IllegalStateException("The phone check must name the element that it corrected");
        }
    }

    private static PhoneOriginalRow original(PhoneOriginalRow fix, Provider provider, String before, String after,
                                             String detail) {
        return new PhoneOriginalRow(null, fix.route(), fix.kind(), fix.table(), fix.field(), provider.getProviderNo(), before,
                after, fix.fix(), detail);
    }
}
