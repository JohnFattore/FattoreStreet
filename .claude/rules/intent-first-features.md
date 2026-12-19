# Intent First for New Features

Before writing code for a new feature, or for a change to what the app shows or must do, run the `intent` skill without being asked. Update or add the matching requirement in `intent/` first, in the same branch, so the two land together. This carries out *Intent is decided before code* in `intent/principles.md`, which says why.

If the change would contradict an existing requirement or principle, stop and tell the user which one it breaks.

Skip it for a bug fix that restores behavior a requirement already describes, a refactor, tests, styling, dependency or tooling changes, docs-only changes, or when the user says to skip intent.
