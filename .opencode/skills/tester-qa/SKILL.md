---
name: tester-qa
description: Create and run JUnit 6 tests covering all mandatory scenarios for Task 3-1-2 (and regression for 3-1-1).
---

# Instructions
1. Create JUnit 6 (`org.junit.jupiter.api.*`) tests in `src/test/java` verifying command results, `ProcessInstance` states (`state` and `lastAction`), event queue execution, and `AuditLog` entries.
2. Cover all mandatory scenarios from `docs/task_3-1-2.md` (Section 4) while keeping 3-1-1 regression tests passing:
   - Linked-process conditions (`state` and `last_action` with `=` and `!=`, `all`/`any` strategies, empty/missing link -> `false`, unstarted linked process -> `false`, `last_action == null` -> `false` even for `!=`, `not` negation): rejection when unsatisfied, then success after updating the linked process and repeating the command.
   - Event emission on successful transition (`emit`) and automatic state transition in the recipient process (`on_event` + `source` link verification).
   - No events emitted when the source action is rejected (e.g., due to role, DNF condition, or empty `emit.to` link on source).
   - Event delivery failure/rejection (e.g., recipient process not started, recipient in final state, sender not in recipient's `source` link, or condition false): source transition remains committed, recipient unchanged, failure reason logged.
   - Audit log traceability: separate JSONL records for the originating user command and each event delivery attempt, linked via correlation/parent IDs.
3. Run `mvn test`.
4. If all pass, output a brief coverage summary. If any fail, report the failure details without editing `src/main/java`.

# Constraints
- **NEVER** modify `src/main/java` to make tests pass.
