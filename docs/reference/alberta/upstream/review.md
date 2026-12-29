# Alberta specification evidence for source reviewers

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

Keep this file and its adjacent sources out of independent implementation workspaces.
This is a static analysis index. The [copy manifest](README.md) separately lists
the exact files redistributed on this branch, including associated profiles and
shared dependencies beyond the anchors here. Source revisions are fixed by that manifest.

## Method and boundaries

The review used separate passes over OSCAR Pro (O), Juno (J) and Juno Spring Boot (B).
Search terms included Alberta, AB, AHS, CLS, Connect Care, eDelivery, H-Link,
Netcare, PHN, TAK and ULI. Reviewers followed related form, message, test and
configuration paths and compared findings across versions. Blood group AB,
abnormal-result filters and sample records mentioning Netcare do not establish
Alberta functionality. The scope is limited to the listed feature families.

Each entry identifies a requirement family in the Markdown handoff. Ranges are
one-based lines at the pinned revision. A dash refers to the file as a whole.
Counts below refer to path occurrences per snapshot. Shared paths on two
branches count twice. Each project includes GPL version 2 in its COPYING file
and identifies GPLv2 in its build metadata. The per-file notices matter.

- **Hold** means no affirmative later-version grant established here. Such files
  remain observation-only. Silence does not prove an exclusive GPLv2 grant.
- **Later** means an explicit later-version option in the file. Only files in
  the copy manifest were imported. Test artifacts and catalogs were excluded.
- **V2** means an explicit GPL version 2 notice without a later-version option.
  No V2 file is included in the source collection. The OSCAR Pro order paths
  and the Juno provider assignment and inbox paths supply behavioral evidence.

## Reading the index

AH covers AHS intake, BI billing and eligibility, CL Calgary lab results, DY
Dynacare orders, EX Excelleris orders, ID provider identity, IM chart transfers,
NC Netcare, REG registration and reciprocal billing, and RT report routing.
The observations do not constitute a legal opinion, runtime test or live interface certification.

## OSCAR Pro

2 Hold, 21 Later, 18 V2.

| Family | Notice | Upstream path | Lines |
| --- | --- | --- | --- |
| CL | Hold | `src/main/resources/oscar/oscarLab/ca/all/upload/message_config.xml` | — |
| CL | Later | `src/main/java/org/oscarehr/common/dao/Hl7TextInfoDao.java` | 206-214,507-513 |
| CL | Later | `src/main/java/org/oscarehr/ws/LabUploadWs.java` | 62-87,254-316 |
| CL | Later | `src/main/java/oscar/oscarLab/FileUploadCheck.java` | 51-55,92-113 |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/Hl7textResultsData.java` | 333-386 |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java` | 167-175,337-371,542-547,899-971 |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/upload/handlers/CLSHandler.java` | 46-81 |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/util/Utilities.java` | 61-102 |
| CL | Later | `src/main/webapp/lab/CA/ALL/labDisplay.jsp` | 243-264,1437-1458,1614-1672,1862,1928-1933,2046 |
| CL, RT | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/CLSHandler.java` | 72-95,117-335,337-472,531-550,607-625,647-691,719-737 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/OrderConverter.java` | 194-220,545-553 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/Party.java` | 48 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/PartyConverter.java` | 75-117,180-255,281-305,326-370,382-388,417-428 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/PartyIdentifier.java` | 19-35,62-69 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/PatientPropertySet.java` | 23-28 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/ProvinceHelper.java` | 18-40,96-111,141-159 |
| DY | V2 | `src/main/java/org/oscarehr/integration/dynacare/eorder/converter/RequestEOrder.java` | 29 |
| DY | V2 | `src/test/java/org/oscarehr/integration/dynacare/eorder/converter/ProvinceHelperTest.java` | 44-51,285-291 |
| DY, EX | V2 | `src/main/java/org/oscarehr/integration/eOrder/common/EFormValueHelper.java` | 33-44 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/OrderServiceImpl.java` | 112-167 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/DiagnosticOrderConverter.java` | 123-140 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/FhirResourceHelper.java` | 44-90 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/PatientConverter.java` | 142-147 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/PatientPropertySet.java` | 23 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/provincial/EOrderBritishColumbia.java` | 96-117,234-320,570-590,755-764 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/provincial/EOrderOntario.java` | 140-178 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/provincial/OutOfProvinceBilling.java` | 10-14 |
| EX | V2 | `src/main/java/org/oscarehr/integration/excelleris/eorder/converter/provincial/ProvincialFactory.java` | 16-29,39-44 |
| REG | Hold | `src/main/webapp/js/check_hin.js` | 49-72 |
| REG | Later | `src/main/java/org/oscarehr/integration/born/BORN18MFormToXML.java` | 182-193 |
| REG | Later | `src/main/java/org/oscarehr/integration/born/BORNWbCsdXmlGenerator.java` | 574-576 |
| REG | Later | `src/main/java/org/oscarehr/integration/born/BORNWbXmlGenerator.java` | 1828-1830 |
| REG | Later | `src/main/java/org/oscarehr/integration/born/ONAREnhancedFormToXML.java` | 580-604 |
| REG | Later | `src/main/java/oscar/oscarBilling/ca/bc/MSP/CheckBillingData.java` | 269-277,367,460 |
| REG | Later | `src/main/java/oscar/oscarBilling/ca/on/OHIP/ExtractBean.java` | 150-202,297-310 |
| REG | Later | `src/main/java/oscar/oscarDemographic/data/ProvinceNames.java` | 66 |
| REG | Later | `src/main/java/oscar/oscarDemographic/pageUtil/Util.java` | 259-261 |
| REG | Later | `src/main/webapp/billing/CA/BC/billingCorrection.jsp` | 288 |
| REG | Later | `src/main/webapp/demographic/demographicaddarecordhtm.jsp` | 150-167,597-616,751-769,1473-1482 |
| REG | Later | `src/main/webapp/demographic/demographiceditdemographic.jsp` | 491-501 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java` | 375-421,529-594,602-813 |

## Juno

11 Hold, 34 Later, 3 V2.

| Family | Notice | Upstream path | Lines |
| --- | --- | --- | --- |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ORM_O01ConnectCareCancelHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationCancelHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareLabHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/Factory.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/messageTypes/MDM_T08_T02MessageHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/upload/handlers/AHSHandler.java` | 40-68 |
| BI | Hold | `src/main/frontend/src/common/directives/clinicaid/ca_field_autocomplete.js` | 15-28,120-122 |
| BI | Hold | `src/main/frontend/src/common/directives/clinicaid/ca_field_text.jsp` | 21-30 |
| BI | Later | `src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFacilityDao.java` | 39-43 |
| BI | Later | `src/main/java/org/oscarehr/billing/CA/service/EligibilityCheckService.java` | 49-98 |
| BI | Later | `src/main/java/org/oscarehr/integration/clinicaid/service/ClinicaidAPIService.java` | 159-415 |
| BI | Later | `src/main/java/org/oscarehr/ws/rest/BillingService.java` | — |
| BI | Later | `src/main/java/oscar/oscarEncounter/oscarConsultationRequest/config/pageUtil/EctConAddSpecialistAction.java` | 49-101,139-165 |
| BI | Later | `src/main/webapp/oscarEncounter/oscarConsultationRequest/config/AddSpecialist.jsp` | 93-146 |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2017-05-31.AlbertaTakNo.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2017-07-14.AlbertaEdiliveryIds.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2019-11-13.connect_care_ids.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2019-12-31.clin_ref_alberta_skills.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2020-01-02.clin_ref_alberta_facilities.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2020-01-10.clin_ref_alberta_functional_centers.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2020-03-22.add_provider_billing.sql` | — |
| BI, ID | Later | `src/main/frontend/src/admin/integration/editProviderPage/editProviderAdmin.jsp` | 516-529,632-725,902-935 |
| BI, ID | Later | `src/main/frontend/src/admin/integration/editProviderPage/editProviderAdminComponent.js` | 328-378,422-485 |
| BI, ID | Later | `src/main/java/org/oscarehr/provider/service/ProviderService.java` | — |
| BI, ID | Later | `src/main/java/org/oscarehr/ws/rest/transfer/providerManagement/ProviderEditFormTo1.java` | — |
| CL | Hold | `src/main/resources/oscar/oscarLab/ca/all/upload/message_config.xml` | — |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIHandler.java` | — |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSHandler.java` | — |
| CL, AH | Later | `src/main/java/org/oscarehr/ws/external/soap/v1/LabUploadWs.java` | 52-113 |
| ID | Hold | `src/main/resources/oscar/eform/apconfig.xml` | 259-296,731-752,1424-1432,1729-1738 |
| ID | Later | `src/main/webapp/admin/clinicAdmin.jsp` | — |
| ID | Later | `src/main/webapp/admin/provideraddarecord.jsp` | — |
| ID | Later | `src/main/webapp/admin/providerupdate.jsp` | — |
| ID | Later | `src/main/webapp/admin/providerupdateprovider.jsp` | — |
| ID | Later | `src/main/webapp/admin/sites/sitesAdminDetail.jsp` | — |
| IM | Later | `src/main/java/org/oscarehr/common/hl7/copd/mapper/DemographicMapper.java` | — |
| IM | Later | `src/main/java/org/oscarehr/common/hl7/copd/model/v24/segment/ZBA.java` | — |
| IM | Later | `src/main/java/org/oscarehr/demographicImport/service/CoPDPreProcessorService.java` | 124-146,328-382,636-650 |
| REG | Later | `src/main/java/oscar/oscarBilling/ca/on/OHIP/ExtractBean.java` | 150-202,297-310 |
| RT | Later | `src/main/java/org/oscarehr/PMmodule/dao/ProviderDao.java` | 605-620 |
| RT | Later | `src/main/java/org/oscarehr/common/dao/DemographicDao.java` | 743-820 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java` | 367-408,539-606,619-648,681-713 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/on/LabResultData.java` | 176-217 |
| RT | V2 | `src/main/java/org/oscarehr/common/dao/InboxResultsDao.java` | — |
| RT | V2 | `src/main/java/org/oscarehr/common/dao/ProviderLabRoutingDao.java` | 37-64,127-128 |
| RT | V2 | `src/main/java/org/oscarehr/common/model/ProviderLabRoutingModel.java` | 31-62 |

## Juno Spring Boot

18 Hold, 46 Later, 3 V2.

| Family | Notice | Upstream path | Lines |
| --- | --- | --- | --- |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ORM_O01ConnectCareCancelHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSMeditechHandler.java` | 41-60,79-174 |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSRuralDIHandler.java` | 43-70,89-156 |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSRuralHandler.java` | 48-81,94-150,178-260,278-386 |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationCancelHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareLabHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareProviderCommunicationsHandler.java` | 39-53,87-121 |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/Factory.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/messageTypes/MDM_T08_T02MessageHandler.java` | — |
| AH | Later | `src/main/java/oscar/oscarLab/ca/all/upload/handlers/AHSHandler.java` | 40-68 |
| BI | Hold | `src/main/frontend/src/common/directives/clinicaid/ca_field_autocomplete.js` | 15-28,120-122 |
| BI | Hold | `src/main/frontend/src/common/directives/clinicaid/ca_field_text.jsp` | 21-30 |
| BI | Later | `src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFacilityDao.java` | 39-43 |
| BI | Later | `src/main/java/org/oscarehr/billing/CA/service/EligibilityCheckService.java` | 49-98 |
| BI | Later | `src/main/java/org/oscarehr/integration/clinicaid/service/ClinicaidAPIService.java` | 159-415 |
| BI | Later | `src/main/java/org/oscarehr/ws/rest/BillingService.java` | — |
| BI | Later | `src/main/java/oscar/oscarEncounter/oscarConsultationRequest/config/pageUtil/EctConAddSpecialistAction.java` | 49-101,139-165 |
| BI | Later | `src/main/webapp/oscarEncounter/oscarConsultationRequest/config/AddSpecialist.jsp` | 93-146 |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2017-05-31.AlbertaTakNo.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2017-07-14.AlbertaEdiliveryIds.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2019-11-13.connect_care_ids.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2019-12-31.clin_ref_alberta_skills.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2020-01-02.clin_ref_alberta_facilities.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2020-01-10.clin_ref_alberta_functional_centers.sql` | — |
| BI, ID | Hold | `database/mysql/oscarhost_updates_applied/2020-03-22.add_provider_billing.sql` | — |
| BI, ID | Later | `src/main/frontend/src/admin/section/editProviderPage/editProviderAdmin.jsp` | 598-690,907-940 |
| BI, ID | Later | `src/main/frontend/src/admin/section/editProviderPage/editProviderAdminComponent.js` | 373-420,472-532 |
| BI, ID | Later | `src/main/java/org/oscarehr/provider/service/ProviderService.java` | — |
| BI, ID | Later | `src/main/java/org/oscarehr/ws/rest/transfer/providerManagement/ProviderEditFormTo1.java` | — |
| CL | Hold | `src/main/resources/oscar/oscarLab/ca/all/upload/message_config.xml` | — |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIHandler.java` | — |
| CL | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSHandler.java` | — |
| CL, AH | Later | `src/main/java/org/oscarehr/ws/external/soap/v1/LabUploadWs.java` | 52-113 |
| ID | Hold | `src/main/resources/oscar/eform/apconfig.xml` | 259-296,731-752,1424-1432,1729-1738 |
| ID | Later | `src/main/webapp/admin/clinicAdmin.jsp` | — |
| ID | Later | `src/main/webapp/admin/provideraddarecord.jsp` | — |
| ID | Later | `src/main/webapp/admin/providerupdate.jsp` | — |
| ID | Later | `src/main/webapp/admin/providerupdateprovider.jsp` | — |
| ID | Later | `src/main/webapp/admin/sites/sitesAdminDetail.jsp` | — |
| IM | Later | `src/main/java/org/oscarehr/common/hl7/copd/mapper/DemographicMapper.java` | — |
| IM | Later | `src/main/java/org/oscarehr/common/hl7/copd/model/v24/segment/ZBA.java` | — |
| IM | Later | `src/main/java/org/oscarehr/dataMigration/service/CoPDPreProcessorService.java` | 124-146,328-382,636-650 |
| NC | Hold | `src/main/frontend/src/common/util/util.js` | 34-42 |
| NC | Hold | `src/main/frontend/src/lib/auth/AuthService.ts` | 9-24 |
| NC | Hold | `src/main/frontend/src/lib/integration/netcare/converter/NetcareConfigModelConverter.ts` | — |
| NC | Hold | `src/main/frontend/src/lib/integration/netcare/model/NetcareConfig.ts` | — |
| NC | Hold | `src/main/frontend/src/lib/integration/netcare/service/NetcareService.ts` | — |
| NC | Hold | `src/main/frontend/src/record/components/netcareButton/netcareButton.jsp` | — |
| NC | Hold | `src/main/frontend/src/record/components/netcareButton/netcareButtonComponent.ts` | — |
| NC | Later | `src/main/frontend/src/admin/section/integrationModules/integrationModulesComponent.js` | 44-49 |
| NC | Later | `src/main/frontend/src/record/record.jsp` | 67-71 |
| NC | Later | `src/main/frontend/src/record/recordController.js` | 117,229-230 |
| NC | Later | `src/main/frontend/src/settings/integration/integrationSettings.jsp` | 99-104 |
| NC | Later | `src/main/java/org/oscarehr/integration/netcare/model/NetcareConfigModel.java` | — |
| NC | Later | `src/main/java/org/oscarehr/managers/ProviderManager2.java` | 684-686,1019-1020 |
| NC | Later | `src/main/java/org/oscarehr/ws/rest/integrations/netcare/NetcareWebService.java` | 38-52 |
| REG | Later | `src/main/java/oscar/oscarBilling/ca/on/OHIP/ExtractBean.java` | 150-202,297-310 |
| RT | Later | `src/main/java/org/oscarehr/provider/search/ProviderCriteriaSearch.java` | 62-105 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T08_T02ConnectCareHandler.java` | 43-50,170-281 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T11ConnectCareHandler.java` | 44-51,161-226 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java` | 391-396,421-488,560-596 |
| RT | Later | `src/main/java/oscar/oscarLab/ca/on/LabResultData.java` | 176-217 |
| RT | V2 | `src/main/java/org/oscarehr/common/dao/InboxResultsDao.java` | — |
| RT | V2 | `src/main/java/org/oscarehr/common/dao/ProviderLabRoutingDao.java` | 37-64,127-128 |
| RT | V2 | `src/main/java/org/oscarehr/common/model/ProviderLabRoutingModel.java` | 31-62 |
