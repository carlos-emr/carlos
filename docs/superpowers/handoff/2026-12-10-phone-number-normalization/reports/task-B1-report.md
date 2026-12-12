# Task B1 report
Status: DONE_WITH_CONCERNS. Commit on phone-normalization-release (not pushed).
Implemented: pom property libphonenumber.version=9.0.45 + dependency, dependencies-lock.json (via dependency-lock-maven-plugin:1.1.1:lock), phone/PhoneNumber.java, phone/package-info.java, PhoneNumberUnitTest (11 tests), PhoneLibraryBoundaryUnitTest (1).
RED: `mvn -q test -Dtest='PhoneNumberUnitTest,PhoneLibraryBoundaryUnitTest'` -> COMPILATION ERROR, cannot find symbol PhoneNumber (expected).
GREEN: same command -> Tests run: 12, Failures: 0 (first run had 2 real failures, fixed: non-NA rfc3966 lost the extension; blank toString must be "").
Also run: DependencyConvergenceUnitTest, ContainerApiPackagingUnitTest, SurefireIncludeCoverageUnitTest pass (9 tests); `mvn validate` BUILD SUCCESS (enforcer + lock check).
Concerns/decisions:
- Brief's `digits` examples for unreadable text ("604555123422" for `+16045551234;EXT=22`, `6045551234` for `+16045551234 `) omit the leading 1; I implemented "every ASCII digit" literally (1604555123422, 16045551234) and the tests assert that.
- +2505551234 must be shown as stored although the library parses its readable form back to the same E.164; the default readBack hook therefore also requires isPossibleNumber for non-NA numbers. Non-NA extension is appended as " ext. N" after the library's format of the number alone (the library emits " x22" for some regions).
- readBack for NA: extension of 7+ digits is "telephone-shaped" (covers the brief's 10- and 7-digit examples).
- Offline maven could not resolve the lock plugin; ran online. dependencies-lock.json diff is one entry (git sees it as binary).
- No coverage-floor / release-verification path bindings added (the brief's constraints say each task adds them; the brief for B1 lists no such files, left for controller).
