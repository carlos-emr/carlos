# B17 BC billing, extension display and the history popup

Base commit 2c8cd7b360d45a95d40cae268087e5a39978b860. Worktree /workspace/work/phone-b17 on local/phone-normalization-b17.

## Changes

- Both WCB form populations split the home or work field used by that form. Stored and legacy whole North American numbers supply area and local parts. WCB and Teleplan encode the separate fixed-width form boxes in their existing positions. A non-North-American number has two empty boxes. Each encoder pads them with zeros. Legacy free text retains the old digit split and a short or missing value retains its exact fallback, including null.
- Patient and contact displays use the number object's inline extension first. The separate extension remains available to the editor. The Master Record, prevention report, chart PDF, contact editor, consultant conversion and demographic manager preserve their historical separators for unrecognised text. The popup recognizes stored and legacy spellings and compares nonnumbers as text. The encounter panel retains the full number. The reminder substitutes a blank for the native null clinic phone. Search results display the getter's text.
- The demographic work-phone read audit omits its former patient and phone content. Teleplan's note serializer no longer traces each character of a note into the debug logger. The two retired raw expressions in PreventionReporting.jsp lower its JSP encoding baseline by two.

## TDD evidence

The scratch runner compiled the modified tests with production sources at the base and used JUnit Platform 6.1.3 with the locally cached Maven test classpath. The first run exposed two test-harness issues (a DAO overload and a redundant static audit mock). Correcting them left 14 failures in 32 invocations before implementing B17. The red output covered canonical BC parts, international numbers, inline extensions, both contact conversions, chart PDF, history comparison and spelling, the old joined manager output, and failure at the null-clinic substitution. The contact panel needed an active servlet request in its fixture; later regression evidence verifies its real item title. The JSP source guard used in the initial red run was replaced with rendered assertions against the real Master Record and prevention JSPs.

Commands: source /workspace/.onboarding/activate.sh, then python3 /workspace/work/b17-test-red.py. Logs /workspace/work/b17-focused-red.log and /workspace/work/b17-focused-red-2.log.

Independent fixture capture: python3 /workspace/work/b17-bytes.py base, with unchanged Note1 classes compiled from the base in /workspace/work/b17-red-classes. The fixtures contain only synthetic data. File hashes are in /workspace/work/b17-baseline-bytes.log. The records are 426 bytes each. Their worker and employer telephone fields begin at zero-based byte offsets 208 and 269 respectively and are ten bytes wide.

## Release evidence ownership

The controller confirmed the binding B1–B9 ruling assigning per-source coverage floors and release path bindings to B30. The CDS crosswalk check passed for all 407 fields with /workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check (/workspace/work/b17-cds-crosswalk.log).

A cold preparatory compile overlapped implementation and read two different revisions of the contact helper, then reported a private-access error. I forced all touched sources through the subsequent Maven lifecycle in one revision. The scratch smoke initially found missing DemographicCustDao fixture beans in the BC correction and prevention tests. Relative JSP discovery had also found the controller's baseline checkout; the smoke now sets basedir explicitly and Maven resolves the module itself. The first smoke was diagnostic. All final behavior counts below come from Maven Surefire.

## Green verification

- /workspace/work/b17-mvn reads onboarding's Maven settings and local dependency repository. Steps used offline mode, one test fork, -Dmaven.test.failure.ignore=false, -XX:ActiveProcessorCount=2 and a 1500 MiB heap. The 62 fully qualified selections by simple class name are in /workspace/work/b17-selectors.
- read -r suites < /workspace/work/b17-selectors; /workspace/work/b17-mvn "-Dtest=$suites" -Dtest.jvmArgs=-Xmx1500m test passed 978/978, zero failures, errors and skips. All 62 selected suites produced Surefire XML. The 44 existing WCB/Teleplan suites account for 699 tests, unchanged. The run compiled 514 Java sources and 74 test sources and passed process-sources/Checkstyle. Supporting test class files from the reference checkout were copied into the private test target to shorten the cold compilation; every selected class, the BC native suite and test classes differing from the base were excluded from the copy and compiled from this worktree. Log /workspace/work/b17-green.log. Clean H2 coverage /workspace/work/b17-h2-jacoco.exec.
- The real Master Record JSP suite passed 7/7 including preservation of the visible extension box. The prevention JSP ran on embedded Tomcat and passed, including home and work. The popup passed all ten archive tests, the PDF printed the joined home and work lines, and the contact editor, consultant projection, manager, encounter title and reminder all passed. MiscPhonePartsUnitTest passed 5/5, exercising both real form layouts with independent home and work and both real note serializers. The updated output-encoding inventory passed its six tests.
- python3 /workspace/work/b17-bytes.py green compared the entirety of each candidate file to its baseline binary fixture, taking the new stored extension-bearing phone through the same encoders. Both 426-byte comparisons succeeded. SHA-256 for WCB is 3e9ce10dede0fc6380a4f948e1d38d06919d5095b2ac442c14faaca63c062197 and for Teleplan is 95b65f0e6ac3bc1f2c0b175f60d3f256756bb065ad48b6c8528e2d222a2c9a29. Log /workspace/work/b17-green-bytes.log.
- Fresh Maven jspc 5.0.0 with the project's Jasper profile successfully generated and compiled all four requested translation units from an empty private target/jspc: PreventionReporting.jsp, edit.jsp, edit-view.jsp and demographicsearchresults.jsp. Command /workspace/work/b17-mvn -f .b17-jasper.xml -Pjspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc. The temporary POM was the project POM with an include list limiting this validation to the affected pages; it is preserved at /workspace/work/b17-jasper-pom.xml. Jasper reported four pages and zero errors. Log /workspace/work/b17-jasper.log.

- Native BC validation sourced /workspace/.onboarding/activate.sh and /workspace/work/b17-db-maven-env and ran /workspace/work/b17-mvn -Dtest=LegacyBcTeleplanExportMariaDbIntegrationTest -Dtest.jvmArgs=-Xmx1500m jacoco:prepare-agent surefire:test. MariaDB 11.8.8 on a dedicated 32 KiB-page server, fresh Flyway BC database: 39 run, 0 failures, 0 errors, 0 skips (the task cited the older 30-test floor). Log /workspace/work/b17-native.log. This brings the full verified selection to 1,017 passing invocations, including 738 unchanged WCB/Teleplan invocations.
- The committed revision is 0b82b20cba82b2719d90722f31a4e159cf8c2873, subject “fix: take billing parts and joined extensions from the phone object”. The combined JaCoCo execution data, targeted XML and both selector files are in /workspace/work/b17-coverage-0b82b20cba82b2719d90722f31a4e159cf8c2873. All 14 changed Java production files had executed lines. The XML SHA-256 is a619c2f61f63eb24553beed48bd1e0f58cb2db2c0c9b45e6e4892d27272e377a and the .exec SHA-256 is 596352084bd83d5b650f67f5d5c01839a0ed5e759a09866f93b87f928b7d71f5. /workspace/work/b17-capture-coverage produced the XML from the measured class files.

## Self-review

Reviewed the complete staged change, including the new tests. The view continues to read the home phone and correction continues to read the work phone. The date uses of Misc.cleanNumber remain intact. Both legacy note builders still consume split fields without changing their widths or shifting later columns. Unrecognised values preserve their site-specific display rules and a separate extension is never written by the display path. The relevant JSPs still encode their output. The manual crosswalk and git whitespace checks passed, and the committed worktree is clean.

## Changed files

- src/main/java/io/github/carlos_emr/Misc.java
- src/main/java/io/github/carlos_emr/carlos/appt/AppointmentMailer.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/MSP/WcbSb.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/Teleplan/WCBTeleplanSubmission.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/administration/TeleplanCorrectionActionWCB2Action.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/administration/TeleplanCorrectionFormWCB.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/ViewWCB2Action.java
- src/main/java/io/github/carlos_emr/carlos/casemgmt/print/OscarChartPrinter.java
- src/main/java/io/github/carlos_emr/carlos/commn/model/ProfessionalSpecialist.java
- src/main/java/io/github/carlos_emr/carlos/commn/web/Demographic2Action.java
- src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayContacts2Action.java
- src/main/java/io/github/carlos_emr/carlos/managers/DemographicManagerImpl.java
- src/main/java/io/github/carlos_emr/carlos/phone/PhoneNumber.java
- src/main/java/io/github/carlos_emr/carlos/utility/DemographicContactCreator.java
- src/main/webapp/WEB-INF/jsp/demographic/demographicsearchresults.jsp
- src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp
- src/main/webapp/WEB-INF/jsp/prevention/PreventionReporting.jsp
- src/test/java/io/github/carlos_emr/MiscPhonePartsUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/casemgmt/print/OscarChartPrinterBlankFieldsUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/commn/web/Demographic2ActionAddressPhoneHistoryUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/demographic/MasterRecordEditPageJspIntegrationTest.java
- src/test/java/io/github/carlos_emr/carlos/managers/DemographicManagerUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/phone/PhoneExtensionJoinUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/prevention/PreventionReportPhoneJspIntegrationTest.java
- src/test/java/io/github/carlos_emr/carlos/utility/DemographicContactCreatorSpecialistConversionUnitTest.java
- src/test/resources/policy/jsp-raw-scriptlet-baseline.txt
