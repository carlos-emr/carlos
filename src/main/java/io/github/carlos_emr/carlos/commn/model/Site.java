/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.model;

import java.util.Set;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.StoredPhoneNumberConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

@Entity
@Table(name = "site")
public class Site extends AbstractModel<Integer> implements java.io.Serializable {

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((siteId == null) ? 0 : siteId.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        Site other = (Site) obj;
        if (siteId == null) {
            if (other.siteId != null)
                return false;
        } else if (!siteId.equals(other.siteId))
            return false;
        return true;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "site_id")
    private Integer siteId;
    private String name;
    @Column(name = "short_name")
    private String shortName;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "phone", length = 50)
    private String phone;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "fax", length = 50)
    private String fax;
    @Column(name = "bg_color")
    private String bgColor;
    private String address;
    private String city;
    private String province;
    private String postal;
    @Column(name = "providerId_from")
    private Integer providerIdFrom;
    @Column(name = "providerId_to")
    private Integer providerIdTo;
    private byte status;
    private Integer siteLogoId = null;
    @Column(name = "siteUrl", length = 100)
    private String siteUrl = "";

    public String getSiteUrl() {
        return siteUrl;
    }

    public void setSiteUrl(String siteUrl) {
        this.siteUrl = siteUrl;
    }

    @Transient
    private String siteLogoDesc = null;

    /**
     * Providers associated with this site.
     * Hibernate mapping: set with name="providers", table="providersite",
     * cascade="all", lazy="false", fetch="join", inverse="true".
     * Key column: site_id. Many-to-many: column="provider_no", class="Provider".
     */

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "providersite",
            joinColumns = {
                    @JoinColumn(name = "site_id")
            },
            inverseJoinColumns = {
                    @JoinColumn(name = "provider_no")
            }
    )
    private Set<Provider> providers;

    public Site() {
    }

    public Site(String name, String shortName, String bgColor, byte status) {
        this.name = name;
        this.shortName = shortName;
        this.bgColor = bgColor;
        this.status = status;
    }

    public Site(String name, String shortName, String phone, String fax,
                String bgColor, String address, String city, String province,
                String postal, byte status, int providerIdFrom, int providerIdTo) {
        this.name = name;
        this.shortName = shortName;
        this.phone = phone;
        this.fax = fax;
        this.bgColor = bgColor;
        this.address = address;
        this.city = city;
        this.province = province;
        this.postal = postal;
        this.status = status;
        this.providerIdFrom = providerIdFrom;
        this.providerIdTo = providerIdTo;
    }

    public Integer getId() {
        return getSiteId();
    }

    public Integer getSiteId() {
        return this.siteId;
    }

    public void setSiteId(Integer siteId) {
        this.siteId = siteId;
    }

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getShortName() {
        return this.shortName;
    }

    public void setShortName(String shortName) {
        this.shortName = shortName;
    }

    /** Begin an entity-bound form save with the native columns from the previously displayed row. */
    public void restorePhoneColumns(Site stored) {
        Site nativeRow = org.hibernate.Hibernate.unproxy(stored, Site.class);
        phone = nativeRow == null ? null : nativeRow.phone;
        fax = nativeRow == null ? null : nativeRow.fax;
    }

    /** @return the site phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getPhone() {
        return PhoneColumn.shown(phone);
    }

    /**
     * Sets the site phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param phone the typed value
     */
    public void setPhone(String phone) {
        this.phone = PhoneColumn.assign(this.phone, phone, PhoneFieldKind.PHONE);
    }

    /**
     * The site phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber phoneAsNumber() {
        return PhoneColumn.number(phone);
    }

    /** @return the site fax in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getFax() {
        return PhoneColumn.shown(fax);
    }

    /**
     * Sets the site fax from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param fax the typed value
     */
    public void setFax(String fax) {
        this.fax = PhoneColumn.assign(this.fax, fax, PhoneFieldKind.FAX);
    }

    /**
     * The site fax as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber faxAsNumber() {
        return PhoneColumn.number(fax);
    }

    public String getBgColor() {
        return this.bgColor;
    }

    public void setBgColor(String bgColor) {
        this.bgColor = bgColor;
    }

    /** A #hex colour or a colour name: the only theme colours a style attribute receives. */
    private static final Pattern CSS_COLOUR = Pattern.compile("#[0-9A-Fa-f]{3,8}|[A-Za-z]{1,30}");

    /**
     * The theme colour for a {@code style} attribute: the stored value when it is a #hex colour or a colour
     * name, otherwise an empty string, so a stored value can only ever set the colour.
     *
     * @return the theme colour, or an empty string
     */
    public String getCssBgColor() {
        return bgColor != null && CSS_COLOUR.matcher(bgColor.trim()).matches() ? bgColor.trim() : "";
    }

    public String getAddress() {
        return this.address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return this.city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getProvince() {
        return this.province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public String getPostal() {
        return this.postal;
    }

    public void setPostal(String postal) {
        this.postal = postal;
    }

    public byte getStatus() {
        return this.status;
    }

    public void setStatus(byte status) {
        this.status = status;
    }

    public Integer getProviderIdFrom() {
        return providerIdFrom;
    }

    public void setProviderIdFrom(Integer providerIdFrom) {
        this.providerIdFrom = providerIdFrom;
    }

    public Integer getProviderIdTo() {
        return providerIdTo;
    }

    public void setProviderIdTo(Integer providerIdTo) {
        this.providerIdTo = providerIdTo;
    }

    public Set<Provider> getProviders() {
        return providers;
    }

    public void setProviders(Set<Provider> providers) {
        this.providers = providers;
    }

    public Integer getSiteLogoId() {
        return siteLogoId;
    }

    public void setSiteLogoId(Integer siteLogoId) {
        this.siteLogoId = siteLogoId;
    }

    public String getSiteLogoDesc() {
        return siteLogoDesc;
    }

    public void setSiteLogoDesc(String siteLogoDesc) {
        this.siteLogoDesc = siteLogoDesc;
    }

    /**
     * Returns a detached deep copy of {@code source} (preserving raw phone/fax columns and
     * replacing any Hibernate {@code PersistentSet} with a plain {@link java.util.HashSet} of
     * detached {@link Provider} copies), or {@code null} when {@code source} is {@code null}.
     *
     * @param source Site the instance to copy
     * @return Site detached copy safe for cache isolation
     * @since 2026-12-25
     */
    public static Site copyOf(Site source) {
        if (source == null) {
            return null;
        }
        Site unproxied = org.hibernate.Hibernate.unproxy(source, Site.class);
        Site copy = new Site();
        copy.siteId = unproxied.siteId;
        copy.name = unproxied.name;
        copy.shortName = unproxied.shortName;
        copy.phone = unproxied.phone;
        copy.fax = unproxied.fax;
        copy.bgColor = unproxied.bgColor;
        copy.address = unproxied.address;
        copy.city = unproxied.city;
        copy.province = unproxied.province;
        copy.postal = unproxied.postal;
        copy.providerIdFrom = unproxied.providerIdFrom;
        copy.providerIdTo = unproxied.providerIdTo;
        copy.status = unproxied.status;
        copy.siteLogoId = unproxied.siteLogoId;
        copy.siteUrl = unproxied.siteUrl;
        copy.siteLogoDesc = unproxied.siteLogoDesc;
        if (unproxied.providers != null && org.hibernate.Hibernate.isInitialized(unproxied.providers)) {
            Set<Provider> copiedProviders = java.util.HashSet.newHashSet(unproxied.providers.size());
            for (Provider provider : unproxied.providers) {
                copiedProviders.add(Provider.copyOf(provider));
            }
            copy.providers = copiedProviders;
        }
        return copy;
    }

}
