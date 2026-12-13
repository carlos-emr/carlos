# Task B5 report

Implemented package `io.github.carlos_emr.carlos.phone.adapter`: XtnPhoneComposer, XtnPhoneParser, ContactPointPhoneComposer, CdsPhoneComposer, CdsPhoneParser (nested record CdsTyped), package-info. Tests: XtnPhoneUnitTest (9), ContactPointPhoneUnitTest (5), CdsPhoneUnitTest (10).

TDD: RED = tests written first; `mvn -o -q test -Dtest=...` failed with "cannot find symbol" compile errors in CdsPhoneUnitTest (classes missing). GREEN = the full test command (Phone*, adapter tests, PublicSourceCorrections*) exit 0, adapter surefire reports 24 tests, 0 failures; PhoneLibraryBoundaryUnitTest included and passing (adapters import HAPI only).

Design notes / concerns:
- No PhoneNumber changes needed; formatting reused via toString()/withoutExtension()/extension().
- CdsPhoneParser uses PhoneNumberParser.read(number, PHONE/CDS_IMPORT): "reads alone" = outcome NUMBER with non-empty areaCode(); seven digits alone is not a whole number (fall to join). Join is `area-exchange-number` (skipping blanks), e.g. 604 + 5551234 -> "604-5551234" (raw text for B23's intake to read; B23 should confirm it reads to +16045551234). With exchange: number is last 4 digits (CDS schema), matching CdsPhoneComponents.combine.
- XtnPhoneParser join: "+cc area local x ext"; extension appended only if some other part exists; "+" only with country code.
- If areaCode blank and number reads alone, number is the value.

## Fix report, round 1
- XtnPhoneParser: components 5 to 8 take over only when area code (6) or local number (7) is present; otherwise falls to component 12, then "". Tests added: country code only + c12, extension only + c12, country code only alone.
- CdsPhoneParser: exchange with a number that is not 4 digits (separators removed) gives empty value, partsDisagree true; CdsTyped Javadoc updated. Tests: exchange 555 + 5550142 (disagree), 555 + 0142 (joins to 604-555-0142).
- Command: mvn -o -q test -Dtest='XtnPhoneUnitTest,CdsPhoneUnitTest,ContactPointPhoneUnitTest,PhoneLibraryBoundaryUnitTest' -> exit 0; surefire: CdsPhoneUnitTest 12, ContactPointPhoneUnitTest 5, XtnPhoneUnitTest 12, 0 failures.
