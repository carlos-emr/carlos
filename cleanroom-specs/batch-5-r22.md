# Clean-Room Delta Specification — Track 1 Batch 5 (`r2.2`): `ConsultationFaxSubmissionInput`

- **Track / Batch:** Track 1, Batch `5` (`r2.2` Surgical Delta — PR 2)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Spring 7, Struts 7)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY `io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationFaxSubmissionInput` to eliminate a dead unread parameter field and declare all active record components in strict alphabetical order. All other Batch 5 `r2.1` classes (`ImagePDFCreator`, `ConsultationPDFCreator`, `ConsultationLetterAssembler`, `ConsultationFaxSubmissionService`, `ConsultationFax2Action`, `ConsultationPacketAssemblerService`, `ConsultationPacketPrint2Action`, and all Batch 5 tests) remain untouched.

---

## Scope & Purpose

This delta specification defines the exact immutable Java 25 `record` contract, parameter extraction behavior, security invariants, and acceptance criteria for `src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationFaxSubmissionInput.java`, consumed by untouched `ConsultationFaxSubmissionService`.

---

## External Contracts

### 1. Immutable Record & Component Surface

- **Package & Type:** `public record io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationFaxSubmissionInput`
- **Exact 15 Active Record Components (strictly alphabetical — zero dead/unused components; match exact accessor names called by untouched `ConsultationFaxSubmissionService`):**
  1. `String comments`
  2. `boolean coverpage`
  3. `String demographicNo`
  4. `List<String> faxRecipientFragments`
  5. `String from`
  6. `String method`
  7. `List<FaxRecipient> nativeCopies`
  8. `String note`
  9. `String recipient`
  10. Primary recipient fax component (`String`, matching `CoverPage.jsp` / `FaxJobParams` and untouched `ConsultationFaxSubmissionService`)
  11. `String reqIdAlias`
  12. `String requestId`
  13. Sender fax account component (`String`, matching `CoverPage.jsp` / `FaxJobParams` and untouched `ConsultationFaxSubmissionService`)
  14. `String sendersPhone`
  15. `String transType`
- **Public Methods:**
  - `public static ConsultationFaxSubmissionInput fromRequest(HttpServletRequest request)`
  - `public String effectiveCoverNote()`
  - `public String toString()`

---

## Behavioral Requirements

1. **Compact Constructor Normalization:**
   - Defensively copy `faxRecipientFragments` (`null` → `List.of()`, otherwise `List.copyOf(...)`) and `nativeCopies` (`null` → `List.of()`, otherwise `List.copyOf(...)`) so the record is deeply immutable for collection components.
2. **`fromRequest(HttpServletRequest request)`:**
   - Reads POST form parameters submitted by `WEB-INF/jsp/fax/CoverPage.jsp` directly from `request` (supporting `NoParameters` on `ConsultationFax2Action`):
     - `comments`: raw parameter `"comments"` coalesced from `null` to `""` (preserving internal whitespace/line breaks).
     - `coverpage`: `"true".equalsIgnoreCase(trimmed "coverpage")`.
     - `demographicNo`: trimmed `"demographicNo"` (`""` if null).
     - `faxRecipientFragments`: `request.getParameterValues("faxRecipients")` copied to an immutable list (`List.of()` if null).
     - `from`: trimmed `"from"` (`""` if null).
     - `method`: trimmed `"method"` (`""` if null).
     - `nativeCopies`: `List.copyOf(FaxCoverForm.nativeCopies(request))`.
     - `note`: raw parameter `"note"` coalesced from `null` to `""`.
     - `recipient`: trimmed `"recipient"` (`""` if null).
     - Primary recipient fax parameter (matching `CoverPage.jsp` / `FaxJobParams`): trimmed (`""` if null).
     - `reqIdAlias`: raw `request.getParameter("reqId")` (preserving `null` when absent so `ConsultationFaxSubmissionService` performs its anti-alias conflict check cleanly).
     - `requestId`: trimmed first non-blank of `"requestId"` then `"reqId"` (`""` if both blank/absent).
     - Sender fax account parameter (matching `CoverPage.jsp` / `FaxJobParams` with fallback to `"sendersFax"`): trimmed first non-blank (`""` if both blank/absent).
     - `sendersPhone`: trimmed `"sendersPhone"` (`""` if null).
     - `transType`: trimmed `"transType"` (`""` if null).
   - Do **NOT** read or store any dead/unused cover-page parameters.
3. **`effectiveCoverNote()`:**
   - Returns `note` when `note != null && !note.isBlank()`, otherwise returns `comments` (coalesced to `""` if null).
4. **PHI-Safe `toString()`:**
   - Returns a constant non-PHI placeholder (e.g., `"ConsultationFaxSubmissionInput[protected]"`) so logs or exception diagnostics can never leak patient numbers, fax numbers, recipient names, or clinical cover notes.

---

## Security & Privacy

1. **Zero PHI Exposure in `toString()`:** Overrides the default Java record `toString()` to prevent accidental logging of clinical comments, cover notes, patient IDs, or fax numbers.
2. **Anti-Alias Integrity:** Preserves `reqIdAlias` distinctly from coalesced `requestId` so `ConsultationFaxSubmissionService` rejects conflicting `reqId` / `requestId` parameters with `SecurityException`.
3. **Immutability:** All list components are defensively copied to unmodifiable lists.

---

## Acceptance Criteria

1. `ConsultationFaxSubmissionInput.java` compiles cleanly with untouched `ConsultationFaxSubmissionService.java` and `ConsultationFax2Action.java` under Java 25 (`mvn -B -ntp -o test-compile`).
2. Contains strictly the 15 active record components in alphabetical order, with zero dead/unused fields.
3. `Batch5CharacterizationTest` and `ConsultationFaxSubmit2ActionUnitTest` pass 100% offline, alongside a focused BDD unit test verifying `fromRequest`, alphabetical active fields, `effectiveCoverNote` fallback, immutable list copying, and PHI-safe `toString()`.
