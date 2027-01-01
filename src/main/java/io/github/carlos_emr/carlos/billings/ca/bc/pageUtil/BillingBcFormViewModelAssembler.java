/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingBC.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.ServiceCodeValidationLogic;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.entities.PaymentType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link BillingBcFormViewModel} for {@code billing/CA/BC/billingBC.jsp},
 * replacing the scriptlet setup and JSP declaration DAO caches that previously lived
 * inside the page.
 *
 * @since 2027-01-01
 */
@Service
public class BillingBcFormViewModelAssembler {

    private static final Logger log = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    // Only coding systems backed by JSON search endpoints (dxJSONCodeSearch.js) are offered (DEF-052).
    private static final Set<String> SEARCHABLE_CODING_SYSTEMS = Set.of("icd9", "icd10");

    private final PropertyDao propertyDao;
    private final DemographicManager demographicManager;
    private final BillingreferralDao billingReferralDao;
    private final SupServiceCodeAssocDAO supDao;
    private final ServiceCodeAssociationService serviceCodeAssociations;
    private final BillingPreferencesDAO billingPreferencesDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the BC billing form view-model assembler.
     *
     * @param propertyDao             PropertyDao for global and per-provider billing defaults
     * @param demographicManager      DemographicManager for loading the billed patient
     * @param billingReferralDao      BillingreferralDao for resolving recent referral doctor names
     * @param supDao                  SupServiceCodeAssocDAO for procedure/tray fee associations
     * @param serviceCodeAssociations ServiceCodeAssociationService for default dx code mappings
     * @param billingPreferencesDao   BillingPreferencesDAO for referral-type defaults
     * @param securityInfoManager     SecurityInfoManager for the {@code _eChart} header link check
     */
    public BillingBcFormViewModelAssembler(
            PropertyDao propertyDao,
            DemographicManager demographicManager,
            BillingreferralDao billingReferralDao,
            @Qualifier("supServiceCodeAssocDAO") SupServiceCodeAssocDAO supDao,
            ServiceCodeAssociationService serviceCodeAssociations,
            @Qualifier("billingPreferencesDAO") BillingPreferencesDAO billingPreferencesDao,
            SecurityInfoManager securityInfoManager) {
        this.propertyDao = propertyDao;
        this.demographicManager = demographicManager;
        this.billingReferralDao = billingReferralDao;
        this.supDao = supDao;
        this.serviceCodeAssociations = serviceCodeAssociations;
        this.billingPreferencesDao = billingPreferencesDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Assembles the view model from the staged {@link BillingSessionBean} on the request.
     *
     * @param request      HttpServletRequest carrying {@code billingSessionBean} and optional query/attribute state
     * @param loggedInInfo LoggedInInfo current signed-in practitioner
     * @return BillingBcFormViewModel immutable view model for {@code billingBC.jsp}
     */
    public BillingBcFormViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        BillingSessionBean bean = (BillingSessionBean) request.getAttribute(BcBillStaging.BEAN_ATTRIBUTE);
        if (bean == null) {
            throw new IllegalStateException("Missing billingSessionBean request attribute for billingBC.jsp");
        }

        Demographic demo = demographicManager.getDemographic(loggedInInfo, bean.getPatientNo());
        BillingFormData billform = new BillingFormData();
        ServiceCodeValidationLogic lgc = new ServiceCodeValidationLogic();
        CarlosProperties props = CarlosProperties.getInstance();

        String frmType = request.getParameter("billType");
        String loadFromSession = request.getParameter("loadFromSession");
        String newWcbClaim = (String) request.getAttribute("newWCBClaim");

        String targetProvider = loggedInInfo.getLoggedInProviderNo();
        String alternateProvider = request.getParameter("xml_provider");
        if (StringUtils.isNotEmpty(alternateProvider)) {
            targetProvider = alternateProvider;
        }
        targetProvider = resolveDefaultProvider(targetProvider);

        if (bean.getBillingProvider() == null) {
            bean.setBillingProvider(targetProvider);
        } else {
            targetProvider = "none";
        }

        String defaultBillingForm = resolveConfiguredBillingForm(props, targetProvider);
        String configuredBillingForm = defaultBillingForm;
        if ("none".equals(targetProvider)) {
            defaultBillingForm = bean.getBillForm();
        }
        bean.setBillForm(billform.resolveBillingForm(defaultBillingForm));

        boolean billTypeChosen = frmType != null && !frmType.isBlank() && !"MSP".equals(frmType);
        boolean billTypeFromPhysicianDefault = false;
        if (!billTypeChosen && "PRI".equals(configuredBillingForm) && "PRI".equals(bean.getBillForm())) {
            bean.setBillType("Pri");
            billTypeFromPhysicianDefault = true;
        }

        String defaultServiceLocation = resolveDefaultServiceLocation(props, targetProvider);
        if (bean.getVisitType() == null) {
            bean.setVisitType(defaultServiceLocation);
        }

        String userReferralPref = resolveReferralPreference(targetProvider);

        Date today = new Date();
        BillingFormData.BillingService[] billlist1 = filterServices(billform, lgc, "Group1", bean, today, demo);
        BillingFormData.BillingService[] billlist2 = filterServices(billform, lgc, "Group2", bean, today, demo);
        BillingFormData.BillingService[] billlist3 = filterServices(billform, lgc, "Group3", bean, today, demo);

        Map<String, String> assocCodeMap = new LinkedHashMap<>();
        fillDxcodeList(billlist1, assocCodeMap);
        fillDxcodeList(billlist2, assocCodeMap);
        fillDxcodeList(billlist3, assocCodeMap);

        String group1Header = StringUtils.defaultString(billform.getServiceGroupName("Group1", bean.getBillForm()));
        String group2Header = StringUtils.defaultString(billform.getServiceGroupName("Group2", bean.getBillForm()));
        String group3Header = StringUtils.defaultString(billform.getServiceGroupName("Group3", bean.getBillForm()));

        String shownBillType = ("none".equals(targetProvider) && frmType != null) || bean.getBillType() == null
                ? frmType : bean.getBillType();
        BillingCreateBilling2Form wcbBillSeed =
                (BillingCreateBilling2Form) request.getAttribute(BillingCreateBilling2Form.WCB_BILL_SEED);
        boolean privateBill = "Pri".equals(shownBillType) && wcbBillSeed == null;
        LocalDate feeDay = BcFeeResolver.dayOf(
                StringUtils.isEmpty(bean.getServiceDate()) ? bean.getApptDate() : bean.getServiceDate());
        billform.setFeesOfBill(billlist1, privateBill, feeDay);
        billform.setFeesOfBill(billlist2, privateBill, feeDay);
        billform.setFeesOfBill(billlist3, privateBill, feeDay);

        BillingFormData.BillingPhysician[] billphysician = billform.getProviderList();
        List<BillingFormData.BillingVisit> billvisit = billform.getVisitType(bean.getBillRegion());
        BillingFormData.Location[] billlocation = billform.getLocationList(bean.getBillRegion());
        BillingFormData.BillingForm[] billformlist = billform.getFormList();

        Integer demographicId = demo == null ? null : demo.getDemographicNo();
        List<String> recentReferralIds = demographicId == null
                ? List.of() : safeList(billform.getRecentReferralDoctorsList(demographicId));

        if (request.getAttribute("loadFromSession") != null) {
            loadFromSession = "y";
        }
        HttpSession session = request.getSession(false);
        BillingCreateBillingForm thisForm = null;
        if (session != null) {
            thisForm = (BillingCreateBillingForm) session.getAttribute("BillingCreateBillingForm");
            if (loadFromSession == null) {
                session.removeAttribute("BillingCreateBillingForm");
            }
        }
        if (thisForm == null) {
            thisForm = new BillingCreateBillingForm();
        }

        String masterRefDoctorName = "none";
        String masterRefDoctorNum = "";
        if (demo != null && StringUtils.isNotBlank(demo.getFamilyDoctorNumber())) {
            masterRefDoctorName = StringUtils.defaultString(demo.getFamilyDoctorName());
            masterRefDoctorNum = demo.getFamilyDoctorNumber();
        }

        populateFormDefaults(thisForm, bean, demo, props, userReferralPref, targetProvider, masterRefDoctorNum,
                request.getParameter("billType"), wcbBillSeed);

        String formBillType = thisForm.getXml_billtype();
        boolean carryBillType = formBillType != null && !formBillType.isBlank()
                && !"MSP".equals(formBillType)
                && !(billTypeFromPhysicianDefault && "Pri".equals(formBillType));

        List<BillingBcFormViewModel.FormOption> formOptions = buildFormOptions(billformlist, bean.getBillForm());
        List<BillingBcFormViewModel.PhysicianOption> physicianOptions =
                buildPhysicianOptions(billphysician, thisForm.getXml_provider());
        List<BillingBcFormViewModel.LocationOption> locationOptions =
                buildLocationOptions(billlocation, thisForm.getXml_location());
        List<BillingBcFormViewModel.VisitOption> visitOptions =
                buildVisitOptions(billvisit, thisForm.getXml_visittype());
        List<BillingBcFormViewModel.PaymentMethodOption> paymentMethodOptions =
                buildPaymentMethodOptions(billform.getPaymentTypes(), thisForm.getXml_billtype(),
                        thisForm.getXml_encounter(), props);

        List<String> codingSystems = buildSearchableCodingSystems();
        boolean icd10Available = codingSystems.stream().anyMatch("icd10"::equalsIgnoreCase);
        boolean showMspDxSystem = "false".equals(props.getProperty("DISABLE_MSP_DX_SYSTEM"));
        boolean showDxReference = "yes".equals(props.getProperty("BILLING_DX_REFERENCE"));

        String assignedProviderName = "Unknown";
        if (demo != null && StringUtils.isNotBlank(demo.getProviderNo())) {
            assignedProviderName = StringUtils.defaultString(billform.getProviderName(demo.getProviderNo()));
        }

        boolean canViewEChart = securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "x", null);
        String contextPath = StringUtils.defaultString(request.getContextPath());
        String encounterUrl = buildEncounterUrl(contextPath, loggedInInfo.getLoggedInProviderNo(), demographicId);
        String invoiceListUrl = contextPath + "/billing/CA/BC/reprocessBill?filterPatient=true&demographicNo="
                + encode(demographicId == null ? "" : String.valueOf(demographicId));

        Integer wcbId = (Integer) request.getAttribute("WCBFormId");
        String wcbQuery = wcbId != null ? "?wcbid=" + wcbId : "";

        Map<String, String> trayMap = supDao.getAssociationKeyValues();
        return new BillingBcFormViewModel(
                StringUtils.defaultString(bean.getPatientNo()),
                demo == null ? "" : StringUtils.defaultString(demo.getLastName()),
                demo == null ? "" : StringUtils.defaultString(demo.getFirstName()),
                demo == null ? "" : StringUtils.defaultString(demo.getAge()),
                assignedProviderName,
                canViewEChart,
                encounterUrl,
                invoiceListUrl,
                StringUtils.defaultString((String) request.getAttribute(BcBillStaging.KEY_PARAMETER)),
                StringUtils.defaultString(bean.getBillRegion()),
                StringUtils.defaultString(bean.getApptNo()),
                StringUtils.defaultString(bean.getApptProviderNo()),
                StringUtils.defaultString(bean.getBillForm()),
                wcbQuery,
                "1".equals(newWcbClaim),
                feeDay.toString(),
                privateBill,
                showDxReference,
                formOptions,
                physicianOptions,
                StringUtils.defaultString(formBillType),
                carryBillType,
                locationOptions,
                visitOptions,
                paymentMethodOptions,
                icd10Available,
                showMspDxSystem,
                codingSystems,
                StringUtils.defaultString(thisForm.getXml_appointment_date()),
                StringUtils.defaultString(thisForm.getDependent()),
                StringUtils.defaultString(thisForm.getXml_refer1()),
                StringUtils.defaultString(thisForm.getRefertype1()),
                StringUtils.defaultString(thisForm.getRefertype2()),
                StringUtils.defaultString(thisForm.getXml_other1()),
                StringUtils.defaultString(thisForm.getXml_other2()),
                StringUtils.defaultString(thisForm.getXml_diagnostic_detail1()),
                StringUtils.defaultString(thisForm.getCorrespondenceCode()),
                buildRecentReferralDoctors(recentReferralIds),
                masterRefDoctorNum,
                masterRefDoctorName,
                group1Header,
                group2Header,
                group3Header,
                toServiceCodeItems(billlist1),
                toServiceCodeItems(billlist2),
                toServiceCodeItems(billlist3),
                toPairsJson(assocCodeMap),
                toPairsJson(trayMap));
    }

    private String resolveDefaultProvider(String targetProvider) {
        List<Property> props = propertyDao.findByNameAndProvider(
                Property.PROPERTY_KEY.default_billing_provider, targetProvider);
        if (props != null && !props.isEmpty() && props.get(0) != null) {
            String value = props.get(0).getValue();
            if (value != null && !"clinicdefault".equalsIgnoreCase(value)) {
                return value;
            }
        }
        return targetProvider;
    }

    private String resolveConfiguredBillingForm(CarlosProperties props, String targetProvider) {
        String defaultBillingForm = props.getProperty("default_view");
        if (defaultBillingForm != null) {
            defaultBillingForm = defaultBillingForm.trim();
        }
        List<Property> globalProps = propertyDao.findGlobalByName(Property.PROPERTY_KEY.default_billing_form.name());
        if (globalProps != null && !globalProps.isEmpty() && globalProps.get(0) != null) {
            String value = globalProps.get(0).getValue();
            if (StringUtils.isNotEmpty(value)
                    && !Property.PROPERTY_VALUE.clinicdefault.name().equalsIgnoreCase(value)) {
                defaultBillingForm = value;
            }
        }
        List<Property> userProps = propertyDao.findByNameAndProvider(
                Property.PROPERTY_KEY.default_billing_form, targetProvider);
        if (userProps != null && !userProps.isEmpty() && userProps.get(0) != null) {
            String value = userProps.get(0).getValue();
            if (StringUtils.isNotEmpty(value)
                    && !Property.PROPERTY_VALUE.clinicdefault.name().equalsIgnoreCase(value.trim())) {
                defaultBillingForm = value;
            }
        }
        return defaultBillingForm;
    }

    private String resolveDefaultServiceLocation(CarlosProperties props, String targetProvider) {
        String defaultLocation = StringUtils.defaultString(props.getProperty("visittype"));
        List<Property> globalProps = propertyDao.findGlobalByName(
                Property.PROPERTY_KEY.bc_default_service_location.toString());
        if (globalProps != null && !globalProps.isEmpty() && globalProps.get(0) != null
                && globalProps.get(0).getValue() != null) {
            defaultLocation = globalProps.get(0).getValue();
        }
        List<Property> userProps = propertyDao.findByNameAndProvider(
                Property.PROPERTY_KEY.bc_default_service_location, targetProvider);
        if (userProps != null && !userProps.isEmpty() && userProps.get(0) != null) {
            String value = userProps.get(0).getValue();
            if (StringUtils.isNotEmpty(value)
                    && !Property.PROPERTY_VALUE.clinicdefault.name().equalsIgnoreCase(value)) {
                defaultLocation = value;
            }
        }
        if (defaultLocation.contains("|")) {
            defaultLocation = defaultLocation.split("\\|", 2)[0].trim();
        }
        return defaultLocation;
    }

    private String resolveReferralPreference(String targetProvider) {
        BillingPreference pref = billingPreferencesDao.getUserBillingPreference(targetProvider);
        if (pref == null) {
            return "";
        }
        if (pref.getReferral() == 1) {
            return "T";
        }
        if (pref.getReferral() == 2) {
            return "B";
        }
        return "";
    }

    private BillingFormData.BillingService[] filterServices(BillingFormData billform, ServiceCodeValidationLogic lgc,
            String group, BillingSessionBean bean, Date today, Demographic demo) {
        BillingFormData.BillingService[] services = lgc.filterServiceCodeList(
                billform.getServiceList(group, bean.getBillForm(), bean.getBillRegion(), today), demo);
        return services == null ? new BillingFormData.BillingService[0] : services;
    }

    private void fillDxcodeList(BillingFormData.BillingService[] serviceList, Map<String, String> dxcodeList) {
        for (BillingFormData.BillingService service : serviceList) {
            String serviceCode = service.getServiceCode();
            serviceCodeAssociations.find(serviceCode).ifPresent(association -> {
                if (association.dxCodes() != null && !association.dxCodes().isEmpty()) {
                    dxcodeList.put(serviceCode, association.dxCodes().getFirst());
                }
            });
        }
    }

    private void populateFormDefaults(BillingCreateBillingForm form, BillingSessionBean bean, Demographic demo,
            CarlosProperties props, String userReferralPref, String targetProvider, String masterRefDoctorNum,
            String billTypeParam, BillingCreateBilling2Form wcbBillSeed) {
        form.setXml_provider(bean.getBillingProvider());
        String visitLocation = props.getProperty("visitlocation");
        if (StringUtils.isNotEmpty(visitLocation)) {
            String[] parts = visitLocation.split("\\|", 2);
            if (parts.length == 2) {
                String desc = parts[1].replaceAll("[^A-Za-z]+", "").toUpperCase(Locale.ROOT);
                form.setXml_location(parts[0] + "|" + desc);
            }
        }
        form.setXml_visittype(bean.getVisitType());
        if ("YES".equalsIgnoreCase(props.getProperty("BC_DEFAULT_ALT_BILLING"))) {
            form.setXml_encounter("8");
        }
        String serviceDate = StringUtils.isEmpty(bean.getServiceDate()) ? bean.getApptDate() : bean.getServiceDate();
        form.setXml_appointment_date(serviceDate);
        if (bean.getBillType() != null) {
            form.setXml_billtype(bean.getBillType());
        } else if (billTypeParam != null) {
            form.setXml_billtype(billTypeParam);
        }
        if (demo != null && "66".equals(demo.getVer())) {
            form.setDependent("66");
        }
        form.setCorrespondenceCode(bean.getCorrespondenceCode());
        form.setRefertype1(userReferralPref);
        form.setRefertype2(userReferralPref);

        if (StringUtils.isBlank(form.getXml_refer1())) {
            boolean autoPopulateRefer = false;
            List<Property> globalAuto = propertyDao.findGlobalByName("auto_populate_refer");
            if (globalAuto != null) {
                for (Property p : globalAuto) {
                    if (p != null && "true".equalsIgnoreCase(p.getValue())) {
                        autoPopulateRefer = true;
                        break;
                    }
                }
            }
            if (!autoPopulateRefer) {
                autoPopulateRefer = propertyDao.isActiveBooleanProperty(
                        Property.PROPERTY_KEY.auto_populate_refer, targetProvider);
            }
            if (autoPopulateRefer) {
                form.setXml_refer1(masterRefDoctorNum);
            }
        }

        if (wcbBillSeed != null) {
            form.setXml_billtype(wcbBillSeed.getXml_billtype());
            form.setXml_other1(wcbBillSeed.getXml_other1());
            form.setXml_other2(wcbBillSeed.getXml_other2());
            form.setXml_diagnostic_detail1(wcbBillSeed.getXml_diagnostic_detail1());
        }
    }

    private static List<BillingBcFormViewModel.FormOption> buildFormOptions(
            BillingFormData.BillingForm[] forms, String selectedForm) {
        if (forms == null) {
            return List.of();
        }
        List<BillingBcFormViewModel.FormOption> options = new ArrayList<>(forms.length);
        for (BillingFormData.BillingForm form : forms) {
            String code = StringUtils.defaultString(form.getFormCode());
            options.add(new BillingBcFormViewModel.FormOption(
                    code, StringUtils.defaultString(form.getDescription()), code.equalsIgnoreCase(selectedForm)));
        }
        return options;
    }

    private static List<BillingBcFormViewModel.PhysicianOption> buildPhysicianOptions(
            BillingFormData.BillingPhysician[] physicians, String selectedProvider) {
        if (physicians == null) {
            return List.of();
        }
        List<BillingBcFormViewModel.PhysicianOption> options = new ArrayList<>(physicians.length);
        for (BillingFormData.BillingPhysician physician : physicians) {
            String providerNo = StringUtils.defaultString(physician.getProviderNo());
            options.add(new BillingBcFormViewModel.PhysicianOption(
                    providerNo, StringUtils.defaultString(physician.getProviderName()),
                    Objects.equals(providerNo, selectedProvider)));
        }
        return options;
    }

    private static List<BillingBcFormViewModel.LocationOption> buildLocationOptions(
            BillingFormData.Location[] locations, String selectedLocation) {
        if (locations == null) {
            return List.of();
        }
        List<BillingBcFormViewModel.LocationOption> options = new ArrayList<>(locations.length);
        for (BillingFormData.Location loc : locations) {
            String code = StringUtils.defaultString(loc.getBillingLocation());
            String rawDesc = StringUtils.defaultString(loc.getDescription());
            String value = code + "|" + rawDesc.replaceAll("[^A-Za-z]+", "").toUpperCase(Locale.ROOT);
            // Fall back to the code when a clarification-code row has blank description text (DEF-222).
            String label = StringUtils.isNotBlank(rawDesc) ? rawDesc : code;
            options.add(new BillingBcFormViewModel.LocationOption(value, label, value.equals(selectedLocation)));
        }
        return options;
    }

    private static List<BillingBcFormViewModel.VisitOption> buildVisitOptions(
            List<BillingFormData.BillingVisit> visits, String selectedVisit) {
        if (visits == null) {
            return List.of();
        }
        List<BillingBcFormViewModel.VisitOption> options = new ArrayList<>(visits.size());
        for (BillingFormData.BillingVisit visit : visits) {
            String visitType = StringUtils.defaultString(visit.getVisitType());
            options.add(new BillingBcFormViewModel.VisitOption(
                    visitType, StringUtils.defaultString(visit.getDescription()),
                    visit.getVisitType() != null && visit.getVisitType().equals(selectedVisit)));
        }
        return options;
    }

    private static List<BillingBcFormViewModel.PaymentMethodOption> buildPaymentMethodOptions(
            List<PaymentType> allTypes, String billType, String encounterPayment, CarlosProperties props) {
        String defaultPaymentMethod = StringUtils.isNotBlank(encounterPayment)
                ? encounterPayment : props.getProperty("DEFAULT_PAYMENT_METHOD", "");
        List<BillingBcFormViewModel.PaymentMethodOption> options = new ArrayList<>();
        if (allTypes == null) {
            return options;
        }
        boolean isPrivate = "Pri".equalsIgnoreCase(billType);
        boolean skippedFirstNonPrivate = false;
        for (PaymentType item : allTypes) {
            String id = StringUtils.defaultString(item.getId());
            if (isPrivate) {
                if (!skippedFirstNonPrivate && ("6".equals(id) || "8".equals(id))) {
                    skippedFirstNonPrivate = true;
                    continue;
                }
            } else if (!"6".equals(id) && !"8".equals(id)) {
                continue;
            }
            options.add(new BillingBcFormViewModel.PaymentMethodOption(
                    id, StringUtils.defaultString(item.getPaymentType()), id.equals(defaultPaymentMethod)));
        }
        return options;
    }

    private static List<String> buildSearchableCodingSystems() {
        String[] configured = new dxResearchCodingSystem().getCodingSystems();
        if (configured == null) {
            return List.of();
        }
        List<String> searchable = new ArrayList<>();
        for (String system : configured) {
            String trimmed = StringUtils.trimToEmpty(system);
            if (SEARCHABLE_CODING_SYSTEMS.contains(trimmed.toLowerCase(Locale.ROOT))) {
                searchable.add(trimmed);
            }
        }
        return searchable;
    }

    private List<BillingBcFormViewModel.ReferralDoctor> buildRecentReferralDoctors(List<String> referralIds) {
        List<BillingBcFormViewModel.ReferralDoctor> doctors = new ArrayList<>(referralIds.size());
        for (String number : referralIds) {
            String name = StringUtils.defaultString(billingReferralDao.getReferralDocName(number));
            doctors.add(new BillingBcFormViewModel.ReferralDoctor(StringUtils.defaultString(number), name));
        }
        return doctors;
    }

    private static List<BillingBcFormViewModel.ServiceCodeItem> toServiceCodeItems(
            BillingFormData.BillingService[] services) {
        List<BillingBcFormViewModel.ServiceCodeItem> items = new ArrayList<>(services.length);
        for (BillingFormData.BillingService service : services) {
            items.add(new BillingBcFormViewModel.ServiceCodeItem(
                    StringUtils.defaultString(service.getServiceCode()),
                    StringUtils.defaultString(service.getDescription()),
                    StringUtils.defaultString(service.getPrice())));
        }
        return items;
    }

    private static String buildEncounterUrl(String contextPath, String providerNo, Integer demographicId) {
        String encodedProvider = encode(providerNo);
        String encodedDemo = encode(demographicId == null ? "" : String.valueOf(demographicId));
        String encodedDate = encode(new Date().toString());
        return contextPath + "/encounter/IncomingEncounter?providerNo=" + encodedProvider
                + "&appointmentNo=&demographicNo=" + encodedDemo
                + "&curProviderNo=" + encodedProvider
                + "&reason=&encType=face+to+face+encounter+with+client&userName=&curDate=" + encodedDate
                + "&appointmentDate=&startTime=&status=&apptProvider_no=&providerview=" + encodedProvider;
    }

    private static String toPairsJson(Map<String, String> associations) {
        if (associations == null || associations.isEmpty()) {
            return "[]";
        }
        List<String[]> pairs = new ArrayList<>(associations.size());
        for (Map.Entry<String, String> entry : associations.entrySet()) {
            pairs.add(new String[]{
                    StringUtils.defaultString(entry.getKey()),
                    StringUtils.defaultString(entry.getValue())
            });
        }
        try {
            return JSON.writeValueAsString(pairs);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize BC billing code association map: {}", LogSafe.exceptionTrace(e));
            return "[]";
        }
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String encode(String value) {
        return URLEncoder.encode(Objects.toString(value, ""), StandardCharsets.UTF_8);
    }
}
