---
name: debugger
description: Diagnose build or test failures and fix bugs in the interacting process engine, event queue, or configs.
---

# Instructions
1. Analyze `mvn test` logs and stack traces.
2. Cross-check actual behavior against `docs/spec.md`, `docs/task_3-1-2.md`, and `docs/task_3-1-1.md`:
   - Linked-process predicate edge cases (unstarted process, `lastAction == null` with `!=`, empty/missing link with `all`, `not` precedence).
   - `lastAction` lifecycle (set only on successful user `action`, untouched by `on_event` or rejections).
   - Pre-commit validation of `emit.to` link on source vs post-commit delivery failures on recipients.
   - FIFO event ordering, `source` link check on recipient, ambiguity (`>1` matching event transitions -> `error`), and JSONL correlation fields.
3. Apply the minimal fix required.
4. Re-run the failing test: `mvn test -Dtest=<TestClassName>`.
5. Report the root cause and fix so `tester-qa` can run full regression tests.
