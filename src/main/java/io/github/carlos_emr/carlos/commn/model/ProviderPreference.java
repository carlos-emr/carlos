/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.ElementCollection;
//import org.hibernate.annotations.CollectionOfElements;

import io.github.carlos_emr.CarlosProperties;

@Entity
public class ProviderPreference extends AbstractModel<String> implements Serializable {

    /**
     * Capacity of the default diagnostic code column, in characters. Outside strict SQL mode the
     * database drops the end of a longer code without an error, and what is left can be another valid
     * code, so callers must refuse it.
     */
    public static final int DEFAULT_DX_CODE_MAX_LENGTH = 4;

    @Embeddable
    public static class QuickLink {
        /**
         * Capacity of the two columns, in characters. Outside strict SQL mode the database drops the
         * end of a longer text without an error, so callers must refuse it.
         */
        public static final int NAME_MAX_LENGTH = 64;
        public static final int URL_MAX_LENGTH = 255;

        private String name;
        private String url;

        public QuickLink() {

        }

        public QuickLink(String name, String url) {
            this.name = name;
            this.url = url;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }
    }

    @Embeddable
    public static class EformLink {
        private int appointmentScreenEForm;
        private String eFormName;

        public EformLink() {

        }

        public EformLink(int appointmentScreenEForm, String eFormName) {
            this.appointmentScreenEForm = appointmentScreenEForm;
            this.eFormName = eFormName;
        }

        public int getAppointmentScreenEForm() {
            return appointmentScreenEForm;
        }

        public void setAppointmentScreenEForm(int appointmentScreenEForm) {
            this.appointmentScreenEForm = appointmentScreenEForm;
        }

        public String geteFormName() {
            return eFormName;
        }

        public void seteFormName(String eFormName) {
            this.eFormName = eFormName;
        }
    }

    private static final int DEFAULT_SLOT_MINUTES = 15;
    private static final int MAX_SLOT_MINUTES = 120;

    @Id
    private String providerNo;
    private Integer startHour = 8;
    private Integer endHour = 18;
    private Integer everyMin = DEFAULT_SLOT_MINUTES;
    private String myGroupNo = null;
    private String colourTemplate = "deepblue";
    private String newTicklerWarningWindow = "disabled";
    private String defaultServiceType = "no";
    private String defaultCaisiPmm = "disabled";
    private String defaultNewOscarCme = "disabled";
    private boolean printQrCodeOnPrescriptions = Boolean.valueOf(CarlosProperties.getInstance().getProperty("QR_CODE_ENABLED_PROVIDER_DEFAULT"));
    private int appointmentScreenLinkNameDisplayLength = 3;
    private int defaultDoNotDeleteBilling = 0;
    private String defaultDxCode = null;

    private String defaultBillingLocation;


    @ElementCollection
    @JoinTable(name = "ProviderPreferenceAppointmentScreenForm", joinColumns = @JoinColumn(name = "providerNo"))
    @Column(name = "appointmentScreenForm")
    private Collection<String> appointmentScreenForms = new HashSet<>();

    @ElementCollection
    @JoinTable(name = "ProviderPreferenceAppointmentScreenEForm", joinColumns = @JoinColumn(name = "providerNo"))
    @Column(name = "appointmentScreenEForm")
    private Collection<EformLink> appointmentScreenEForms = new HashSet<>();

    @ElementCollection
    @JoinTable(name = "ProviderPreferenceAppointmentScreenQuickLink", joinColumns = @JoinColumn(name = "providerNo"))
    private Collection<QuickLink> appointmentScreenQuickLinks = new HashSet<>();

    @Temporal(TemporalType.TIMESTAMP)
    private Date lastUpdated = new Date();

    @PostLoad
    protected void hibernatePreFetchCollectionsFix() {
        // forces eager fetching which can't be done normally as hibernate doesn't allow mulitple collection eager fetching
        appointmentScreenForms.size();
        appointmentScreenEForms.size();
        appointmentScreenQuickLinks.size();
    }

    @PreUpdate
    protected void jpaUpdateLastUpdateTime() {
        lastUpdated = new Date();
    }

    @Override
    public String getId() {
        return (providerNo);
    }

    public String getProviderNo() {
        return providerNo;
    }

    /**
     * The providerNo is also the primarykey, as such it should not
     * be changed on a persisted record (only set it before persistence, i.e. upon creation)
     */
    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Integer getStartHour() {
        return startHour;
    }

    public void setStartHour(Integer startHour) {
        this.startHour = startHour;
    }

    public Integer getEndHour() {
        return endHour;
    }

    public void setEndHour(Integer endHour) {
        this.endHour = endHour;
    }

    /**
     * The length of a provider's schedule slots, which a booking that states no length takes.
     *
     * @param stored the provider's saved preferences, or {@code null} when there are none
     * @return the saved length when a schedule can use it (1 to 120 minutes), otherwise 15
     */
    public static int slotMinutes(ProviderPreference stored) {
        Integer saved = stored == null ? null : stored.everyMin;
        return saved == null || saved < 1 || saved > MAX_SLOT_MINUTES ? DEFAULT_SLOT_MINUTES : saved;
    }

    public Integer getEveryMin() {
        return everyMin;
    }

    public void setEveryMin(Integer everyMin) {
        this.everyMin = everyMin;
    }

    public String getMyGroupNo() {
        return myGroupNo;
    }

    public void setMyGroupNo(String myGroupNo) {
        this.myGroupNo = myGroupNo;
    }

    public String getColourTemplate() {
        return colourTemplate;
    }

    public void setColourTemplate(String colourTemplate) {
        this.colourTemplate = colourTemplate;
    }

    public String getNewTicklerWarningWindow() {
        return newTicklerWarningWindow;
    }

    public void setNewTicklerWarningWindow(String newTicklerWarningWindow) {
        this.newTicklerWarningWindow = newTicklerWarningWindow;
    }

    public String getDefaultServiceType() {
        return defaultServiceType;
    }

    public void setDefaultServiceType(String defaultServiceType) {
        this.defaultServiceType = defaultServiceType;
    }

    public String getDefaultBillingLocation() {
        return defaultBillingLocation;
    }

    public void setDefaultBillingLocation(String defaultBillingLocation) {
        this.defaultBillingLocation = defaultBillingLocation;
    }

    public String getDefaultCaisiPmm() {
        return defaultCaisiPmm;
    }

    public void setDefaultCaisiPmm(String defaultCaisiPmm) {
        this.defaultCaisiPmm = defaultCaisiPmm;
    }

    public String getDefaultNewOscarCme() {
        return defaultNewOscarCme;
    }

    public void setDefaultNewOscarCme(String defaultNewOscarCme) {
        this.defaultNewOscarCme = defaultNewOscarCme;
    }

    public boolean isPrintQrCodeOnPrescriptions() {
        return printQrCodeOnPrescriptions;
    }

    public void setPrintQrCodeOnPrescriptions(boolean printQrCodeOnPrescriptions) {
        this.printQrCodeOnPrescriptions = printQrCodeOnPrescriptions;
    }

    public Date getLastUpdated() {
        return lastUpdated;
    }

    public Collection<String> getAppointmentScreenForms() {
        return appointmentScreenForms;
    }

    public Collection<EformLink> getAppointmentScreenEForms() {
        return appointmentScreenEForms;
    }

    public int getAppointmentScreenLinkNameDisplayLength() {
        return appointmentScreenLinkNameDisplayLength;
    }

    public void setAppointmentScreenLinkNameDisplayLength(int appointmentScreenLinkNameDisplayLength) {
        this.appointmentScreenLinkNameDisplayLength = appointmentScreenLinkNameDisplayLength;
    }

    public int getDefaultDoNotDeleteBilling() {
        return defaultDoNotDeleteBilling;
    }

    public void setDefaultDoNotDeleteBilling(int defaultDoNotDeleteBilling) {
        this.defaultDoNotDeleteBilling = defaultDoNotDeleteBilling;
    }

    /** Whether the column can hold the whole default diagnostic code. */
    public static boolean defaultDxCodeFits(String code) {
        return code == null || code.length() <= DEFAULT_DX_CODE_MAX_LENGTH;
    }

    public String getDefaultDxCode() {
        return defaultDxCode;
    }

    public void setDefaultDxCode(String defaultDxCode) {
        this.defaultDxCode = defaultDxCode;
    }

    public Collection<QuickLink> getAppointmentScreenQuickLinks() {
        return appointmentScreenQuickLinks;
    }

    /**
     * What applies to a provider: the stored preferences, or the defaults of a new row if nothing is stored yet.
     *
     * @param stored the stored preferences, {@code null} if there are none
     */
    public static ProviderPreference orDefaults(ProviderPreference stored, String providerNo) {
        if (stored != null) {
            return stored;
        }
        ProviderPreference defaults = new ProviderPreference();
        defaults.setProviderNo(providerNo);
        return defaults;
    }

    /**
     * Returns a detached deep copy of {@code source} with independent copies of {@code lastUpdated}
     * and all three element collections, or {@code null} when {@code source} is {@code null}.
     *
     * @param source ProviderPreference entity to copy, may be {@code null}
     * @return ProviderPreference detached deep copy, or {@code null}
     */
    public static ProviderPreference copyOf(ProviderPreference source) {
        if (source == null) {
            return null;
        }
        ProviderPreference copy = new ProviderPreference();
        copy.providerNo = source.providerNo;
        copy.startHour = source.startHour;
        copy.endHour = source.endHour;
        copy.everyMin = source.everyMin;
        copy.myGroupNo = source.myGroupNo;
        copy.colourTemplate = source.colourTemplate;
        copy.newTicklerWarningWindow = source.newTicklerWarningWindow;
        copy.defaultServiceType = source.defaultServiceType;
        copy.defaultCaisiPmm = source.defaultCaisiPmm;
        copy.defaultNewOscarCme = source.defaultNewOscarCme;
        copy.printQrCodeOnPrescriptions = source.printQrCodeOnPrescriptions;
        copy.appointmentScreenLinkNameDisplayLength = source.appointmentScreenLinkNameDisplayLength;
        copy.defaultDoNotDeleteBilling = source.defaultDoNotDeleteBilling;
        copy.defaultDxCode = source.defaultDxCode;
        copy.defaultBillingLocation = source.defaultBillingLocation;
        copy.lastUpdated = source.lastUpdated == null ? null : new Date(source.lastUpdated.getTime());

        copy.appointmentScreenForms = source.appointmentScreenForms == null
                ? new HashSet<>()
                : new HashSet<>(source.appointmentScreenForms);

        HashSet<EformLink> eformCopies = new HashSet<>();
        if (source.appointmentScreenEForms != null) {
            for (EformLink link : source.appointmentScreenEForms) {
                if (link != null) {
                    eformCopies.add(new EformLink(link.getAppointmentScreenEForm(), link.geteFormName()));
                }
            }
        }
        copy.appointmentScreenEForms = eformCopies;

        HashSet<QuickLink> quickLinkCopies = new HashSet<>();
        if (source.appointmentScreenQuickLinks != null) {
            for (QuickLink link : source.appointmentScreenQuickLinks) {
                if (link != null) {
                    quickLinkCopies.add(new QuickLink(link.getName(), link.getUrl()));
                }
            }
        }
        copy.appointmentScreenQuickLinks = quickLinkCopies;

        return copy;
    }

}
