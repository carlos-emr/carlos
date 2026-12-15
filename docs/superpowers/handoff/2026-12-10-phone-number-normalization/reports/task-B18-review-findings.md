# B18 independent review

The original 308 Java and 55 browser results cover the intended search paths. Review the following on the private integration `14f9da9f3f5`.

- Important. Exact lookup applies extension matching before folding spacing. A number with extra spaces after the extension label can find a different, longer base number. Exercise the same parser spacing in entered and stored forms.
- Important. Exact patient lookup ignores separately stored home and work extensions. Respect native field keys and inline precedence.
- Important. Publicly forwarded optional equality selectors and the direct count/page DAO can throw on NULL. Keep the all-absent guard.
- Important. The combined directory still searches specialist surnames in an explicit phone mode. An empty phone mode can return all specialists. Exercise the actual action and both DAOs.

The original implementer owns fix round 1.
