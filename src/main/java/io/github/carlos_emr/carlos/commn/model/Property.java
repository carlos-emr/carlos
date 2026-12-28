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


package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

import jakarta.persistence.*;
import java.io.Serializable;

@Entity
@Table(name = "property")
public class Property extends AbstractModel<Integer> implements Serializable {

    public enum PROPERTY_KEY {
        invoice_payee_display_clinic, invoice_payee_info, default_billing_provider, default_billing_form,
        bc_default_service_location, auto_populate_refer, auto_link_to_mrp, provider_linking_rules, hl7_offer_file_for_others, hl7_allow_others_file_for_you
    }

    public enum PROPERTY_VALUE {clinicdefault}

    public Property() {
        assign(null, null);
    }

    public Property(String name) {
        setName(name);
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    @Access(AccessType.FIELD)
    private String name;
    @Column(length = 4000)
    @Access(AccessType.FIELD)
    private String value;

    @Column(name = "provider_no")
    private String providerNo;

    @Override
    public Integer getId() {
        return id;
    }

    public String getName() {
        return (name);
    }

    public void setName(String name) {
        assign(StringUtils.trimToNull(name), value);
    }

    public String getValue() {
        return PhoneColumn.shownKeyValue("property", name, value);
    }

    public void setValue(String value) {
        assign(name, value);
    }

    /** The number under this key, or empty for extensions, settings and free text. */
    public PhoneNumber valueAsNumber() {
        return PhoneColumn.numberForKey("property", name, value);
    }

    private void assign(String name, String typed) {
        String current = Objects.equals(this.name, name) ? this.value : null;
        this.name = name;
        if (!io.github.carlos_emr.carlos.phone.PhoneFields.isContactKey("property", name)) {
            this.value = StringUtils.trimToNull(typed);
            return;
        }
        String assigned = PhoneColumn.assignKeyValue("property", name, current, typed);
        // This writer historically cleared to SQL NULL. Preserve an existing blank on postback.
        this.value = name != null && StringUtils.isBlank(assigned) && !Objects.equals(current, assigned)
                ? null : assigned;
    }

    public String getProviderNo() {
        return (providerNo);
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = StringUtils.trimToNull(providerNo);
    }

    /**
     * Returns a detached copy of {@code source} copying raw backing fields directly (without
     * re-normalizing phone or trimmed values), or {@code null} when {@code source} is {@code null}.
     *
     * @param source Property entity to copy, may be {@code null}
     * @return Property detached copy, or {@code null}
     */
    public static Property copyOf(Property source) {
        if (source == null) {
            return null;
        }
        Property copy = new Property();
        copy.id = source.id;
        copy.name = source.name;
        copy.value = source.value;
        copy.providerNo = source.providerNo;
        return copy;
    }

}
