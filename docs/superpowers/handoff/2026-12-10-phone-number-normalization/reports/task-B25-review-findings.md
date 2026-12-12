# B25 independent review

Corrected fixture revision `7873330a249` passed both provincial native suites. Independent review reproduced two issues against the compiled conversion classes.

- Important. Archive verification removes every parenthesized zero in an international value. The reader treats only the one at the prescribed position as a trunk prefix. A second significant zero can make a successful dry-run forecast fail during conversion. Use the reader's positional rule and verify native dry-run and conversion parity.
- Important. The seven-digit count includes refused values with an explicit international prefix. Formatting can alter the result. Count the reader's actual incomplete domestic candidates, including the existing reserved and fax cases.

The original implementer has reproduced one native failure and one native error. Fix round 1 is underway.

## Scoped acceptance

All findings addressed at `8d97f4ab96b`. Independent re-review verified the shared positional normalization, native BC red/green, both full 34-case native runs, packet restoration and the B26 note-payload seam. Ordered integration remains.
