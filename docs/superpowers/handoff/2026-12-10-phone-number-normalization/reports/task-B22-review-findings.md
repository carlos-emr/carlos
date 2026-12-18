# B22 independent review

Reviewed `538d19d29b1..4234e2e506e`. The final Maven reports recorded 300 passing tests. The combined ADT and MFN verification passed seven database-backed cases, including two H2 persistence tests. The independent DHIR encode verified that its shipped-profile envelope contains the joined home telecom and preference rank.

1. The actual prescription QR path reads the demographic without its separate home extension. A focused encode/decode probe reproduced the missing XTN-12 value with an otherwise correct canonical home number. The QR lookup and `OmpO09Builder` must supply the joined number and respect an inline extension.
2. Independent REST and SOAP probes reproduced an old edge preference mark in the directly copied entity getter. The binding output rule covers these interfaces. Suppress the marker in output while preserving the unchanged native value and preference in an ordinary chart update.
