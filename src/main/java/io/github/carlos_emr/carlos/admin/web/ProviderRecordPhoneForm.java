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
package io.github.carlos_emr.carlos.admin.web;

import java.security.SecureRandom;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.IsoDates;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The authorized provider editor's provider number, contact fields and date of birth, checked
 * before anything is saved, and its pre-edit history snapshot.
 */
public final class ProviderRecordPhoneForm {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_NUMBER_ATTEMPTS = 20;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ATTRIBUTE = ProviderRecordPhoneForm.class.getName();
    private static final String SLP_PASSWORD = "xml_p_slppassword";
    private static final String EARLIEST_BIRTH = "1900-01-01";
    private static final List<String> XML_FIELDS = List.of("xml_p_pager", "xml_p_cell", "xml_p_phone2", "xml_p_fax");
    private static final Map<String, String> LABELS = Map.of("phone", "admin.provider.formHomePhone",
            "workphone", "admin.provider.formWorkPhone", "xml_p_pager", "admin.provider.formPager",
            "xml_p_cell", "admin.provider.formCell", "xml_p_phone2", "admin.provider.formOtherPhone",
            "xml_p_fax", "admin.provider.formFax");
    private final boolean creating;
    private final String providerNo;
    private final Provider provider;
    private final ProviderArchive history;
    private final PhoneFormResult result;
    private final String xmlAfter;
    private final String xmlAsPosted;
    private final Date dateOfBirth;
    private final boolean dateOfBirthRefused;

    /** Run after the access checks of the controller or the JSP, before even the billing centre or history is saved. */
    public static ProviderRecordPhoneForm check(HttpServletRequest request, boolean creating) {
        var checked = (ProviderRecordPhoneForm) request.getAttribute(ATTRIBUTE);
        if (checked == null || checked.creating != creating) {
            String id = checkedProviderNo(request, creating);
            Provider prior = null;
            if (!creating && id != null) {
                prior = SpringUtils.getBean(ProviderDao.class).getProvider(id);
                // A legacy identifier is accepted only for that exact, existing record.
                if (prior == null || !id.equals(prior.getProviderNo())) {
                    id = null;
                }
            }
            checked = new ProviderRecordPhoneForm(request, id, prior, creating);
            request.setAttribute(ATTRIBUTE, checked);
        }
        return checked;
    }

    /**
     * Check the number that will actually be saved. For an automatic add the submitted value
     * is a placeholder, so choose the number here, before site-range checks and the first write.
     */
    private static String checkedProviderNo(HttpServletRequest request, boolean creating) {
        ProviderNumberValidator validator = SpringUtils.getBean(ProviderNumberValidator.class);
        if (creating && CarlosProperties.getInstance().isProviderNoAuto()) {
            ProviderDao providers = SpringUtils.getBean(ProviderDao.class);
            for (int attempt = 0; attempt < MAX_NUMBER_ATTEMPTS; attempt++) {
                String candidate = Integer.toString(RANDOM.nextInt(100000, 1000000));
                if (validator.isValid(candidate) && !providers.providerExists(candidate)) {
                    return candidate;
                }
            }
            return null;
        }
        String posted = request.getParameter("provider_no");
        boolean valid = creating ? validator.isValid(posted) : validator.isValidExisting(posted);
        return valid ? posted : null;
    }

    private ProviderRecordPhoneForm(HttpServletRequest request, String providerNo, Provider prior, boolean creating) {
        this.providerNo = providerNo;
        this.creating = creating;
        Date stored = prior == null ? null : prior.getDob();
        Date born = null;
        boolean refused = false;
        String postedBirth = StringUtils.trimToNull(request.getParameter("dob"));
        if (postedBirth != null && postedBirth.equals(MyDateFormat.getMyStandardDate(stored))) {
            // Nobody changed it. Stored dates of the first century exist (0001-01-01 stands for "no date"),
            // and reading such a text again would move it by the days between the two calendars.
            born = stored;
        } else if (postedBirth != null) {
            try {
                born = IsoDates.parseStrictDate(postedBirth);
                // A date field turns a year typed with two digits into 0081, which it calls valid.
                refused = postedBirth.compareTo(EARLIEST_BIRTH) < 0;
            } catch (ParseException notADate) {
                refused = true;
            }
        }
        dateOfBirth = born;
        dateOfBirthRefused = refused;
        provider = creating ? new Provider(providerNo) : prior;
        String xml = prior == null ? null : prior.getComments();
        List<PhoneFormValue> fields = new ArrayList<>();
        fields.add(value(request, "phone", "phone", prior == null ? null : prior.getPhone()));
        fields.add(value(request, "workphone", "work_phone", prior == null ? null : prior.getWorkPhone()));
        for (String tag : XML_FIELDS) {
            fields.add(value(request, tag, tag, SxmlMisc.getXmlContent(xml, tag)));
        }
        result = checkXmlChanges(xml, PhoneFormValidator.check(fields, PhoneRoute.FORM, null));
        history = prior != null && !result.refused() ? snapshot(prior) : null;
        xmlAfter = result.refused() ? xml : SxmlMisc.checkedProviderXml(request, xml, result.toStore(), false);
        boolean xmlFixed = result.serverFixes().stream().anyMatch(row -> row.field().equals("comments"));
        xmlAsPosted = xmlFixed ? SxmlMisc.checkedProviderXml(request, xml, result.toStore(), true) : null;
    }

    private static PhoneFormResult checkXmlChanges(String xml, PhoneFormResult checked) {
        Map<String, String> conflicts = new java.util.LinkedHashMap<>();
        for (String tag : XML_FIELDS) {
            if (checked.toStore().containsKey(tag) && !SxmlMisc.canReplaceXmlText(xml, tag)) {
                conflicts.put(tag, "phone.error.providerXmlConflict");
            }
        }
        return conflicts.isEmpty() ? checked : new PhoneFormResult(Map.of(), conflicts, Map.of(), null, List.of());
    }

    private static PhoneFormValue value(HttpServletRequest request, String name, String field, String shown) {
        String posted = request.getParameter(name);
        return new PhoneFormValue(PhoneFields.find("provider", field).orElseThrow(), name, posted != null,
                shown, posted, null, null, null, null, false);
    }

    /** All existing non-contact properties and the complete readable before-image of each contact. */
    // FindSecBugs BEAN_PROPERTY_INJECTION: copies fixed JavaBean fields between trusted persisted Provider and ProviderArchive entities, never from HTTP request parameters.
    @SuppressFBWarnings(
            value = "BEAN_PROPERTY_INJECTION",
            justification = "Copies fixed JavaBean fields between trusted persisted Provider and ProviderArchive entities, never from HTTP request parameters")
    private static ProviderArchive snapshot(Provider provider) {
        ProviderArchive row = new ProviderArchive();
        BeanUtils.copyProperties(provider, row);
        row.setId(null);
        provider.copyPhoneHistory(row);
        String comments = provider.getComments();
        for (String tag : XML_FIELDS) {
            String stored = SxmlMisc.getXmlContent(comments, "<" + tag + ">", "</" + tag + ">");
            if (PhoneNumber.isStoredShape(stored)) {
                comments = SxmlMisc.replaceXmlText(comments, tag, PhoneColumn.historyValue(stored));
            }
        }
        row.setComments(comments);
        return row;
    }

    public Provider provider() {
        return provider;
    }

    /** The posted date of birth; null when the field was left blank. */
    public Date dateOfBirth() {
        return dateOfBirth;
    }

    /**
     * Null on success; otherwise the localized error page: for a phone number with the allowlisted
     * retry fields, for a provider number or date of birth with the way back to the form.
     */
    public String refusal(HttpServletRequest request, HttpServletResponse response) {
        // The phone retry carries the number and date in hidden fields where nobody could correct them.
        if (providerNo == null || dateOfBirthRefused) {
            String message = providerNo == null ? "admin.provider.msgNumberInvalid" : "admin.provider.msgDobInvalid";
            request.setAttribute("phoneFormMessages", List.of(LocaleUtils.getMessage(request, message)));
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "phoneError";
        }
        if (!result.refused()) return null;
        // Carry a clear, but never put a submitted credential into the response.
        String password = request.getParameter(SLP_PASSWORD);
        boolean passwordCleared = "".equals(password);
        PhoneFormErrors.retry(request, creating ? "/admin/ProviderAddARecord" : "/admin/ProviderUpdate", LABELS,
                List.of(FormSubmissionGuard.PARAMETER, "address", "billcenter", "billing_no", "dob", "email", "first_name", "hso_no", "last_name",
                        "officialFirstName", "officialLastName", "officialSecondName", "ohip_no", "practitionerNo",
                        "practitionerNoType", "provider_activity", "provider_no", "provider_type", "rma_no", "sex",
                        "signed_confidentiality", "sites", "specialty", "status", "supervisor", "team",
                        "xml_p_billinggroup_no", "xml_p_nbr", "xml_p_slpusername", "xml_p_specialty_code"),
                passwordCleared ? Map.of(SLP_PASSWORD, "") : Map.of());
        if (password != null && !passwordCleared) request.setAttribute("phoneRetryProviderPassword", true);
        return PhoneFormErrors.refuse(request, response, result, LABELS);
    }

    /** The caller binds the ordinary fields without changing the checked provider number. */
    public void save() {
        save(null);
    }

    /**
     * Persists the provider record, archive history, phone originals, and an optional post-save
     * action (such as access revocation on deactivation) within one Spring transaction.
     *
     * @param postSave Runnable optional action to execute inside the same transaction, or {@code null}
     */
    public void save(Runnable postSave) {
        if (result.refused() || provider == null || providerNo == null || !providerNo.equals(provider.getProviderNo())) {
            throw new IllegalStateException("A checked provider is required");
        }
        var tx = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        tx.executeWithoutResult(status -> {
            if (result.toStore().containsKey("phone")) {
                provider.setPhone(result.toStore().get("phone"));
            }
            if (result.toStore().containsKey("workphone")) {
                provider.setWorkPhone(result.toStore().get("workphone"));
            }
            if (!Objects.equals(xmlAfter, provider.getComments())) {
                provider.setComments(xmlAfter);
            }
            ProviderDao providers = SpringUtils.getBean(ProviderDao.class);
            if (history == null) {
                providers.saveProvider(provider);
            } else {
                SpringUtils.getBean(ProviderArchiveDao.class).persist(history);
                providers.updateProvider(provider);
            }
            saveOriginals();
            if (postSave != null) {
                postSave.run();
            }
        });
    }

    private void saveOriginals() {
        if (result.serverFixes().isEmpty()) {
            return;
        }
        List<PhoneOriginalRow> originals = new ArrayList<>();
        var tags = JsonNodeFactory.instance.arrayNode();
        PhoneOriginalRow xmlFix = null;
        for (PhoneOriginalRow fix : result.serverFixes()) {
            if (fix.field().equals("comments")) {
                xmlFix = fix;
                // Each XML input has the same name as its physical tag.
                var tag = tags.addObject();
                try {
                    tag.put("tag", JSON.readTree(fix.detailJson()).required("tag").asText());
                } catch (JsonProcessingException failure) {
                    throw new IllegalStateException("Invalid provider phone fix metadata");
                }
                tag.put("fix", fix.fix());
            } else {
                String after = fix.field().equals("phone") ? provider.phoneAsNumber().stored() : provider.workPhoneAsNumber().stored();
                originals.add(original(fix, fix.before(), after, fix.detailJson()));
            }
        }
        if (xmlFix != null) {
            var detail = JsonNodeFactory.instance.objectNode();
            detail.set("tags", tags);
            originals.add(original(xmlFix, xmlAsPosted, provider.getComments(), detail.toString()));
        }
        SpringUtils.getBean(PhoneOriginalDao.class).save(originals, provider.getProviderNo());
    }

    private PhoneOriginalRow original(PhoneOriginalRow fix, String before, String after, String detail) {
        return new PhoneOriginalRow(null, fix.route(), fix.kind(), fix.table(), fix.field(), provider.getProviderNo(),
                before, after, fix.fix(), detail);
    }
}
