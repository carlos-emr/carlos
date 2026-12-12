# B17 independent review

Private integrated revision `1fb03da5a9f`. The original implementation verification included 978 scoped tests, 39 native BC tests and byte-identical WCB and Teleplan outputs. The reviewer reproduced the following findings against the compiled classes.

- Important. The history popup treats SQL NULL and an empty field as different. The saving rule regards them as equal. The popup can show a false history entry and render the null marker.
- Important. The comparison for unreadable phone data uses the assembled display value. Two different stored number and companion-field combinations can assemble the same text and hide a real change. Preserve both canonical comparisons and the independent raw components.
- Important. The WCB view changed the short unreadable home local-field fallback. The old local field removed hyphens. Serialized billing output can mask the view difference. Verify the actual form.

The private integrated change keeps the B12 non-phone copy method intact. The original implementer is verifying fix round 1.

## Scoped acceptance

All three findings addressed at `7b515210cad`. Independent re-review verified the 17 focused assertions, 78 total distinct passing tests, 39 native BC cases, four compiled JSPs and both exact serialized billing outputs. Ordered integration follows B16.
