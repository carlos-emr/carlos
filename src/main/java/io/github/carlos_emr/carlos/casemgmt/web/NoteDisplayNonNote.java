/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
package io.github.carlos_emr.carlos.casemgmt.web;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;

import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The echart seems to have non-note items in the note list. As a result this class will hold non-note items. A constructor can be made for each type of non-note item.
 */
public class NoteDisplayNonNote implements NoteDisplay {

    SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    private Integer noteId;
    private Date date;
    private String note;
    private String providerName = "";
    private String providerNo = "";
    private boolean isEformData = false;
    private boolean isEncounterForm = false;
    private boolean isInvoice = false;
    private String linkInfo;
    private String problem;
    private Date created;

    @Override
    public Integer getAppointmentNo() {
        return null;
    }

    /**
     * Builds an eForm timeline entry using the supplied provider repository.
     *
     * @param eform       Map eForm summary fields
     * @param providerDao ProviderDao provider lookup
     */
    public NoteDisplayNonNote(Map<String, ? extends Object> eform, ProviderDao providerDao) {
        try {
            date = (formatter.parse((String) eform.get("formDate") + " " + (String) eform.get("formTime")));
        } catch (ParseException e) {
            date = (Date) eform.get("formDateAsDate");
        }

        note = eform.get("formName") + " : " + eform.get("formSubject");
        Provider provider = providerDao.getProvider((String) eform.get("providerNo"));
        if (provider != null) {
            providerName = provider.getFormattedName();
            providerNo = provider.getProviderNo();
        }
        isEformData = true;
        noteId = Integer.valueOf((String) eform.get("fdid"));
    }

    public NoteDisplayNonNote(PatientForm patientForm) {
        //SimpleDateFormat sdf = new SimpleDateFormat("yy/MM/dd HH:mm:ss");

        date = patientForm.edited;
        if (date == null) {
            date = patientForm.created;
        }
        created = patientForm.created;
        note = patientForm.formName;
        noteId = patientForm.formId;
        linkInfo = patientForm.jsp;
        problem = patientForm.problem;
        isEncounterForm = true;
    }

    /**
     * Builds an invoice timeline entry by loading its active items and providers from the supplied DAOs.
     *
     * @param h1          BillingONCHeader1 invoice header
     * @param billingDao  BillingONCHeader1Dao invoice-item lookup
     * @param providerDao ProviderDao biller and creator lookup
     */
    public NoteDisplayNonNote(BillingONCHeader1 h1, BillingONCHeader1Dao billingDao, ProviderDao providerDao) {
        this(h1, billingDao.findActiveItems(h1.getId()),
                invoiceProvider(providerDao, h1.getProviderNo()),
                invoiceProvider(providerDao, h1.getCreator()));
    }

    private static Provider invoiceProvider(ProviderDao providerDao, String number) {
        return number == null || number.isEmpty() ? null : providerDao.getProvider(number);
    }

    /** Builds an invoice from the selected page without further database reads. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public NoteDisplayNonNote(BillingONCHeader1 h1, List<BillingONItem> items, Provider biller, Provider author) {
        date = invoiceDate(h1);
        StringBuilder tmpNote = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) tmpNote.append("; ");
            tmpNote.append(items.get(i).getServiceCode());
        }

        String billerNo = h1.getProviderNo();
        String creatorNo = h1.getCreator();
        boolean hasCreator = creatorNo != null && !creatorNo.isEmpty();
        boolean knownBiller = billerNo != null && !billerNo.isEmpty() && biller != null;
        String pname = knownBiller ? biller.getFormattedName() : "Not Set";
        String creator = hasCreator && author != null ? author.getFormattedName() : "Not Set";

        // EntityManager.find returned the requested spelling even for a collation alias.
        // An unresolved creator clears the displayed provider. An absent one keeps the biller.
        if (hasCreator && author != null) {
            providerName = creator;
            providerNo = creatorNo;
        } else if (!hasCreator && knownBiller) {
            providerName = pname;
            providerNo = billerNo;
        }

        tmpNote.append(" billed by ").append(creator);
        if (!pname.equalsIgnoreCase(creator)) {
            tmpNote.append(" for ").append(pname);
        }

        note = tmpNote.toString();
        noteId = h1.getId();
        linkInfo = "/billing/CA/ON/BillingONCorrection?billing_no=" + noteId.toString();
        isInvoice = true;
    }

    private static Date invoiceDate(BillingONCHeader1 header) {
        Date billDate = header.getBillingDate();
        if (billDate == null) return null;

        Calendar day = Calendar.getInstance();
        day.setTime(billDate);
        Date billTime = header.getBillingTime();
        if (billTime != null) {
            Calendar time = Calendar.getInstance();
            time.setTime(billTime);
            day.set(Calendar.HOUR_OF_DAY, time.get(Calendar.HOUR_OF_DAY));
            day.set(Calendar.MINUTE, time.get(Calendar.MINUTE));
            day.set(Calendar.SECOND, time.get(Calendar.SECOND));
        }
        return day.getTime();
    }

    public ArrayList<String> getEditorNames() {
        return (new ArrayList<String>());
    }

    public String getEncounterType() {
        return "";
    }

    public boolean getHasHistory() {
        return false;
    }

    public ArrayList<String> getIssueDescriptions() {
        return (new ArrayList<String>());
    }

    public String getLocation() {
        return null;
    }

    public String getNote() {
        return note;
    }

    public Integer getNoteId() {
        return noteId;
    }

    public CaseManagementNoteLink getNoteLink() {
        return null;
    }

    public Date getObservationDate() {
        return date;
    }

    public String getProgramName() {
        return null;
    }

    public String getProviderName() {
        return providerName;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getRevision() {
        return null;
    }

    public String getRoleName() {
        return null;
    }

    public Prescription getRxFromAnnotation(CaseManagementNoteLink cmnl) {
        return null;
    }

    public String getStatus() {
        return null;
    }

    public Date getUpdateDate() {
        return date;
    }

    public String getUuid() {
        return null;
    }

    public boolean isCpp() {
        return false;
    }

    public boolean containsIssue(String issueCode) {
        return false;
    }

    public boolean isDocument() {
        return false;
    }

    public boolean isEditable() {
        return false;
    }

    public boolean isEformData() {
        return isEformData;
    }

    public boolean isGroupNote() {
        return false;
    }

    public boolean isLocked() {
        return false;
    }

    public boolean isReadOnly() {
        return false;
    }

    public boolean isRxAnnotation() {
        return false;
    }

    public boolean isSigned() {
        return false;
    }

    public boolean isEncounterForm() {
        return isEncounterForm;
    }

    public String getLinkInfo() {
        return linkInfo;
    }

    /** Why the form cannot be opened, for the clinician; null when it can. */
    public String getProblem() {
        return problem;
    }

    @Override
    public String getEncounterTime() {
        // TODO Auto-generated method stub
        return null;
    }

    @Override
    public String getEncounterTransportationTime() {
        // TODO Auto-generated method stub
        return null;
    }

    public boolean isInvoice() {
        return isInvoice;
    }

    public void setInvoice(boolean isInvoice) {
        this.isInvoice = isInvoice;
    }

    public boolean isTicklerNote() {
        return false;
    }

    public boolean isExternalNote() {
        return false;
    }

    public boolean isEmailNote() {
        return false;
    }

    public Date getCreated() {
        return created;
    }

    public void setCreated(Date created) {
        this.created = created;
    }

}
