# How-leaf template

Copy this for a new how leaf and remove the HTML comments. A how leaf sits under a requirements node
that has become a branch, and explains how the platform carries out that node's requirements.

```markdown
# Backward Adjustment

## Why

<!-- Which requirements in the parent this carries out, by name, and why the mechanism is worth -->
<!-- explaining: what a reader would get wrong, or break, without it. One short paragraph. -->
Carries out *Adjusted prices reflect every stored action* and *Nothing is shown as adjusted until it
has been adjusted* in [adjusted prices](README.md).

## How

<!-- The mechanism in prose: steps, data flow, which service and store do the work, when it runs, -->
<!-- what happens on failure, and why this design over the obvious alternative. -->
<!-- ### sub-headings are welcome for topics; they are not requirements. -->

### Factors
Each split or dividend becomes a multiplier applied to every raw price before its effective
date... (inferred)

### When it runs
After each night's price load succeeds, in the same scheduled job, so... (inferred)

## Non-goals

- **Something the mechanism deliberately doesn't do.** Why not.

## Open questions

- **Short label.** The question, with the options you can see.
```

## Notes

- No new requirements here. A rule the mechanism enforces that the parent doesn't state belongs in
  the parent.
- No file paths, class, table or column names, endpoints, env vars or tuning numbers. Describe the
  mechanism so it survives a refactor that keeps the same design.
- `(inferred)` goes at the end of each paragraph reconstructed from code.
