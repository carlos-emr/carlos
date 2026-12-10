# Task 21 report (E3, OBEC end date across February)

Implemented: `DateUtils.NextDay(int,int,int,int)` body replaced with
`LocalDate.of(year, month, day).plusDays(Math.max(0, numDays))`, unpadded y-M-d output. 3-arg NextDay,
Obec2Action and the dead PMmodule copy untouched. New `DateUtilsNextDayUnitTest` (6 tests per brief).

## Caller audit (4-arg NextDay in src/main, incl. JSPs/other packages)
- `report/pageUtil/Obec2Action.java:130` is the ONLY caller. Its parts come from `LocalDate.parse(startDate)` (validated,
  rejects bad month/day with INPUT), numDays is checked 1..MAX_NUM_DAYS beforehand. So no day/month the old code
  tolerated, and no raw user-typed parts, can reach it.
- Other `NextDay(` hits are the 3-arg overload: `RptViewAllQueryByExamples2Action:81-82`, `obec.jsp:81` (unchanged);
  `PMmodule/utility/DateUtils.java` is the unchanged dead copy.

## TDD
RED: `mvn ... -Dtest=DateUtilsNextDayUnitTest` -> Tests run: 6, Failures: 3 (March-28 January test, 28-Feb test,
exhaustive loop at 2026-01-01 + 86 days): `expected: "2026-3-28" but was: "2026-2-28"`. As predicted.
GREEN: brief's full command (DateUtilsNextDayUnitTest, DateUtilsDayDifferenceUnitTest, Obec2ActionMethodGuardUnitTest,
ObecData*UnitTest) exit 0, no failures (an expected logged ERROR from an ObecData filename-collision test is test output).
`check-bdd-test-naming.sh` passed.

Files: src/main/.../util/DateUtils.java, src/test/.../util/DateUtilsNextDayUnitTest.java.
Concerns: none.
