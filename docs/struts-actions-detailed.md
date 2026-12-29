<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2025. Magenta Health. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; either version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program; if not, write to the Free Software
  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

  This software was written for
  Magenta Health
  Toronto, Ontario, Canada

  Modifications by CARLOS Contributors, 2026.
-->

# CARLOS EMR Struts Actions Reference

## Overview

This document provides a comprehensive reference of all Struts actions in the CARLOS EMR system. These actions serve as the primary entry points for handling HTTP requests and coordinating business logic within the web application.

**Configuration**: Actions are defined across 17 domain-specific XML files (`struts-*.xml`) included from the parent `struts.xml`. See `docs/struts-actions-summary.md` for the modular architecture and module-to-file mapping.

## Statistics

- **Total Actions:** ~476
- **Module Files:** 17 (domain-specific)
- **Primary Functional Areas:**
  - Clinical workflows (encounters, measurements, prescriptions)
  - Administrative functions (billing, demographics, reporting)
  - Document management and lab integration
  - System configuration and user management

---

## Admin Module

Administrative functions for system configuration, user management, and maintenance tasks.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| admin/Flowsheet | io.github.carlos_emr.carlos.flowsheet.FlowsheetController | Manages flowsheet templates and configurations |
| admin/ForwardingRules | io.github.carlos_emr.carlos.oscarLab.pageUtil.ForwardingRulesController | Configures lab result forwarding rules |
| admin/GroupPreference | io.github.carlos_emr.carlos.commn.web.GroupPreferenceController | Manages user group preferences and settings |
| admin/GstControl | io.github.carlos_emr.carlos.billings.ca.on.web.GstControlController | Controls GST/HST billing settings for Ontario |
| admin/ManageBillingReferral | io.github.carlos_emr.carlos.commn.web.BillingreferralEditController | Manages billing referral configurations |
| admin/ManageClinic | io.github.carlos_emr.carlos.commn.web.ClinicManageController | Administers clinic information and settings |
| admin/manageCSSStyles | io.github.carlos_emr.carlos.billings.ca.on.web.ManageCssController | Manages custom CSS styles for billing forms |
| admin/ManageEmails | io.github.carlos_emr.carlos.email.admin.ManageEmailsController | Configures email server settings and templates |
| admin/ManageFaxes | io.github.carlos_emr.carlos.fax.admin.ManageFaxesController | Manages fax server configurations |
| admin/ManageFax | io.github.carlos_emr.carlos.fax.admin.ConfigureFaxController | Configures individual fax settings |
| admin/ManageSites | io.github.carlos_emr.carlos.commn.web.SitesManageController | Manages multi-site configurations |
| admin/MergeRecords | io.github.carlos_emr.carlos.demographic.pageUtil.DemographicMergeRecordController | Merges duplicate demographic records |
| admin/oscarStatus | io.github.carlos_emr.carlos.util.OscarStatus2Action | Displays system status and health information |
| admin/uploadEntryText | io.github.carlos_emr.carlos.login.UploadLoginTextController | Uploads custom login page text |

## Appointment Module

Appointment scheduling and management functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| appointment/appointmentTypeAction | io.github.carlos_emr.carlos.appt.web.AppointmentTypeController | Manages appointment types and durations |
| appointment/apptStatusSetting | io.github.carlos_emr.carlos.appt.status.web.AppointmentStatusController | Configures appointment status settings |
| appointment/printAppointmentReceiptAction | io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceiptController | Generates printable appointment receipts |

## Archive Module

Document and record archiving functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| ArchiveView | io.github.carlos_emr.carlos.casemgmt.web.ArchiveViewController | Views archived case management records |

## Attach Module

Document attachment functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| attachDocs | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationAttachDocs2Action | Attaches documents to consultation requests |

## Billing Module

Comprehensive billing management for various Canadian provinces.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| billing/CA/BC/AddReferralDoc | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.AddReferralDocController | Adds referral documents for BC billing |
| billing/CA/BC/associateCodesAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.AssociateCodesController | Associates billing codes with services in BC |
| billing/CA/BC/billingAddCode | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingAddCodeController | Adds new billing codes for BC |
| billing/CA/BC/billingEditCode | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingEditCodeController | Edits existing BC billing codes |
| billing/CA/BC/billingTeleplanCorrectionWCB | io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionWcbController | Processes WCB Teleplan billing corrections |
| billing/CA/BC/billingView | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingViewController | Views BC billing records |
| billing/CA/BC/CreateBilling | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingCreateBillingController | Creates new billing records for BC |
| billing/CA/BC/createBillingReportAction | io.github.carlos_emr.carlos.billings.ca.bc.MSP.CreateBillingReportController | Generates BC MSP billing reports |
| billing/CA/BC/deleteServiceCodeAssoc | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DeleteServiceCodeAssocController | Deletes service code associations |
| billing/CA/BC/editServiceCodeAssocAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.EditServiceCodeAssocController | Edits service code associations |
| billing/CA/BC/formwcb | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WcbFormController | Processes WCB forms for BC |
| billing/CA/BC/GenerateTeleplanFile | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFileController | Generates Teleplan submission files |
| billing/CA/BC/ManageTeleplan | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ManageTeleplanController | Manages Teleplan billing configurations |
| billing/CA/BC/ProcessRemittance | io.github.carlos_emr.carlos.billings.ca.bc.MSP.GenTaController | Processes MSP remittance files |
| billing/CA/BC/receivePaymentAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ReceivePaymentController | Records payment receipts |
| billing/CA/BC/reprocessBill | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingReProcessBillController | GET opens Bill Status, or a bill's adjust page with `billingmaster_no`; POST saves an adjusted bill (`billingmasterNo`) or a Bill Status mass edit (`billCheck`) |
| billing/CA/BC/saveAssocAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SaveAssocController | Saves code associations |
| billing/CA/BC/SaveBilling | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSaveBillingController | Saves billing records |
| billing/CA/BC/saveBillingPreferencesAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SaveBillingPreferencesController | Saves billing preferences |
| billing/CA/BC/showServiceCodeAssocs | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ShowServiceCodeAssocsController | Displays service code associations |
| billing/CA/BC/SimulateTeleplanFile | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SimulateTeleplanFileController | Simulates Teleplan file generation |
| billing/CA/BC/supServiceCodeAssocAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SupServiceCodeAssocController | Manages superior service code associations |
| billing/CA/BC/UpdateBilling | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingUpdateBillingController | Updates existing billing records |
| billing/CA/BC/viewBillingPreferencesAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingPreferencesController | Views billing preferences |
| billing/CA/BC/viewformwcb | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewWCBController | Views WCB forms |
| billing/CA/BC/viewReceivePaymentAction | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewReceivePaymentController | Views payment records |
| billing/CA/ON/ApplyPractitionerPremium | io.github.carlos_emr.carlos.commn.web.ApplyPractitionerPremiumController | Applies practitioner premiums for Ontario |
| billing/CA/ON/BatchBill | io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillController | Processes batch billing for Ontario |
| billing/CA/ON/benefitScheduleChange | io.github.carlos_emr.carlos.billings.ca.on.web.ScheduleOfBenefitsUpdateController | Updates OHIP benefit schedules |
| billing/CA/ON/benefitScheduleUpload | io.github.carlos_emr.carlos.billings.ca.on.web.ScheduleOfBenefitsUploadController | Uploads OHIP benefit schedules |
| billing/CA/ON/billingON3rdPayments | io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPaymentsController | Manages third-party payments for Ontario |
| billing/CA/ON/BillingONCorrection | io.github.carlos_emr.carlos.billings.ca.on.web.BillingCorrectionController | Handles billing corrections for Ontario |
| billing/CA/ON/DbManageBillingformAdd | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormAddController | Adds Ontario billing-form codes |
| billing/CA/ON/DbManageBillingformBilltype | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormBillTypeSaveController | Saves Ontario billing-form bill-type associations |
| billing/CA/ON/DbManageBillingformDelete | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormDeleteController | Deletes Ontario billing-form codes |
| billing/CA/ON/DbManageBillingformDx | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormDiagController | Saves Ontario billing-form diagnostic codes |
| billing/CA/ON/DbManageBillingformPremium | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormPremiumController | Saves Ontario billing-form premium codes |
| billing/CA/ON/DbManageBillingformPremiumDelete | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormPremiumDeleteController | Deletes Ontario billing-form premium codes |
| billing/CA/ON/DbManageBillingformService | io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormServiceController | Saves Ontario billing-form service codes |
| billing/ca/on/DisplayInvoiceLogo | io.github.carlos_emr.carlos.billing.CA.ON.util.DisplayInvoiceLogoController | Displays invoice logos for Ontario; legacy namespace holdout pending cross-province move |
| billing/CA/ON/endYearStatement | io.github.carlos_emr.carlos.billings.ca.on.web.PatientEndYearStatementController | Generates end-of-year patient statements |
| billing/CA/ON/endYearStatement/demosearch | io.github.carlos_emr.carlos.billings.ca.on.web.DemoSearchEndYearStatementController | Searches demographics for end-of-year statements |
| billing/CA/ON/endYearStatement/pdf | io.github.carlos_emr.carlos.billings.ca.on.web.PrintEndYearStatementPdfController | Prints end-of-year statement PDFs |
| billing/CA/ON/endYearStatement/search | io.github.carlos_emr.carlos.billings.ca.on.web.SearchEndYearStatementController | Searches end-of-year patient statements |
| billing/CA/ON/managePaymentType | io.github.carlos_emr.carlos.billings.ca.on.web.PaymentTypeController | Manages payment types for Ontario |
| billing/CA/ON/moveMOHFiles | io.github.carlos_emr.carlos.billings.ca.on.web.MoveMohFiles2Action | Moves, unzips, and archives MOH billing files; legacy archive-only handling is folded into this route |
| billing/CA/ON/ViewBenefitScheduleUpload | io.github.carlos_emr.carlos.billings.ca.on.web.ViewBenefitScheduleUploadController | Displays the OHIP benefit-schedule upload form |
| billing/CA/ON/ViewBillingOB2 | io.github.carlos_emr.carlos.billings.ca.on.web.BillingOB2ViewController | Displays the Ontario obstetrics billing view |
| billing/CA/ON/ViewBillingONReview | io.github.carlos_emr.carlos.billings.ca.on.web.ViewBillingOnReviewController | Reviews Ontario billing submissions |
| BillingInvoice | io.github.carlos_emr.carlos.commn.web.BillingInvoiceController | Legacy invoice print dispatcher. Requires POST. |
| BillingInvoicePrint | io.github.carlos_emr.carlos.commn.web.BillingInvoicePrintController | Prints one invoice by POST. GET and HEAD return 405. |
| BillingInvoiceListPrint | io.github.carlos_emr.carlos.commn.web.BillingInvoiceListPrintController | Prints up to 100 selected invoices by POST. A larger list returns 400. GET and HEAD return 405. |
| billing | io.github.carlos_emr.carlos.billings.ca.pageUtil.BillingController | Cross-province billing entry router (BC → billing/CA/BC/billingSetup; ON → billing/CA/ON/billingView) |
| billing/CA/BC/billingSetup | io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBCSetupController | BC-only billing entry setup (BillingSessionBean + BillingGuidelines DS) |

## Case Management Module

Clinical case management and documentation.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| CaseManagementEntry | io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntryController | Creates new case management entries |
| CaseManagementView | io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController | Views case management records |
| casemgmt/ExtPrintRegistry | io.github.carlos_emr.carlos.casemgmt.web.ExtPrintRegistryController | Manages external print registry |
| casemgmt/NotePermissions | io.github.carlos_emr.carlos.casemgmt.web.NotePermissions2Action | Configures note access permissions |
| casemgmt/RegisterCppCode | io.github.carlos_emr.carlos.casemgmt.web.RegisterCppCode2Action | Registers CPP diagnostic codes |

## Client Module

Client and patient image management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| ClientImage | io.github.carlos_emr.carlos.casemgmt.web.ClientImageController | Manages client/patient images |

## Clinical Connect Module

Clinical Connect EHR integration has been removed and this module is deprecated; no Struts actions are currently available.

## Code Search Module

Medical code search functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| CodeSearch | io.github.carlos_emr.carlos.commn.web.CodeSearchServiceController | Searches medical diagnostic codes |

## Immunization Configuration Module

Immunization setup and configuration.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| CreateImmunizationSetConfig | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetConfigController | Creates immunization set configurations |
| CreateInitImmunization | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctCreateImmunizationSetInit2Action | Initializes immunization configurations |
| DeleteImmunizationSets | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmDeleteImmunizationSet2Action | Deletes immunization sets |
| ImmunizationSetDisplay | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmImmunizationSetDisplayController | Displays immunization set configurations |

## Default Module

Default encounter configurations.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| DefaultEncounterIssue | org.caisi.core.web.DefaultEncounterIssue2Action | Sets default encounter issues |

## Demographics Module

Patient demographic management and related functions.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| demographic/AddRelation | io.github.carlos_emr.carlos.demographic.pageUtil.AddDemographicRelationshipController | Adds patient relationships |
| demographic/Contact | io.github.carlos_emr.carlos.commn.web.ContactController | Manages patient contact information |
| demographic/DeleteRelation | io.github.carlos_emr.carlos.demographic.pageUtil.DeleteDemographicRelationshipController | Deletes patient relationships |
| demographic/DemographicExport | io.github.carlos_emr.carlos.demographic.pageUtil.DemographicExportController | Exports demographic data |
| demographic/eRourkeExport | io.github.carlos_emr.carlos.demographic.pageUtil.RourkeExportController | Exports Rourke assessment data |
| DemographicExtService | io.github.carlos_emr.carlos.commn.web.DemographicExtServiceController | Provides external demographic services |
| demographic/printClientLabLabelAction | io.github.carlos_emr.carlos.demographic.PrintClientLabLabelController | Prints client lab labels |
| demographic/printDemoAddressLabelAction | io.github.carlos_emr.carlos.demographic.PrintDemoAddressLabelController | Prints patient address labels |
| demographic/printDemoChartLabelAction | io.github.carlos_emr.carlos.demographic.PrintDemoChartLabelController | Prints patient chart labels |
| demographic/printDemoLabelAction | io.github.carlos_emr.carlos.demographic.PrintDemoLabelController | Prints general patient labels |
| demographic/SearchDemographic | io.github.carlos_emr.carlos.commn.web.SearchDemographicAutoCompleteController | Provides demographic search autocomplete |
| demographicSupport | io.github.carlos_emr.carlos.commn.web.DemographicController | General demographic support functions |
| demographic/ValidateSwipeCard | io.github.carlos_emr.carlos.integration.mchcv.ValidateSwipeCardController | Validates health card swipe data |

## DHIR Module

Digital Health Immunization Repository integration.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| dhir/submit | io.github.carlos_emr.carlos.integration.dhir.SubmitImmunizationController | Submits immunizations to DHIR |

## Document Management Module

Document management and processing functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| DocumentDescriptionTemplate | io.github.carlos_emr.carlos.www.provider.DocumentDescriptionTemplateController | Manages document description templates |
| documentManager/addDocumentType | io.github.carlos_emr.carlos.documentManager.actions.AddDocumentType2Action | Adds new document types |
| documentManager/addEditDocument | io.github.carlos_emr.carlos.documentManager.actions.AddEditDocumentController | Adds or edits documents |
| documentManager/addEditHtml | io.github.carlos_emr.carlos.documentManager.actions.AddEditHtmlController | Adds or edits HTML documents |
| documentManager/addLink | io.github.carlos_emr.carlos.documentManager.actions.AddEditHtmlController | Adds document links |
| documentManager/changeDocStatus | io.github.carlos_emr.carlos.documentManager.actions.ChangeDocStatus2Action | Changes document status |
| documentManager/combinePDFs | io.github.carlos_emr.carlos.documentManager.actions.CombinePDFController | Combines multiple PDF documents |
| documentManager/documentUpload | io.github.carlos_emr.carlos.documentManager.actions.DocumentUpload2Action | Uploads documents to the system |
| documentManager/inboxManage | io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManageController | Manages document inbox |
| documentManager/ManageDocument | io.github.carlos_emr.carlos.documentManager.actions.ManageDocumentController | General document management |
| documentManager/SplitDocument | io.github.carlos_emr.carlos.documentManager.actions.SplitDocument2Action | Splits documents into parts |

## DX Code Search Module

Diagnostic code search functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| dxCodeSearchJSON | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxCodeSearchJsonController | Provides JSON-based diagnostic code search |

## E-Consult Module

Electronic consultation functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| econsult | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController | Manages electronic consultations |
| econsultSSOLogin | io.github.carlos_emr.carlos.login.SSOLogin2Action | Provides SSO login for e-consults |

## Edit Provider Module

Provider information editing functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| EditAddress | io.github.carlos_emr.carlos.providers.pageUtil.ProEditAddressController | Edits provider addresses |
| EditFaxNum | io.github.carlos_emr.carlos.providers.pageUtil.ProEditFaxNumController | Edits provider fax numbers |
| EditPhoneNum | io.github.carlos_emr.carlos.providers.pageUtil.ProEditPhoneNumController | Edits provider phone numbers |
| EditPrinter | io.github.carlos_emr.carlos.providers.pageUtil.ProEditPrinterController | Edits provider printer settings |

## EForm Module

Electronic forms management and processing.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| eform/addEForm | io.github.carlos_emr.carlos.eform.actions.AddEFormController | Adds new electronic forms |
| eform/addGroup | io.github.carlos_emr.carlos.eform.actions.AddGroupController | Adds form groups |
| eform/addToGroup | io.github.carlos_emr.carlos.eform.actions.AddToGroupController | Adds forms to groups |
| eform/attachDoc | io.github.carlos_emr.carlos.eform.EFormAttachDocsController | Attaches documents to forms |
| eform/delEForm | io.github.carlos_emr.carlos.eform.actions.DelEFormController | Deletes electronic forms |
| eform/deleteImage | io.github.carlos_emr.carlos.eform.actions.DelImageController | Deletes images from forms |
| eform/displayImage | io.github.carlos_emr.carlos.eform.actions.DisplayImageController | Displays form images |
| eform/editForm | io.github.carlos_emr.carlos.eform.actions.HtmlEditController | Edits HTML forms |
| eform/efmOpenEformByName | io.github.carlos_emr.carlos.eform.actions.OpenEFormByNameController | Opens forms by name |
| eform/efmPrintPDF | io.github.carlos_emr.carlos.eform.actions.PrintPDFController | Prints forms as PDF |
| eform/eFormAttachmentForm | io.github.carlos_emr.carlos.eform.upload.UploadEFormAttachmentController | Uploads form attachments |
| eform/FetchUpdatedData | io.github.carlos_emr.carlos.eform.actions.FetchUpdatedData2Action | Fetches updated form data |
| eform/imageUpload | io.github.carlos_emr.carlos.eform.upload.ImageUploadController | Uploads images to forms |
| eform/logEformError | io.github.carlos_emr.carlos.eform.EformLogErrorController | Logs form errors |
| eform/manageEForm | io.github.carlos_emr.carlos.eform.actions.ManageEFormController | Manages electronic forms |
| eform/removeEForm | io.github.carlos_emr.carlos.eform.actions.RemEFormController | Removes forms |
| eform/restoreEForm | io.github.carlos_emr.carlos.eform.actions.RestoreEFormController | Restores deleted forms |
| eform/searchLetterAddressee | io.github.carlos_emr.carlos.eform.actions.LetterAddresseeSearchController | Finds consultants for the addressee box of a Rich Text Letter |
| eforms/delGroup | io.github.carlos_emr.carlos.eform.actions.DeleteGroupController | Deletes form groups |
| eforms/removeFromGroup | io.github.carlos_emr.carlos.eform.actions.RemoveFromGroupController | Removes forms from groups |
| eform/unRemoveEForm | io.github.carlos_emr.carlos.eform.actions.UnRemEFormController | Un-removes forms |
| eform/uploadHtml | io.github.carlos_emr.carlos.eform.upload.HtmlUploadController | Uploads HTML forms |

## Email Module

Email management and communication.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| email/emailComposeAction | io.github.carlos_emr.carlos.email.action.EmailComposeController | Composes new emails |
| email/emailSendAction | io.github.carlos_emr.carlos.email.action.EmailSendController | Sends composed emails |

## Signature Module

Provider signature management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| EnterSignature | io.github.carlos_emr.carlos.providers.pageUtil.ProEditSignatureController | Enters or edits provider signatures |

## Episode Module

Clinical episode management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| Episode | io.github.carlos_emr.carlos.commn.web.EpisodeController | Manages clinical episodes |

## Facility Module

Facility management and messaging.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| FacilityManager | io.github.carlos_emr.carlos.facility.FacilityManager2Action | Manages facility information |
| FacilityMessage | org.caisi.core.web.FacilityMessage2Action | Handles facility messaging |

## Fax Module

Fax functionality and management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| fax/faxAction | io.github.carlos_emr.carlos.fax.action.FaxController | Manages fax operations |

## Form Module

Clinical forms and data import functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| form/AddRHWorkFlow | io.github.carlos_emr.carlos.form.pageUtil.FrmFormAddRHWorkFlowController | Adds reproductive health workflows |
| form/BCAR2020 | io.github.carlos_emr.carlos.form.FrmBCAR2020Controller | Processes BC AR 2020 forms |
| formBPMH | io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web.BpmhFormRetrieveController | Retrieves Best Possible Medication History forms |
| form/formname | io.github.carlos_emr.carlos.form.FrmController | Generic form processor |
| form/forwardshortcutname | io.github.carlos_emr.carlos.form.pageUtil.FormForwardController | Forwards form shortcuts |
| form/importLogDownload | legacyCdsImportLogController | Expires retired temporary import-log links |
| form/importUpload | viewCdsImportController | Opens the durable CDS import workflow |
| form/RHPrevention | io.github.carlos_emr.carlos.form.pageUtil.FrmFormRHPreventionController | Manages reproductive health prevention forms |
| form/select | io.github.carlos_emr.carlos.form.pageUtil.FrmSelectController | Selects forms |
| form/SetupForm | io.github.carlos_emr.carlos.form.pageUtil.FrmSetupFormController | Sets up new forms |
| form/setupSelect | io.github.carlos_emr.carlos.form.pageUtil.FrmSetupSelectController | Sets up form selection |
| form/SubmitForm | io.github.carlos_emr.carlos.form.pageUtil.FrmFormController | Submits completed forms |
| form/xmlUpload | io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController | Uploads XML form data |

## Professional Specialist Module

Professional specialist registry.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| getProfessionalSpecialist | io.github.carlos_emr.carlos.contactRegistry.ProfessionalSpecialistController | Retrieves professional specialist information |

## Home Module

System home page functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| Home | io.github.carlos_emr.carlos.web.PMmodule.Home2Action | Displays system home page |

## Hospital Report Manager Module

Hospital report management and integration.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| hospitalReportManager/Display | io.github.carlos_emr.carlos.hospitalReportManager.HRMDisplayReport2Action | Displays hospital reports |
| hospitalReportManager/ViewFetchReports | io.github.carlos_emr.carlos.integration.hrm.web.ViewFetchHrmReportsController | Page on which a user with `_hrm` read fetches hospital reports at once and sees how that ended (Ontario) |
| hospitalReportManager/FetchReports | io.github.carlos_emr.carlos.integration.hrm.web.FetchHrmReportsController | Fetches hospital reports (POST-only; five minutes between two fetches by hand), then redirects to `ViewFetchReports` |
| hospitalReportManager/HRMDownloadFile | io.github.carlos_emr.carlos.hospitalReportManager.HRMDownloadFile2Action | Downloads HRM files |
| hospitalReportManager/hrmKeyUploader | io.github.carlos_emr.carlos.hospitalReportManager.HRMUploadKey2Action | Uploads HRM encryption keys |
| hospitalReportManager/hrm | io.github.carlos_emr.carlos.hospitalReportManager.v2018.HRM2Action | Main HRM interface |
| hospitalReportManager/HRMPreferences | io.github.carlos_emr.carlos.hospitalReportManager.HRMPreferences2Action | Manages HRM preferences |
| hospitalReportManager/Mapping | io.github.carlos_emr.carlos.hospitalReportManager.HRMMapping2Action | Maps HRM data fields |
| hospitalReportManager/Modify | io.github.carlos_emr.carlos.hospitalReportManager.HRMModifyDocument2Action | Modifies HRM documents (POST-only; replies `application/json` and returns `NONE`) |
| hospitalReportManager/PrintHRMReport | io.github.carlos_emr.carlos.hospitalReportManager.PrintHRMReportController | Prints HRM reports |
| hospitalReportManager/UploadLab | io.github.carlos_emr.carlos.hospitalReportManager.HRMUploadLab2Action | Uploads lab results to HRM |

## Indivica Module

Health card search functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| indivica/HCSearch | io.github.carlos_emr.carlos.commn.web.HealthCardSearch2Action | Searches health card database |

## Infirm Module

Infirmary management functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| infirm | org.caisi.core.web.Infirm2Action | Manages infirmary operations |

## Integrator Module

System integration functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| integrator/IntegratorPush | io.github.carlos_emr.carlos.commn.web.IntegratorPush2Action | Pushes data to external integrators |

## Issue Admin Module

Issue administration functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| issueAdmin | org.caisi.core.web.IssueAdminController | Administers clinical issues |

## Lab Module

Laboratory result management and integration.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| lab/CA/ALL/createLabLabel | io.github.carlos_emr.carlos.lab.ca.all.web.CreateHl7LabLabelController | Sets the label of an HL7 result, or takes it off with `removeLabel=true` |
| lab/CA/ALL/Forward | io.github.carlos_emr.carlos.mds.pageUtil.ReportReassignController | Forwards lab reports to providers |
| lab/CA/ALL/insideLabUpload | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController | Uploads inside lab results |
| lab/CA/ALL/oruR01Upload | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.OruR01Upload2Action | Uploads ORU R01 lab messages |
| lab/CA/ALL/PrintOLISLab | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.PrintOLISLab2Action | Prints individual OLIS lab results |
| lab/CA/ALL/PrintOLIS | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.PrintOLISLabs2Action | Prints multiple OLIS lab results |
| lab/CA/ALL/PrintPDF | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.PrintLabsController | Prints lab results as PDF |
| lab/CA/ALL/UnlinkDemographic | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.UnlinkDemographicController | Unlinks demographics from lab results |
| lab/CA/BC/Forward | io.github.carlos_emr.carlos.mds.pageUtil.ReportReassignController | Forwards BC lab reports |
| lab/CA/ON/Forward | io.github.carlos_emr.carlos.mds.pageUtil.ReportReassignController | Forwards Ontario lab reports |
| lab/CMLlabUpload | io.github.carlos_emr.carlos.lab.ca.on.CML.Upload.LabUploadController | Uploads CML lab results |
| lab/DownloadEmbeddedDocumentFromLab | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.DownloadEmbeddedDocumentFromLabController | Downloads embedded lab documents |
| lab/labUpload | io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUploadController | Uploads PathNet lab results |
| lab/newLabUpload | io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabUploadController | Uploads new lab results |

## Login Module

User authentication and session management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| login | io.github.carlos_emr.carlos.login.Login2Action | Processes user login |
| login/recordLogin | io.github.carlos_emr.carlos.login.LoginAgreement2Action | Records login agreements |
| logout | io.github.carlos_emr.carlos.login.LogoutController | Processes user logout |

## Lookup Module

System lookup table management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| lookupListManagerAction | io.github.carlos_emr.carlos.admin.lookUpLists.LookupListManagerController | Manages lookup list configurations |
| Lookup/LookupCodeEdit | io.github.carlos_emr.carlos.www.lookup.LookupCodeEdit2Action | Edits lookup codes |
| Lookup/LookupCodeList | io.github.carlos_emr.carlos.www.lookup.LookupCodeList2Action | Lists lookup codes |
| Lookup/LookupList | io.github.carlos_emr.carlos.www.lookup.LookupList2Action | Manages lookup lists |
| Lookup/LookupTableList | io.github.carlos_emr.carlos.www.lookup.LookupTableList2Action | Lists lookup tables |

## MCEDT Module

Ministry Claims Electronic Data Transfer integration.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| mcedt/addUpload | io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController | Adds MCEDT uploads |
| mcedt/autoUpload | io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController | Performs automatic MCEDT uploads |
| mcedt/download | io.github.carlos_emr.carlos.integration.mcedt.mailbox.DownloadController | Downloads MCEDT files |
| mcedt/info | io.github.carlos_emr.carlos.integration.mcedt.InfoController | Displays MCEDT information |
| mcedt/kaiautodl | io.github.carlos_emr.carlos.integration.mcedt.mailbox.DownloadController | Kai automatic downloads |
| mcedt/kaichpass | io.github.carlos_emr.carlos.integration.mcedt.mailbox.UserController | Changes Kai passwords |
| mcedt/kaimcedt | io.github.carlos_emr.carlos.integration.mcedt.mailbox.ResourceController | Manages Kai MCEDT resources |
| mcedt/mcedt | io.github.carlos_emr.carlos.integration.mcedt.ResourceController | Main MCEDT interface |
| mcedt/openAutoUpload | io.github.carlos_emr.carlos.integration.mcedt.mailbox.ResourceController | Opens automatic upload interface |
| mcedt/resourceInfo | io.github.carlos_emr.carlos.integration.mcedt.mailbox.InfoController | Displays MCEDT resource information |
| mcedt/reSubmit | io.github.carlos_emr.carlos.integration.mcedt.mailbox.ReSubmitController | Resubmits MCEDT data |
| mcedt/update | io.github.carlos_emr.carlos.integration.mcedt.UpdateController | Updates MCEDT configurations |
| mcedt/upload | io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController | Uploads MCEDT files |
| mcedt/uploads | io.github.carlos_emr.carlos.integration.mcedt.UploadController | Manages MCEDT uploads |

## Measurement Module

Clinical measurement data management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| MeasurementHL7Uploader | io.github.carlos_emr.carlos.encounter.oscarMeasurements.hl7.MeasurementHL7Uploader2Action | Uploads measurements via HL7 |

## Notification Module

Provider notification system.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| notification/create | io.github.carlos_emr.carlos.commn.web.ProviderNotificationController | Creates provider notifications |

## OLIS Module

Ontario Laboratory Information System integration.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| olis/AddToInbox | io.github.carlos_emr.carlos.olis.OLISAddToInbox2Action | Adds OLIS results to inbox |
| olis/Preferences | io.github.carlos_emr.carlos.olis.OLISPreferences2Action | Manages OLIS preferences |
| olis/Results | io.github.carlos_emr.carlos.olis.OLISResults2Action | Retrieves OLIS lab results |
| olis/Search | io.github.carlos_emr.carlos.olis.OLISSearch2Action | Searches OLIS database |
| olis/UploadSimulationData | io.github.carlos_emr.carlos.olis.OLISUploadSimulationData2Action | Uploads OLIS simulation data |

## Oscar Billing Module

OSCAR billing system functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarBilling/DocumentErrorReportUpload | io.github.carlos_emr.carlos.billings.ca.on.web.BillingDocumentErrorReportUploadController | Uploads billing error reports |

## Oscar Chart Module

Chart printing functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| OscarChartPrint | io.github.carlos_emr.carlos.casemgmt.web.EChartPrintController | Prints patient charts |

## Oscar Consultation Module

Consultation request management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarConsultationRequest/consultationClinicalData | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationClinicalDataController | Manages consultation clinical data |

## Oscar Encounter Module

Clinical encounter management and workflow.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| encounter/AddDepartment | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddDepartmentController | Adds consultation departments |
| encounter/AddInstitution | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddInstitutionController | Adds consultation institutions |
| encounter/AddService | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddServiceController | Adds consultation services |
| encounter/AddSpecialist | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddSpecialistController | Adds specialists |
| encounter/decisionSupport/guidelineAction | io.github.carlos_emr.carlos.decisionSupport.web.DSGuidelineController | Processes decision support guidelines |
| encounter/DelService | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDeleteServicesController | Deletes consultation services |
| encounter/displayAllergy | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayAllergyController | Displays patient allergies in encounter |
| encounter/displayAppointmentHistory | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayAppointmentHistory2Action | Displays appointment history |
| encounter/displayBilling | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayBilling2Action | Displays billing information |
| encounter/displayConReport | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayConReport2Action | Displays consultation reports |
| encounter/displayConsultation | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayConsultController | Displays consultations |
| encounter/displayContacts | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContactsController | Displays patient contacts |
| encounter/displayFamilyDoctor | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayFamilyDoctorController | eChart Family Doctor panel (provider eChart preference) |
| encounter/displayReferringDoctor | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayReferringDoctorController | eChart Referring Doctor panel (provider eChart preference) |
| encounter/displayDecisionSupportAlerts | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDecisionSupportAlertsController | Displays decision support alerts |
| encounter/displayDiagrams | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDiagram2Action | Displays clinical diagrams |
| encounter/displayDisease | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDxController | Displays diagnoses |
| encounter/displayDocuments | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDocsController | Displays encounter documents |
| encounter/displayEconsultation | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsultController | Displays the imported eConsult reports, with links that open eConsult when its launch is configured; an empty answer when there is neither |
| encounter/displayEForms | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEFormController | Displays electronic forms |
| encounter/displayEHR | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEHR2Action | Displays electronic health records |
| encounter/displayEpisodes | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEpisodeController | Displays clinical episodes |
| encounter/displayExaminationHistory | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayExaminationHistory2Action | Displays examination history |
| encounter/displayForms | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayFormController | Displays clinical forms |
| encounter/displayHRM | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRMController | Displays hospital reports |
| encounter/displayIssues | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayIssuesController | Displays patient issues |
| encounter/displayLabs | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayLabController | Displays lab results |
| encounter/displayMacro | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMacro2Action | Displays text macros |
| encounter/displayMeasurements | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMeasurementsController | Displays clinical measurements |
| encounter/displayMessages | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsgController | Displays messages |
| encounter/displayOcularProcedure | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayOcularProcedure2Action | Displays ocular procedures |
| encounter/displayPhotos | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPhotos2Action | Displays patient photos |
| encounter/displayPregnancies | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancyController | Displays pregnancy information |
| encounter/displayPrevention | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPreventionController | Displays prevention records |
| encounter/displayResolvedIssues | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayResolvedIssuesController | Displays resolved issues |
| encounter/displayRx | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayRxController | Displays prescriptions |
| encounter/displaySpecsHistory | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplaySpecsHistory2Action | Displays prescription history |
| encounter/displayTickler | io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayTicklerController | Displays ticklers |
| encounter/EditDepartments | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditDepartmentsController | Edits consultation departments |
| encounter/EditInstitutions | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditInstitutionsController | Edits consultation institutions |
| encounter/EditSpecialists | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditSpecialistsController | Edits specialists |
| encounter/EnableConRequestResponse | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEnableReqRespController | Enables consultation request responses |
| encounter/eRefer | io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.ERefer2Action | Processes electronic referrals |
| encounter/FormUpdate | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.FormUpdate2Action | Updates measurement forms |
| encounter/GraphMeasurements | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementGraphController | Graphs clinical measurements |
| encounter/immunization/config/CreateImmunizationSetConfig | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetConfigController | Creates immunization configurations |
| encounter/immunization/config/CreateInitImmunization | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetInitController | Initializes immunization sets |
| encounter/immunization/config/deleteImmunizationSet | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmInitConfigDeleteImmuSetController | Deletes immunization sets |
| encounter/immunization/config/DeleteImmunizationSets | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmDeleteImmunizationSet2Action | Deletes multiple immunization sets |
| encounter/immunization/config/ImmunizationSetDisplay | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmImmunizationSetDisplayController | Displays immunization sets |
| encounter/immunization/config/initConfig | io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmInitConfigController | Initializes immunization config |
| encounter/immunization/deleteSchedule | io.github.carlos_emr.carlos.encounter.immunization.pageUtil.EctImmDeleteImmScheduleController | Deletes immunization schedules |
| encounter/immunization/initSchedule | io.github.carlos_emr.carlos.encounter.immunization.pageUtil.EctImmInitScheduleController | Initializes immunization schedules |
| encounter/immunization/loadConfig | io.github.carlos_emr.carlos.encounter.immunization.pageUtil.EctImmLoadConfigController | Loads immunization configurations |
| encounter/immunization/loadSchedule | io.github.carlos_emr.carlos.encounter.immunization.pageUtil.EctImmLoadScheduleController | Loads immunization schedules |
| encounter/immunization/saveConfig | io.github.carlos_emr.carlos.encounter.immunization.pageUtil.EctImmSaveConfigController | Saves immunization configurations |
| encounter/immunization/saveSchedule | io.github.carlos_emr.carlos.encounter.immunization.pageUtil.EctImmSaveScheduleController | Saves immunization schedules |
| encounter/IncomingConsultation | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctIncomingConsultationController | Processes incoming consultations |
| encounter/IncomingEncounter | io.github.carlos_emr.carlos.encounter.pageUtil.EctIncomingEncounterController | Processes incoming encounters |
| encounter/InsertTemplate | io.github.carlos_emr.carlos.encounter.pageUtil.EctInsertTemplateController | Inserts encounter templates |
| encounter/MeasurementData | io.github.carlos_emr.carlos.measurements.web.MeasurementDataController | Manages measurement data |
| encounter/Measurements2 | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementsController | Manages encounter measurements |
| encounter/Measurements | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementsController | Manages clinical measurements |
| encounter/oscarConsultation/printAttached | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPrintDocs2Action | Prints attached consultation documents |
| encounter/oscarConsultationRequest/ConsultationFormFax | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormFax2Action | Faxes consultation forms |
| encounter/oscarConsultationRequest/printPdf2 | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestPrintAction22Action | Prints consultation PDFs |
| encounter/oscarMeasurements/AddMeasurementGroup | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementGroupController | Adds measurement groups |
| encounter/oscarMeasurements/AddMeasurementMap | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementMapController | Adds measurement mappings |
| encounter/oscarMeasurements/AddMeasurementStyleSheet | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheetController | Adds measurement stylesheets |
| encounter/oscarMeasurements/AddMeasurementType | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementTypeController | Adds measurement types |
| encounter/oscarMeasurements/AddMeasuringInstruction | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasuringInstructionController | Adds measuring instructions |
| encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomAction | io.github.carlos_emr.carlos.commn.web.FlowSheetCustomController | Manages custom flowsheets |
| encounter/oscarMeasurements/DefineNewMeasurementGroup | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDefineNewMeasurementGroupController | Defines new measurement groups |
| encounter/oscarMeasurements/DeleteData2 | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteDataController | Deletes measurement data |
| encounter/oscarMeasurements/DeleteData | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteDataController | Deletes measurement data |
| encounter/oscarMeasurements/DeleteMeasurementStyleSheet | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteMeasurementStyleSheetController | Deletes measurement stylesheets |
| encounter/oscarMeasurements/DeleteMeasurementTypes | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteMeasurementTypesController | Deletes measurement types |
| encounter/oscarMeasurements/EditMeasurementGroup | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctEditMeasurementGroupController | Edits measurement groups |
| encounter/oscarMeasurements/EditMeasurementStyle | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctEditMeasurementStyleController | Edits measurement styles |
| encounter/oscarMeasurements/FlowSheetDrugAction | io.github.carlos_emr.carlos.commn.web.FlowSheetDrugController | Manages flowsheet drug information |
| encounter/oscarMeasurements/NewMeasurementMap | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementMapController | Creates new measurement maps |
| encounter/oscarMeasurements/RemapMeasurementMap | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctRemoveMeasurementMapController | Remaps measurement mappings |
| encounter/oscarMeasurements/RemoveMeasurementMap | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctRemoveMeasurementMapController | Removes measurement mappings |
| encounter/oscarMeasurements/SelectMeasurementGroup | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSelectMeasurementGroupController | Selects measurement groups |
| encounter/oscarMeasurements/SetupAddMeasurementGroup | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupAddMeasurementGroupController | Sets up new measurement groups |
| encounter/oscarMeasurements/SetupAddMeasurementType | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupAddMeasurementTypeController | Sets up new measurement types |
| encounter/oscarMeasurements/SetupAddMeasuringInstruction | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupAddMeasuringInstructionController | Sets up measuring instructions |
| encounter/oscarMeasurements/SetupDisplayHistory | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupDisplayHistoryController | Sets up measurement history display |
| encounter/oscarMeasurements/SetupDisplayMeasurementStyleSheet | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupDisplayMeasurementStyleSheetController | Sets up measurement stylesheet display |
| encounter/oscarMeasurements/SetupDisplayMeasurementTypes | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupDisplayMeasurementTypesController | Sets up measurement types display |
| encounter/oscarMeasurements/SetupEditMeasurementGroup | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupEditMeasurementGroupController | Sets up measurement group editing |
| encounter/oscarMeasurements/SetupGroupList | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupGroupListController | Sets up measurement group lists |
| encounter/oscarMeasurements/SetupHistoryIndex | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupHistoryIndexController | Sets up measurement history index |
| encounter/oscarMeasurements/SetupMeasurements | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupMeasurementsController | Sets up measurements interface |
| encounter/oscarMeasurements/SetupStyleSheetList | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSetupStyleSheetListController | Sets up stylesheet list |
| encounter/oscarMeasurements/TrackerSlimUpdate | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.FormUpdate2Action | Updates slim tracker forms |
| encounter/oscarMeasurements/TrackerUpdate | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.FormUpdate2Action | Updates tracker forms |
| encounter/RequestConsultation | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestController | Requests consultations |
| encounter/SaveEncounter2 | io.github.carlos_emr.carlos.encounter.pageUtil.EctSaveEncounterController | Saves clinical encounters |
| encounter/ShowAllInstitutions | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConShowAllInstitutionsController | Shows all consultation institutions |
| encounter/ShowAllServices | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConShowAllServicesController | Shows all consultation services |
| encounter/UpdateInstitutionDepartment | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayInstitutionController | Updates institution departments |
| encounter/UpdateServiceSpecialists | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayServiceController | Updates service specialists |
| encounter/ViewAttachment | io.github.carlos_emr.carlos.encounter.pageUtil.EctViewAttachment2Action | Views encounter attachments |
| encounter/ViewConsultation | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctViewConsultationRequestsController | Views consultation requests |
| encounter/ViewRequest | io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctViewRequestController | Views consultation requests |

## Oscar MDS Module

Medical Data Services functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarMDS/FileLabs | io.github.carlos_emr.carlos.lab.pageUtil.FileLabsController | Files lab results |
| oscarMDS/ForwardingRules | io.github.carlos_emr.carlos.lab.pageUtil.ForwardingRulesController | Manages lab forwarding rules |
| oscarMDS/Forward | io.github.carlos_emr.carlos.mdss.pageUtil.ReportReassignController | Forwards MDS reports |
| oscarMDS/PatientMatch | io.github.carlos_emr.carlos.mds.pageUtil.PatientMatchController | Matches patients to reports |
| oscarMDS/ReportReassign | io.github.carlos_emr.carlos.mds.pageUtil.ReportReassignController | Reassigns reports to providers |
| oscarMDS/RunMacro | io.github.carlos_emr.carlos.mds.pageUtil.ReportMacroController | Runs report processing macros |
| oscarMDS/SearchPatient | io.github.carlos_emr.carlos.mds.pageUtil.SearchPatientController | Searches for patients |
| oscarMDS/SendMRP | io.github.carlos_emr.carlos.mds.pageUtil.SendMostResponProvController | Sends to most responsible provider |
| oscarMDS/SubmitLab | io.github.carlos_emr.carlos.lab.ca.all.web.SubmitLabByFormController | Submits lab results by form |
| oscarMDS/UpdateStatus | io.github.carlos_emr.carlos.mds.pageUtil.ReportStatusUpdateController | Updates report status |

## Oscar Measurement Module

Clinical measurement functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarMeasurement/AddShortMeasurement | io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddShortMeasurementController | Adds short-form measurements |

## Oscar Messenger Module

Internal messaging system.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| messenger/AddGroup | io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerCreateGroupController | Adds messenger groups |
| messenger/ClearMessage | io.github.carlos_emr.carlos.messenger.pageUtil.MsgClearMessageController | Clears messages |
| messenger/CreateMessage | io.github.carlos_emr.carlos.messenger.pageUtil.MsgCreateMessageController | Creates new messages |
| messenger/DisplayDemographicMessages | io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayDemographicMessagesController | Displays demographic messages |
| messenger/DisplayMessages | io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesController | Displays messages |
| messenger/Doc2PDF | io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController | Converts documents to PDF |
| messenger/HandleMessages | io.github.carlos_emr.carlos.messenger.pageUtil.MsgHandleMessagesController | Handles message processing |
| messenger/ImportDemographic | io.github.carlos_emr.carlos.messenger.pageUtil.ImportDemographicController | Imports demographic data |
| messenger | io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerAdminController | Administers messenger system |
| messenger/ProcessDoc2PDF | io.github.carlos_emr.carlos.messenger.pageUtil.MsgDoc2PDF2Action | Processes document to PDF conversion |
| messenger/ReDisplayMessages | io.github.carlos_emr.carlos.messenger.pageUtil.MsgReDisplayMessagesController | Re-displays messages |
| messenger/SendDemoMessage | io.github.carlos_emr.carlos.messenger.pageUtil.MsgSendDemographicMessageController | Sends demographic messages |
| messenger/SendMessage | io.github.carlos_emr.carlos.messenger.pageUtil.MsgSendMessage2Action | Sends messages |
| messenger/Transfer/Proceed | io.github.carlos_emr.carlos.messenger.pageUtil.MsgProceed2Action | Proceeds with message transfer |
| messenger/ViewAttach | io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewAttachmentController | Views message attachments |
| messenger/ViewMessage | io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewMessageController | Views messages |
| messenger/ViewPDFAttach | io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewPDFAttachmentController | Views PDF attachments |
| messenger/ViewPDFFile | io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewPDFController | Views PDF files |
| messenger/WriteToEncounter | io.github.carlos_emr.carlos.messenger.pageUtil.MsgWriteToEncounterController | Writes messages to encounters |

## Oscar Prevention Module

Preventive care management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| prevention/AddPrevention | io.github.carlos_emr.carlos.prevention.pageUtil.AddPreventionController | Adds prevention records |
| prevention/PreventionReport | io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportController | Generates prevention reports |
| prevention/printPrevention | io.github.carlos_emr.carlos.prevention.pageUtil.PreventionPrintController | Prints prevention records |

## Oscar Report Module

Comprehensive reporting functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarReport/FluBilling | io.github.carlos_emr.carlos.report.pageUtil.RptFluBillingController | Generates flu billing reports |
| oscarReport/obec | io.github.carlos_emr.carlos.report.pageUtil.ObecController | Generates OBEC reports |
| oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport | io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptInitializeFrequencyOfRelevantTestsCDMReportController | Initializes CDM test frequency reports |
| oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport | io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptInitializePatientsInAbnormalRangeCDMReportController | Initializes abnormal range CDM reports |
| oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport | io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptInitializePatientsMetGuidelineCDMReportController | Initializes guideline met CDM reports |
| oscarReport/oscarMeasurements/SelectCDMReport | io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptSelectCDMReportController | Selects CDM reports |
| oscarReport/oscarMeasurements/SetupSelectCDMReport | io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptSetupSelectCDMReportController | Sets up CDM report selection |
| oscarReport/reportByTemplate/actions/addGroup | io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTAddGroupController | Adds template report groups |
| oscarReport/reportByTemplate/actions/delGroup | io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTDeleteGroupController | Deletes template report groups |
| oscarReport/reportByTemplate/actions/rbtAddToGroup | io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTAddToGroupController | Adds templates to groups |
| oscarReport/reportByTemplate/actions/remFromGroup | io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTRemoveFromGroupController | Removes templates from groups |
| oscarReport/reportByTemplate/actions/tempInGroup | io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTGetTemplatesInGroupController | Gets templates in groups |
| oscarReport/reportByTemplate/addEditTemplatesAction | io.github.carlos_emr.carlos.report.reportByTemplate.actions.ManageTemplatesController | Manages report templates |
| oscarReport/reportByTemplate/exportTemplateAction | io.github.carlos_emr.carlos.report.reportByTemplate.actions.ExportTemplateController | Exports report templates |
| oscarReport/reportByTemplate/generateOutFilesAction | io.github.carlos_emr.carlos.report.reportByTemplate.actions.GenerateOutFilesController | Builds the CSV/XLSX download from the report result kept on the server for the session (by token) |
| oscarReport/reportByTemplate/GenerateReportAction | io.github.carlos_emr.carlos.report.reportByTemplate.actions.GenerateReportController | Generates template-based reports |
| oscarReport/reportByTemplate/rbtGroup | io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTGetGroupController | Gets report template groups |
| oscarReport/reportByTemplate/uploadTemplates | io.github.carlos_emr.carlos.report.reportByTemplate.actions.UploadTemplatesController | Uploads report templates |
| oscarReport/RptByExample | io.github.carlos_emr.carlos.report.pageUtil.RptByExampleController | Generates reports by example |
| oscarReport/RptByExamplesAllFavorites | io.github.carlos_emr.carlos.report.pageUtil.RptByExamplesAllFavoritesController | Shows all favorite example reports |
| oscarReport/RptByExamplesFavorite | io.github.carlos_emr.carlos.report.pageUtil.RptByExamplesFavoriteController | Manages favorite example reports |
| oscarReport/RptViewAllQueryByExamples | io.github.carlos_emr.carlos.report.pageUtil.RptViewAllQueryByExamplesController | Views all query examples |
| oscarReport/ShowConsult | io.github.carlos_emr.carlos.report.pageUtil.RptShowConsult2Action | Shows consultation reports |

## Oscar Research Module

Medical research and diagnostic code management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarResearch/oscarDxResearch/dxResearchCodeSearch | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchCodeSearchController | Searches diagnostic research codes |
| oscarResearch/oscarDxResearch/dxResearchLoadAssociations | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchLoadAssociationsController | Loads research code associations |
| oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchLoadQuickListItemsController | Loads quick list items |
| oscarResearch/oscarDxResearch/dxResearchLoadQuickList | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchLoadQuickListController | Loads research quick lists |
| oscarResearch/oscarDxResearch/dxResearch | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchController | Main diagnostic research interface |
| oscarResearch/oscarDxResearch/dxResearchUpdate | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchUpdateController | Updates research data |
| oscarResearch/oscarDxResearch/dxResearchUpdateQuickList | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxResearchUpdateQuickListController | Updates research quick lists |
| oscarResearch/oscarDxResearch/setupDxResearch | io.github.carlos_emr.carlos.dxResearch.pageUtil.DxSetupResearchController | Sets up diagnostic research |

## Oscar Rx Module

Prescription and medication management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| oscarRx/addAllergy2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddAllergyController | Adds patient allergies |
| oscarRx/addAllergy | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddAllergyController | Adds medication allergies |
| oscarRx/addFavorite2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddFavoriteController | Adds prescription favorites |
| oscarRx/addFavoriteStaticScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddFavoriteController | Adds static script favorites |
| oscarRx/addFavoriteViewScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddFavoriteController | Adds view script favorites |
| oscarRx/addFavoriteWriteScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddFavoriteController | Adds write script favorites |
| oscarRx/addReaction2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddReactionController | Adds drug reactions |
| oscarRx/addReaction | io.github.carlos_emr.carlos.prescript.pageUtil.RxAddReactionController | Adds allergic reactions |
| oscarRx/chooseDrug | io.github.carlos_emr.carlos.prescript.pageUtil.RxChooseDrugController | Selects medications |
| oscarRx/choosePatient | io.github.carlos_emr.carlos.prescript.pageUtil.RxChoosePatientController | Selects patients for prescriptions |
| oscarRx/clearPending | io.github.carlos_emr.carlos.prescript.pageUtil.RxClearPendingController | Clears pending prescriptions |
| oscarRx/copyFavorite2 | io.github.carlos_emr.carlos.prescript.web.CopyFavoritesController | Copies prescription favorites |
| oscarRx/copyFavorite | io.github.carlos_emr.carlos.prescript.web.CopyFavoritesController | Copies favorite prescriptions |
| oscarRx/deleteAllergy2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteAllergyController | Deletes patient allergies |
| oscarRx/deleteAllergy | io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteAllergyController | Deletes allergy records |
| oscarRx/deleteFavorite2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteFavoriteController | Deletes prescription favorites |
| oscarRx/deleteFavorite | io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteFavoriteController | Deletes favorite prescriptions |
| oscarRx/deleteRx | io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteRxController | Deletes prescriptions |
| oscarRx/drugInfo | io.github.carlos_emr.carlos.prescript.pageUtil.RxDrugInfoController | Displays drug information |
| oscarRx/GetmyDrugrefInfo | io.github.carlos_emr.carlos.prescript.pageUtil.RxMyDrugrefInfo2Action | Gets drug reference information |
| oscarRx/GetRxPageSizeInfo | io.github.carlos_emr.carlos.prescript.pageUtil.RxRxPageSizeInfoController | Gets prescription page size info |
| oscarRx/hideCpp | io.github.carlos_emr.carlos.prescript.web.RxHideCppController | Hides CPP information |
| oscarRx/managePharmacy2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxManagePharmacyController | Manages pharmacy information |
| oscarRx/managePharmacy | io.github.carlos_emr.carlos.prescript.pageUtil.RxManagePharmacyController | Manages pharmacy settings |
| oscarRx/reorderDrug | io.github.carlos_emr.carlos.prescript.web.RxReorderController | Reorders medications |
| oscarRx/rePrescribe2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxRePrescribeController | Re-prescribes medications |
| oscarRx/rePrescribe | io.github.carlos_emr.carlos.prescript.pageUtil.RxRePrescribeController | Repeats prescriptions |
| oscarRx/RxReason | io.github.carlos_emr.carlos.prescript.pageUtil.RxReasonController | Manages prescription reasons |
| oscarRx/rxStashDelete | io.github.carlos_emr.carlos.prescript.pageUtil.RxStashController | Deletes prescription stash |
| oscarRx/searchAllergy2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxSearchAllergyController | Searches for allergies |
| oscarRx/searchAllergy | io.github.carlos_emr.carlos.prescript.pageUtil.RxSearchAllergyController | Searches allergy database |
| oscarRx/searchDrug | io.github.carlos_emr.carlos.prescript.pageUtil.RxSearchDrugController | Searches for medications |
| oscarRx/showAllergy | io.github.carlos_emr.carlos.prescript.pageUtil.RxShowAllergyController | Displays patient allergies |
| oscarRx/stash | io.github.carlos_emr.carlos.prescript.pageUtil.RxStashController | Manages prescription stash |
| oscarRx/updateDrugrefDB | io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateDrugrefController | Updates drug reference database |
| oscarRx/updateFavorite2 | io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateFavoriteController | Updates prescription favorites |
| oscarRx/updateFavorite | io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateFavoriteController | Updates favorite prescriptions |
| oscarRx/UpdateScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptController | Updates prescription scripts |
| oscarRx/useFavorite | io.github.carlos_emr.carlos.prescript.pageUtil.RxUseFavoriteController | Uses favorite prescriptions |
| oscarRx/viewScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxViewScriptController | Views prescription scripts |
| oscarRx/WriteScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptController | Writes new prescriptions |
| oscarRx/writeScript | io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptController | Creates prescription scripts |
| oscarRx/WriteToEncounter | io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteToEncounterController | Writes prescriptions to encounters |

## Oscar Waiting List Module

Patient waiting list management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| waitinglist/SetupDisplayPatientWaitingList | io.github.carlos_emr.carlos.waitinglist.pageUtil.WLSetupDisplayPatientWaitingListController | Sets up patient waiting list display |
| waitinglist/SetupDisplayWaitingList | io.github.carlos_emr.carlos.waitinglist.pageUtil.WLSetupDisplayWaitingListController | Sets up waiting list display |
| waitinglist/WLEditWaitingListNameAction | io.github.carlos_emr.carlos.waitinglist.pageUtil.WLEditWaitingListNameController | Edits waiting list names |

## Page Monitoring Module

System monitoring functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| PageMonitoringService | io.github.carlos_emr.carlos.commn.web.PageMonitoringController | Monitors page performance |

## PM Module

Program Management functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| PMmodule/Admin/DefaultRoleAccess | io.github.carlos_emr.carlos.admin.web.PMmodule.DefaultRoleAccess2Action | Manages default role access |
| PMmodule/Admin/SysAdmin | io.github.carlos_emr.carlos.admin.web.PMmodule.AdminHome2Action | System administration interface |
| PMmodule/AgencyManager | io.github.carlos_emr.carlos.admin.web.PMmodule.AgencyManager2Action | Manages agencies |
| PMmodule/AllVacancies | io.github.carlos_emr.carlos.web.PMmodule.AllWaitingList2Action | Views all program vacancies |
| PMmodule/ClientManager | io.github.carlos_emr.carlos.web.PMmodule.ClientManager2Action | Manages program clients |
| PMmodule/ClientSearch2 | io.github.carlos_emr.carlos.web.PMmodule.ClientSearchAction22Action | Searches for clients |
| PMmodule/FacilityManager | io.github.carlos_emr.carlos.admin.web.PMmodule.FacilityManager2Action | Manages program facilities |
| PMmodule/HealthSafety | io.github.carlos_emr.carlos.PMmodule.web.HealthSafety2Action | Manages health and safety |
| PMmodule/ProgramManager | io.github.carlos_emr.carlos.admin.web.PMmodule.ProgramManager2Action | Manages programs |
| PMmodule/ProgramManagerView | io.github.carlos_emr.carlos.admin.web.PMmodule.ProgramManagerView2Action | Views program management |
| PMmodule/ProviderInfo | io.github.carlos_emr.carlos.web.PMmodule.ProviderInfo2Action | Displays provider information |
| PMmodule/ProviderSearch | io.github.carlos_emr.carlos.web.PMmodule.ProviderSearch2Action | Searches for providers |
| PMmodule/Reports/BasicReport | io.github.carlos_emr.carlos.reports.web.PMmodule.BasicReport2Action | Generates basic reports |
| PMmodule/Reports/ClientListsReport | io.github.carlos_emr.carlos.reports.web.PMmodule.ClientListsReport2Action | Generates client list reports |
| PMmodule/Reports/ProgramActivityReport | io.github.carlos_emr.carlos.reports.web.PMmodule.ActivityReport2Action | Generates program activity reports |
| PMmodule/StaffManager | io.github.carlos_emr.carlos.admin.web.PMmodule.StaffManager2Action | Manages program staff |
| PMmodule/VacancyClientMatch | io.github.carlos_emr.carlos.web.PMmodule.VacancyClientMatch2Action | Matches clients to vacancies |

## Population Module

Population reporting functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| PopulationReport | io.github.carlos_emr.carlos.commn.web.PopulationReport2Action | Generates population reports |

## Pregnancy Module

Pregnancy management functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| Pregnancy | io.github.carlos_emr.carlos.commn.web.PregnancyController | Manages pregnancy records |

## Preview Module

Document preview functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| previewDocs | io.github.carlos_emr.carlos.documentManager.actions.DocumentPreviewController | Previews documents |

## Printer Module

Printer management functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| PrinterList | io.github.carlos_emr.carlos.printer.PrinterListController | Lists available printers |
| printReferralLabelAction | io.github.carlos_emr.carlos.commn.web.PrintReferralLabelController | Prints referral labels |

## Provider Module

Provider management and preferences.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| provider/CppPreferences | io.github.carlos_emr.carlos.www.provider.CppPreferencesController | Manages CPP preferences |
| provider/OlisPreferences | io.github.carlos_emr.carlos.www.provider.OlisPreferences2Action | Manages OLIS preferences |
| provider/rxInteractionWarningLevel | io.github.carlos_emr.carlos.www.provider.ProviderRxInteractionWarningLevelController | Sets drug interaction warning levels |
| provider/SearchProvider | io.github.carlos_emr.carlos.commn.web.SearchProviderAutoCompleteController | Provides provider search autocomplete |
| Provider/showPersonal | io.github.carlos_emr.carlos.www.provider.DisplayPersonalInfoAppointmentController | Shows provider personal information |
| provider/UserPreference | io.github.carlos_emr.carlos.www.provider.UserPreferenceController | Manages user preferences |

## Quick Billing Module

Quick billing functionality for BC.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| quickBillingBC | io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingBCController | Quick billing interface for BC |

## Renal Module

Renal care management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| renal/CkdDSA | io.github.carlos_emr.carlos.renal.web.CkdDSA2Action | Chronic kidney disease decision support |
| renal/Renal | io.github.carlos_emr.carlos.renal.web.Renal2Action | Renal care management |

## Report Module

General reporting functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| report/CreateDemographicSet | io.github.carlos_emr.carlos.report.pageUtil.RptCreateDemographicSetController | Creates demographic report sets |
| report/DeleteDemographicReport | io.github.carlos_emr.carlos.report.pageUtil.RptDemographQueryFavouriteDeleteController | Deletes demographic reports |
| report/DeleteLetter | io.github.carlos_emr.carlos.report.pageUtil.DeletePatientLettersController | Archives patient letter templates (`_admin` / `_admin.reporting` write) |
| report/DemographicReport | io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReportController | Generates demographic reports |
| report/DemographicSetEdit | io.github.carlos_emr.carlos.report.pageUtil.DemographicSetEditController | Edits demographic sets |
| report/DownloadLetter | io.github.carlos_emr.carlos.report.pageUtil.DownloadPatientLettersController | Downloads stored or starter HTML letter templates as attachments (`_admin` / `_admin.reporting` write) |
| report/DxresearchReport | io.github.carlos_emr.carlos.commn.web.DxresearchReportController | Generates diagnostic research reports |
| report/GenerateEnvelopes | io.github.carlos_emr.carlos.report.pageUtil.GenerateEnvelopesController | Generates mailing envelopes |
| report/GenerateLetters | io.github.carlos_emr.carlos.report.pageUtil.GeneratePatientLettersController | Generates patient letters as PDFs from validated HTML templates (`_report` read) |
| report/ManageLetters | io.github.carlos_emr.carlos.report.pageUtil.ManagePatientLettersController | Validates and stores uploaded HTML patient letter templates (`_admin` / `_admin.reporting` write) |
| report/PreviewLetter | io.github.carlos_emr.carlos.report.pageUtil.PreviewPatientLetterController | Streams an inline PDF preview of a validated HTML letter template (`_admin` / `_admin.reporting` write) |
| report/printLabDaySheetAction | io.github.carlos_emr.carlos.report.pageUtil.PrintLabDaySheetController | Prints lab day sheets |
| report/RemoveClinicalReport | io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RemoveClinicalReportFromHistoryController | Removes clinical reports from history |
| report/SetEligibility | io.github.carlos_emr.carlos.report.pageUtil.DemographicSetEligibilityController | Sets demographic eligibility |
| report/ViewManageLetters | io.github.carlos_emr.carlos.report.pageUtil.ViewManageLettersController | Displays Manage Letters template library and placeholder reference (`_admin` / `_admin.reporting` write) |

## Run Clinical Report Module

Clinical report execution.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| RunClinicalReport | io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RunClinicalReportController | Runs clinical reports |

## Save Quick Billing Module

Quick billing save functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| saveQuickBillingBC | io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingBCSaveController | Saves BC quick billing |

## Save Work View Module

Work view management.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| saveWorkView | io.github.carlos_emr.carlos.www.provider.ProviderViewController | Saves provider work views |

## Scratch Module

Scratch pad functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| Scratch | io.github.carlos_emr.carlos.scratch.ScratchController | Manages scratch pad notes |

## Search Professional Module

Professional specialist search.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| searchProfessionalSpecialist | io.github.carlos_emr.carlos.contactRegistry.ProfessionalSpecialistController | Searches professional specialists |

## Security Module

Security and authentication functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| securityRecord/mfa | io.github.carlos_emr.carlos.security.MfaController | Manages multi-factor authentication |

## Set Provider Module

Provider configuration functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| setProviderColour | io.github.carlos_emr.carlos.providers.pageUtil.ProEditColourController | Sets provider color preferences |
| setProviderStaleDate | io.github.carlos_emr.carlos.www.provider.ProviderPropertyController | Sets provider stale date |
| setTicklerPreferences | io.github.carlos_emr.carlos.www.provider.ProviderPropertyController | Sets tickler preferences |

## Shelter Module

Shelter selection functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|

## SSO Module

Single Sign-On functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| ssoLogin | io.github.carlos_emr.carlos.login.SSOLogin2Action | Processes SSO login |

## System Message Module

System messaging functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| SystemMessage | org.caisi.core.web.SystemMessage2Action | Manages system messages |

## Tickler Module

Tickler management functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| tickler/AddTickler | io.github.carlos_emr.carlos.tickler.pageUtil.AddTicklerController | Adds new ticklers |
| tickler/EditTickler | io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerController | Edits existing ticklers |
| tickler/EditTicklerTextSuggest | io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerController | Edits tickler text suggestions |
| tickler/ForwardDemographicTickler | io.github.carlos_emr.carlos.tickler.pageUtil.ForwardDemographicTicklerController | Forwards demographic ticklers |

## Vaccine Module

Vaccine reporting functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| VaccineProviderReport | io.github.carlos_emr.carlos.vaccine.VaccineProviderReport2Action | Generates vaccine provider reports |

## Web Dashboard Module

Web-based dashboard functionality.

| Action Name | Class Name | Description |
|-------------|------------|-------------|
| web/dashboard/display/AssignTickler | io.github.carlos_emr.carlos.dashboard.admin.AssignTicklerController | Assigns ticklers from dashboard |
| web/dashboard/display/BulkPatientAction | io.github.carlos_emr.carlos.dashboard.admin.BulkPatientDashboardController | Performs bulk patient actions |
| web/dashboard/display/DashboardDisplay | io.github.carlos_emr.carlos.dashboard.display.DisplayDashboardController | Displays main dashboard |
| web/dashboard/display/DisplayIndicator | io.github.carlos_emr.carlos.dashboard.display.DisplayIndicatorController | Displays dashboard indicators |
| web/dashboard/display/DrilldownDisplay | io.github.carlos_emr.carlos.dashboard.display.DisplayDrilldownController | Displays dashboard drilldown data |
| web/dashboard/display/ExportResults | io.github.carlos_emr.carlos.dashboard.admin.ExportResultsController | Exports dashboard results |
| web/dashboard/OutcomesDashboard | io.github.carlos_emr.carlos.integration.dashboard.OutcomesDashboardController | Displays outcomes dashboard |

---

## Summary

This comprehensive reference includes all 507 Struts actions organized into 29 functional modules. Each action is documented with its purpose and functionality based on naming conventions and class structure. The actions cover the full spectrum of EMR functionality including clinical workflows, administrative tasks, billing operations, reporting capabilities, and system integrations.

The modular organization reflects OSCAR's comprehensive approach to healthcare management, supporting everything from basic patient demographics to complex clinical decision support and inter-system data exchange.
