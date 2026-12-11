/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.assertj.core.api.Assertions.assertThat;

/** Keep every interactive entry point and its independent writer regression in the inventory. */
@Tag("unit")
class PhoneWriterInventoryUnitTest {
    private static final String JAVA = "src/main/java/io/github/carlos_emr/carlos/";
    private static final String JSP = "src/main/webapp/WEB-INF/jsp/";
    private static final String TEST = "src/test/java/io/github/carlos_emr/carlos/";

    record Call(String path, String token) {
        void verify() throws IOException {
            String code = Files.readString(Path.of(path)).replaceAll("(?s)/\\*.*?\\*/|<%--.*?--%>", "")
                    .replaceAll("(?m)^\\s*//.*$", "");
            assertThat(code).as("%s executes %s", path, token).contains(token);
        }
    }
    record Writer(String test, List<Call> calls) {
        @Override public String toString() { return calls.getFirst().path(); }
    }
    private static Call java(String type, String invocation) { return new Call(JAVA + type + ".java", invocation); }
    private static Call jsp(String page, String invocation) { return new Call(JSP + page + ".jsp", invocation); }
    private static Writer writer(String test, Call... calls) { return new Writer(TEST + test + ".java", List.of(calls)); }

    static Stream<Writer> writers() {
        var columns = java("phone/PhoneColumnForm", "PhoneFormValidator.check(");
        var providerRecord = java("admin/web/ProviderRecordPhoneForm", "PhoneFormValidator.check(");
        var properties = java("provider/web/ProviderPhoneProperties", "PhoneFormValidator.check(");
        var thirdParty = java("billings/ca/on/service/BillingThirdPartyService", "phones.check()");
        var addressEditor = java("billings/ca/on/web/OnThirdPartyAddressEdit2Action", "thirdPartyService.saveAddressForm(");
        var bcGate = java("billings/ca/bc/pageUtil/OnAddEdit3rdAddr2Action", "OnThirdPartyAddressEdit2Action.assembleViewModel(");
        String specialist = "encounter/oscarConsultationRequest/config/pageUtil/";
        String directory = "phone/writers/";
        return Stream.of(
            writer("demographic/pageUtil/DemographicAddRecord2ActionSubmissionUnitTest",
                    java("demographic/pageUtil/DemographicAddRecord2Action", "PhoneFormValidator.checkNewPatient(")),
            writer("demographic/pageUtil/DemographicUpdate2ActionStaleFormUnitTest",
                    java("demographic/pageUtil/DemographicUpdate2Action", "PhoneFormValidator.check(")),
            writer("admin/web/ProviderAddARecord2ActionUnitTest", jsp("admin/provideraddarecord", "ProviderRecordPhoneForm.check("), providerRecord),
            writer("admin/web/ProviderUpdate2ActionUnitTest", jsp("admin/providerupdate", "ProviderRecordPhoneForm.check("), providerRecord),
            writer("provider/web/ProviderPropertyActionFullFormUnitTest", jsp("provider/providerupdatepreference", "phoneProperties.check()"), properties),
            writer("provider/web/ProviderPropertyActionFullFormUnitTest", java("provider/web/ProviderPropertyAction", "phones.check()"), properties),
            writer("provider/web/ProviderProperty2ActionAppointmentCardUnitTest", java("provider/web/ProviderProperty2Action", "phones.check()"), properties),
            writer("providers/pageUtil/ProEditPhoneNum2ActionUnitTest", java("providers/pageUtil/ProEditPhoneNum2Action", "phones.check()"), properties),
            writer("providers/pageUtil/ProEditFaxNum2ActionUnitTest", java("providers/pageUtil/ProEditFaxNum2Action", "PhoneFormValidator.check("),
                    java("providers/pageUtil/ProEditFaxNum2Action", "updater.saveChecked("), java("providers/data/ProviderFaxUpdater", "checked.toStore()")),
            writer("provider/web/UserPreference2ActionPasswordPolicyUnitTest", java("provider/web/UserPreference2Action", "phones.check()"), properties),
            writer("commn/web/Contact2ActionUnitTest", java("commn/web/Contact2Action", "phones.check()"), columns),
            writer("utility/SpecialistContactEditPersisterIntegrationTest", java("utility/SpecialistContactEditPersister", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer("utility/DemographicContactCreatorSpecialistConversionUnitTest", java("utility/DemographicContactCreator", "form.addJoined("),
                    java("commn/web/Contact2Action", "DemographicContactCreator.specialistPhones("), java("commn/web/Contact2Action", "phones.check()"), columns),
            writer(specialist + "EctConConfigurationWrites2ActionUnitTest", java(specialist + "EctConAddSpecialist2Action", "phones.check()"), columns),
            writer("prescript/pageUtil/RxManagePharmacy2ActionTest", java("prescript/pageUtil/RxManagePharmacy2Action", "phones.check()"), columns),
            writer(directory + "ClinicManage2ActionPhoneUnitTest", java("commn/web/ClinicManage2Action", "phones.check()"), columns),
            writer(directory + "SitesManage2ActionPhoneUnitTest", java("commn/web/SitesManage2Action", "phones.check()"), columns),
            writer(directory + "ProgramManager2ActionPhoneUnitTest", java("PMmodule/web/admin/ProgramManager2Action", "phones.check()"), columns),
            writer(directory + "PmFacilityManager2ActionPhoneUnitTest", java("PMmodule/web/admin/FacilityManager2Action", "phones.check()"), columns),
            writer(directory + "FacilityManager2ActionPhoneUnitTest", java("facility/FacilityManager2Action", "phones.check()"), columns),
            writer(directory + "EctConAddInstitution2ActionPhoneUnitTest", java(specialist + "EctConAddInstitution2Action", "phones.check()"), columns),
            writer(directory + "AddReferralDoc2ActionPhoneUnitTest", java("billings/ca/bc/pageUtil/AddReferralDoc2Action", "phones.check()"), columns),
            writer("billings/ca/on/service/OnThirdPartyAddressEdit2ActionPhoneUnitTest", addressEditor, thirdParty, columns),
            writer("billings/ca/on/service/BcThirdPartyAddressEdit2ActionPhoneUnitTest", jsp("billing/CA/BC/onAddEdit3rdAddr", "addrModel.telephone"),
                    new Call("src/main/webapp/WEB-INF/classes/struts-billing.xml", "/WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp"),
                    bcGate, addressEditor, thirdParty, columns)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writers")
    void shouldCheckPhoneValues_inEveryListedWriter(Writer writer) throws IOException {
        assertThat(Path.of(writer.test())).isRegularFile();
        for (Call call : writer.calls()) call.verify();
    }
}
