# Task 4 report (A3: batch header formats and line fees)

Status: DONE

## Implemented
- `assembleHeader1`: dob, province and pay program come from `BillingDemographicSummary.fromDemographic`; sex is "2" when it starts with "F", else "1". A null hc_type no longer throws (summary defaults it to "ON").
- `calcTotal` replaced by `calcAmounts` returning `private record BatchBillAmounts(List<BigDecimal> lineFees, BigDecimal total)`; same DAO calls and order, runs once per batch. GST lines are value + rounded GST; percentage lines get their clamped amount; a code not found gets `BillingMoney.zeroAmount()` and `addItems`' `requireBillingService` still throws.
- `addItems` takes `lineFees` and stores `lineFees.get(i)` at scale 2 HALF_UP. Return value stays `total.toString()`. No new throw path.

## Tests (BillingOnHeaderCreationServiceUnitTest)
Fixture dob split into year/month/day. Added: shouldStoreBillEntryFormats_whenCreatingBatchBill, shouldStoreSexCode_forChartSex (F/M/null), shouldUseHcpAndOntario_whenHcTypeIsNull, shouldStoreTwoLetterProvince_whenHcTypeIsLonger, shouldStoreGstInclusiveFee_whenServiceCodeIsGstFlagged, shouldStorePercentageLineFee_soLineFeesSumToTotal, shouldStoreClampedPercentageFee_whenLimitApplies. Missing-code refusal is pinned by the existing shouldThrowValidationAndNotPersist_whenServiceCodeMissingForItemCreation.

## RED
`mvn -B -ntp -q test -Dtest=BillingOnHeaderCreationServiceUnitTest ...`: 27 run, 8 failures, 1 error:
- dob: expected "19850605" but was "5"
- sex: expected "2" but was "F"; "1" but was "M"; "1" but was null
- province: expected "US" but was "US-AK"
- null hc_type: NPE at assembleHeader1 (`getHcType().equals`)
- GST fee: ["100.00"] vs ["105.00"]; percentage fees ["30.00","0.00"] vs ["30.00","15.00"] and ["30.00","10.00"]
All as the brief predicted (the brief's dob "05" differs only because the test uses day "5").

## GREEN
Full brief command (UnitTest, BillingOnHeaderCreationServiceIntegrationTest, BatchBillingSubmissionTransactionIntegrationTest, BatchBillingSubmissionServiceUnitTest): exit 0; surefire XML: 3, 27, 15, 1 tests, 0 failures/errors/skips. Keep tests included. `check-bdd-test-naming.sh` passed.

## Files
- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHeaderCreationService.java
- src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHeaderCreationServiceUnitTest.java

## Self-review / concerns
None. No PHI in messages. The percentage base for lines equals the sum of the GST-inclusive non-percentage lines, as before.
