# B20 independent review

The private integrated revision `c7b5b0bdb58` preserves B13's companion field handling, B17's joined views and B19's marked eForm inputs. The separate encoding fix is already approved.

- Important. Choosing another number on a partial form retains an untouched legacy marker. When a later partial form empties the selected number, deletion can revive that marker. Retain the untouched native value and suppress legacy fallback when an intentional clear would otherwise revive it.
- Important. The stale form comparison treats any submitted group marker without a checked box as a clear. Omitted or disabled controls can create a false difference. Use the effective legacy choice and the same omitted-control semantics as saving.

The original implementer owns the first behavioral fix round.
