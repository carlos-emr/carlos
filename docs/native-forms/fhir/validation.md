# Offline FHIR profile validation

Use this optional release check for form definitions only. It validates the [CARLOS layout extension](native-layout.json) against FHIR R4 4.0.1, then checks each Questionnaire against R4 and [SDC Advanced Rendering 4.0.0](https://hl7.org/fhir/uv/sdc/STU4/StructureDefinition-sdc-questionnaire-render.html). The validator runs outside CARLOS. It disables HL7 HTTP access and external terminology services.

## Prepare the tools

Use JDK 25 and the [HL7 Java validator 7.0.10](https://github.com/hapifhir/org.hl7.fhir.core/releases/download/7.0.10/validator_cli.jar). Its SHA-256 digest is `ffbde7e60e6a949a0bc6f73461732f06f47fad96e2df13bd95094c83e5143e37`.

Use a prepared FHIR package cache. Extract each [HL7 package](https://packages2.fhir.org/) under `$FHIR_HOME/.fhir/packages/<name>#<version>/`, retaining the inner `package/` directory. Each entry should contain `package/package.json`. Download archives separately from `https://packages2.fhir.org/packages/<name>/<version>` if needed.

| Package | Required versions |
| --- | --- |
| hl7.fhir.r4.core | 4.0.1 |
| hl7.fhir.xver-extensions | 0.1.0 |
| hl7.terminology.r4 | 6.5.0 |
| hl7.fhir.uv.extensions.r4 | 5.2.0 and 5.3.0-ballot-tc1 |
| hl7.fhir.uv.sdc | 4.0.0 |

The script loads the rendering profile, its parent profiles and three related SDC extensions directly from the SDC package. The validator uses the terminology and extension packages above. This check covers the selected profiles only, with no full implementation guide dependency or terminology audit.

## Run from the CARLOS repository

Set `FHIR_HOME` to the absolute path containing the prepared `.fhir` directory and `VALIDATOR_JAR` to the downloaded JAR. Adjust the paths for your data repositories.

```sh
java -Xmx1400m -Duser.home="$FHIR_HOME" -cp "$VALIDATOR_JAR" \
  scripts/VerifyNativeFormProfiles.java \
  docs/native-forms/fhir/native-layout.json \
  ../carlos-forms-rourke/rourke-2017/assets/questionnaire.json \
  ../carlos-forms/bc-ar-2020/assets/questionnaire.json
```

The script prints every issue and a summary per resource and profile. Errors, fatal issues and setup failures return a nonzero status. Review warnings and information, including missing narrative (`dom-6`), unverified language, MIME and local answer codes, and the CARLOS extension falling outside SDC's named open slices.

The validator treats the layout attachment as bytes. Run the CARLOS package checks separately to verify layout data, critical rendering markers, field bindings and workflow actions. Clinical behaviour, persistence and visual parity require application tests.
