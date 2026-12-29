# Offline validation of native form definitions

Use this optional release check to validate [the layout extension](native-layout.json) and [the CARLOS Questionnaire profile](native-questionnaire.json) against FHIR R4 4.0.1. The standalone runner then validates every supplied Questionnaire three times.

| Check | What the HL7 validator applies |
| --- | --- |
| R4 4.0.1 | The core rules and applicable declarations in the resource, including `meta.profile` |
| [SDC Advanced Rendering 4.0.0](https://hl7.org/fhir/uv/sdc/STU4/StructureDefinition-sdc-questionnaire-render.html) | The SDC rendering profile and its parent profiles |
| CARLOS 1.0.0 | The explicit versioned CARLOS profile, including the required layout and the SDC rendering-critical marker |

The runner requires exactly one `meta.profile` entry, `https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0`. This identifies the specification. `Questionnaire.version` identifies the independent clinical form release. Use the original release checker for archived definitions that predate this declaration. Keep the archived bytes unchanged.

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

The runner disables HL7 HTTP access and external terminology services. It reads the rendering profile, its parents and three related SDC extensions directly from the SDC package. The CARLOS differential references the version algorithm extension from `hl7.fhir.uv.extensions.r4#5.3.0-ballot-tc1`. The extension URL in a Questionnaire remains unversioned.

## Run from the CARLOS repository

Set `FHIR_HOME` to the absolute path containing the prepared `.fhir` directory and `VALIDATOR_JAR` to the downloaded JAR. Adjust the paths for your data repositories.

```sh
java -Xmx1400m -Duser.home="$FHIR_HOME" -cp "$VALIDATOR_JAR" \
  scripts/VerifyNativeFormProfiles.java \
  docs/native-forms/fhir/native-layout.json \
  ../carlos-forms-rourke/rourke-2017/assets/questionnaire.json \
  ../carlos-forms/bc-ar-2020/assets/questionnaire.json
```

Keep `native-questionnaire.json` beside `native-layout.json`. The first path selects the layout extension and the runner resolves the Questionnaire profile in that directory. Pass each primary and alternate Questionnaire as a separate argument. The two examples yield eight checks. For 67 resources, the two StructureDefinitions and the three checks per Questionnaire yield 203 results.

The script prints the issues and a summary for every completed check. Setup failures, unexpected profile declarations, errors and fatal issues cause a nonzero exit. Review warnings and information, including missing narratives (`dom-6`), unverified language tags, MIME types, local answer codes and the CARLOS extension falling outside SDC’s named open slices. Keep the raw diagnostics with the exact input checksums.

## Repeating groups

Since the first native form engine a page can also hold a repeating group (`type: group`, `repeats: true`) with questions as its children. Two rules of the profile changed for this:

| Rule | Before | Now |
| --- | --- | --- |
| `carlos-nq-4` | Every child of a page is a question | A child of a page is a question, or a repeating group with a label whose children are questions. Groups do not nest |
| `carlos-nq-5` | Options are coded choices | The same, also for a question inside a group |

This is an addition to profile 1.0.0. The rules allow everything that they allowed before, so every earlier definition stays valid, keeps its bytes and its digest, and needs no new declaration. A reader that only knows the earlier rules refuses a definition with a repeating group; it cannot misread one. `src/test/resources/native-forms/samples/packed/visit-check` is a complete example with a group of at most 20 rows, stated by the standard `questionnaire-maxOccurs` extension. `QuestionnaireProfileUnitTest` evaluates the rules of the profile for whole resources and compares them with the compiler. It does not replace the validation described here.

The validator treats the layout attachment as bytes. Run the CARLOS package checks separately to verify the decoded layout, critical rendering markers, field bindings and workflow actions. Clinical behaviour, persistence and visual parity require application tests.
