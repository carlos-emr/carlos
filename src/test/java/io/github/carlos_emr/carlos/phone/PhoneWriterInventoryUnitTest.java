/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
        var searchedAddress = java("billings/ca/on/service/BillingThirdPartyService", "return saveAddressForm(request, response, id,");
        var addressEditor = java("billings/ca/on/web/ThirdPartyAddressController", "addresses.saveSearchedAddress(");
        var bcGate = java("billings/ca/bc/pageUtil/OnAddEdit3rdAddrController", "billingThirdPartyService.saveSearchedAddress(");
        String specialist = "encounter/oscarConsultationRequest/config/pageUtil/";
        String directory = "phone/writers/";
        return Stream.of(
            writer("demographic/pageUtil/DemographicAddRecordControllerSubmissionUnitTest",
                    java("demographic/pageUtil/DemographicAddRecordController", "PhoneFormValidator.checkNewPatient(")),
            writer("demographic/pageUtil/DemographicUpdateControllerStaleFormUnitTest",
                    java("demographic/pageUtil/DemographicUpdateController", "PhoneFormValidator.check(")),
            writer("admin/web/ProviderAddARecordControllerUnitTest", jsp("admin/provideraddarecord", "ProviderRecordPhoneForm.check("), providerRecord),
            writer("admin/web/ProviderUpdateControllerUnitTest", jsp("admin/providerupdate", "ProviderRecordPhoneForm.check("), providerRecord),
            writer("provider/web/ProviderPropertyActionFullFormUnitTest", jsp("provider/providerupdatepreference", "phoneProperties.check()"), properties),
            writer("provider/web/ProviderPropertyActionFullFormUnitTest", java("provider/web/ProviderPropertyAction", "phones.check()"), properties),
            writer("provider/web/ProviderPropertyControllerAppointmentCardUnitTest", java("provider/web/ProviderPropertyController", "phones.check()"), properties),
            writer("providers/pageUtil/ProEditPhoneNumControllerUnitTest", java("providers/pageUtil/ProEditPhoneNumController", "phones.check()"), properties),
            writer("providers/pageUtil/ProEditFaxNumControllerUnitTest", java("providers/pageUtil/ProEditFaxNumController", "PhoneFormValidator.check("),
                    java("providers/pageUtil/ProEditFaxNumController", "updater.saveChecked("), java("providers/data/ProviderFaxUpdater", "checked.toStore()")),
            writer("provider/web/UserPreferenceControllerPasswordPolicyUnitTest", java("provider/web/UserPreferenceController", "phones.check()"), properties),
            writer("commn/service/ContactDirectoryPersisterUnitTest", java("commn/service/ContactDirectoryPersister", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer("utility/SpecialistContactEditPersisterIntegrationTest", java("utility/SpecialistContactEditPersister", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer("utility/DemographicContactCreatorSpecialistConversionUnitTest", java("utility/DemographicContactCreator", "form.addJoined("),
                    java("commn/service/ContactDirectoryPersister", "DemographicContactCreator.specialistPhones("),
                    java("commn/service/ContactDirectoryPersister", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer(specialist + "EctConConfigurationWritesControllerUnitTest", java(specialist + "EctConAddSpecialistController", "phones.check()"), columns),
            writer("prescript/pageUtil/RxPharmacyControllerUnitTest", java("prescript/pageUtil/RxPharmacyController", "phones.check()"), columns),
            writer(directory + "ClinicManageControllerPhoneUnitTest", java("commn/service/ClinicInformationService", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer(directory + "SitesManageControllerPhoneUnitTest", java("commn/web/SitesManageController", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer(directory + "EctConAddInstitutionControllerPhoneUnitTest", java(specialist + "EctConAddInstitutionController", "phones.check()"), columns),
            writer(directory + "ReferralDoctorServicePhoneUnitTest", java("billings/ca/bc/service/ReferralDoctorService", "phones.requireValid()"),
                    java("phone/PhoneColumnForm", "var result = check();"), columns),
            writer("billings/ca/on/service/ThirdPartyAddressControllerPhoneUnitTest", addressEditor, searchedAddress, thirdParty, columns),
            writer("billings/ca/on/service/BcThirdPartyAddressEditControllerPhoneUnitTest", jsp("billing/CA/BC/onAddEdit3rdAddr", "addrModel.telephone"),
                    java("billings/ca/bc/pageUtil/OnAddEdit3rdAddrController", "/WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp"),
                    bcGate, searchedAddress, thirdParty, columns)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writers")
    void shouldCheckPhoneValues_inEveryListedWriter(Writer writer) throws IOException {
        assertThat(Path.of(writer.test())).isRegularFile();
        for (Call call : writer.calls()) call.verify();
    }
}
