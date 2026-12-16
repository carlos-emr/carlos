/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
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
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The authorized provider editor's posted contact fields and its pre-edit history snapshot. */
public final class ProviderRecordPhoneForm {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ATTRIBUTE = ProviderRecordPhoneForm.class.getName();
    private static final String SLP_PASSWORD = "xml_p_slppassword";
    private static final List<String> XML_FIELDS = List.of("xml_p_pager", "xml_p_cell", "xml_p_phone2", "xml_p_fax");
    private static final Map<String, String> LABELS = Map.of("phone", "admin.provider.formHomePhone",
            "workphone", "admin.provider.formWorkPhone", "xml_p_pager", "admin.provider.formPager",
            "xml_p_cell", "admin.provider.formCell", "xml_p_phone2", "admin.provider.formOtherPhone",
            "xml_p_fax", "admin.provider.formFax");
    private final Provider provider;
    private final ProviderArchive history;
    private final PhoneFormResult result;
    private final String xmlAfter;
    private final String xmlAsPosted;

    /** Run after the action or JSP's own access checks, before even the billing centre or history is saved. */
    public static ProviderRecordPhoneForm check(HttpServletRequest request, boolean creating) {
        var checked = (ProviderRecordPhoneForm) request.getAttribute(ATTRIBUTE);
        if (checked == null) {
            String id = request.getParameter("provider_no");
            Provider prior = !creating && id != null ? SpringUtils.getBean(ProviderDao.class).getProvider(id) : null;
            checked = new ProviderRecordPhoneForm(request, prior, creating);
            request.setAttribute(ATTRIBUTE, checked);
        }
        return checked;
    }

    private final boolean creating;

    private ProviderRecordPhoneForm(HttpServletRequest request, Provider prior, boolean creating) {
        this.creating = creating;
        provider = creating ? new Provider() : prior;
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
    private static ProviderArchive snapshot(Provider provider) {
        ProviderArchive row = new ProviderArchive();
        // Archive only the provider fields shared with the history schema. Its id is generated.
        row.setProviderNo(provider.getProviderNo());
        row.setLastName(provider.getLastName());
        row.setFirstName(provider.getFirstName());
        row.setProviderType(provider.getProviderType());
        row.setSpecialty(provider.getSpecialty());
        row.setTeam(provider.getTeam());
        row.setSex(provider.getSex());
        row.setDob(provider.getDob());
        row.setAddress(provider.getAddress());
        row.setOhipNo(provider.getOhipNo());
        row.setRmaNo(provider.getRmaNo());
        row.setBillingNo(provider.getBillingNo());
        row.setHsoNo(provider.getHsoNo());
        row.setStatus(provider.getStatus());
        row.setProviderActivity(provider.getProviderActivity());
        row.setPractitionerNo(provider.getPractitionerNo());
        row.setPractitionerNoType(provider.getPractitionerNoType());
        row.setEmail(provider.getEmail());
        row.setTitle(provider.getTitle());
        row.setLastUpdateUser(provider.getLastUpdateUser());
        row.setLastUpdateDate(provider.getLastUpdateDate());
        row.setSignedConfidentiality(provider.getSignedConfidentiality());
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

    /** Null on success; otherwise the localized phone error page with the allowlisted retry fields. */
    public String refusal(HttpServletRequest request, HttpServletResponse response) {
        if (!result.refused()) return null;
        // Carry a clear, but never put a submitted credential into the response.
        String password = request.getParameter(SLP_PASSWORD);
        boolean passwordCleared = "".equals(password);
        PhoneFormErrors.retry(request, creating ? "/admin/ProviderAddARecord" : "/admin/ProviderUpdate", LABELS,
                List.of("address", "billcenter", "billing_no", "dob", "email", "first_name", "hso_no", "last_name",
                        "officialFirstName", "officialLastName", "officialSecondName", "ohip_no", "practitionerNo",
                        "practitionerNoType", "provider_activity", "provider_no", "provider_type", "rma_no", "sex",
                        "signed_confidentiality", "sites", "specialty", "status", "supervisor", "team",
                        "xml_p_billinggroup_no", "xml_p_nbr", "xml_p_slpusername", "xml_p_specialty_code"),
                passwordCleared ? Map.of(SLP_PASSWORD, "") : Map.of());
        if (password != null && !passwordCleared) request.setAttribute("phoneRetryProviderPassword", true);
        return PhoneFormErrors.refuse(request, response, result, LABELS);
    }

    /** The caller binds the ordinary fields and chooses a provider identifier before calling this method. */
    public void save() {
        if (result.refused() || provider == null) {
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
