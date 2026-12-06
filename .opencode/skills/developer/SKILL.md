---
name: developer
description: Implement interacting processes, object links, linked-process predicates, event queue, and YAML configs per docs/spec.md for Task 3-1-2.
---

# Instructions
1. Read `docs/spec.md` and `docs/task_3-1-2.md`.
2. Extend YAML config loading (`classes.yaml`, `objects.yaml`, `users.yaml`, and multiple process template YAMLs):
   - Parse directed `links` on `Obj` (missing `links` defaults to empty map).
   - Parse `LinkedProcessPredicate` (`process`, `field` = `state` | `last_action`, `operator` = `=` | `!=`, `value`, `aggregate` = `all` | `any`). Throw a clear error on unsupported `aggregate` names.
   - Parse `emit` blocks on transitions and `on_event` + `source` transitions in process templates.
3. Implement `LinkedProcessPredicate` and pluggable `Aggregate` strategies:
   - Evaluate each target object ID in `obj.links[process]`.
   - If target process is not started -> `false`.
   - If `field == last_action` and target `lastAction == null` -> `false` (even for `!=`).
   - If link is missing or empty -> entire predicate is `false` (even with `all`), before applying outer `not`.
4. Implement Event Emission & FIFO Delivery in `ProcessEngine`:
   - Track `lastAction` on `ProcessInstance` (updated ONLY on successful user `action`; NOT updated on `start`, rejection, error, or `on_event`).
   - If a user transition has `emit`, verify that each `emit.to` link exists and is non-empty on the source object BEFORE committing the transition; if missing/empty, reject the source transition with no state change and no events.
   - After committing a source transition, enqueue one `EventMessage` per recipient ID in `sourceObj.links[emit.to]`.
   - Process the FIFO event queue sequentially until empty before the next external command:
     - Check recipient process exists and is not in a final state.
     - Check `sourceObj.id` is present in `recipientObj.links[transition.source]`.
     - Evaluate optional DNF `condition` against the recipient object.
     - Exactly 1 matching event transition -> execute transition (and enqueue any chained `emit` events); 0 -> `rejected`; >1 -> `error`.
     - Recipient failure/rejection never rolls back the source transition and does not emit new events.
5. Extend `AuditLog` (`logs/audit.jsonl`) to record every command AND every event delivery attempt separately, including event name, source, recipient, `state_before`, `state_after`, `result`, `reason`, and IDs linking the event to its originating command/event.
6. Create YAML configs and update `ru.etu.mopis.Main` to demonstrate the full interacting scenario from Section 3 of `task_3-1-2.md`.
7. Run `mvn clean compile` to verify zero errors.

# Constraints
- **NEVER** hardcode domain class names, link names, event names, states, or actions in `src/main/java`.
- Do not write tests (handled by `tester-qa`).
