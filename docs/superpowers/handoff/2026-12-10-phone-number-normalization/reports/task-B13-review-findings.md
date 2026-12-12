# B13 independent review

The review compared B12 `a3b74336482` with B13 `a62eadcf10a`. The topic has the same source at `fcb484731fd`. The reviewer found four Important discrepancies between the shared browser validator and the server form reader. Both spec compliance and code quality require fixes.

| Location on the reviewed revision | Finding |
| --- | --- |
| `carlosPhoneInput.js` line 263 | Typing an inline extension rewrites an occupied, unchanged separate Ext if the digits match. A legacy spelling can become a posted edit. Java leaves the matching occupied companion untouched. |
| `carlosPhoneInput.js` line 155 | The international-number path returns before it checks a recognized inline extension against a conflicting separate Ext. The browser allows a combination the server refuses. |
| `carlosPhoneInput.js` line 93 | The browser rejects a single unbroken ten-digit group with a leading opening parenthesis and a short trailing extension. Java form fix J accepts it. The parenthesis restriction applies to a different two-group case. |
| `carlosPhoneInput.js` line 41 | When a complete number is followed by 241 dashes the browser strips the suffix and accepts it. Java rejects the 251-character input. The browser must preserve the rejected input rather than silently accept different text. |

The reviewer verified keyboard Save on the Jasper-rendered specialist popup, the corrected retry, the type-specific marker, the five message bundles, the fixture hashes and the sixteen passing Maven tests. The test naming finding in `PhoneFormControlsPolicyUnitTest.java` line 83 is recorded in the ledger as minor (deferred).

## Round 1 re-review

The reviewer confirmed all four original findings were addressed by `37b91338499` (`a2fb78796b4` on the topic). The length guard also refused an international number with a domestic trunk zero and padding at 251 characters. The Java FORM route accepted both the plus and international access-prefix spellings under fix E. This new Important finding entered round 2.

## Round 2 re-review

The independent reviewer marked the international trunk-zero finding addressed at `8814e61c966` (`5f087c7923b` on the topic). Both prefix spellings reach Java unchanged. The review verified the domestic length boundaries, folded size cap, extension conflict and recovery. The fix introduced no further breakage. The only deferred item is the test-method naming Minor.
