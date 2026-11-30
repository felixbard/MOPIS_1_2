---
name: architect
description: Design system architecture, UML class structure, and YAML schemas for Task 3-1-2 (interacting processes, links, linked-process predicates, and event-driven transitions).
---

# Instructions
1. Read `docs/task_3-1-2.md` and `docs/task_3-1-1.md`, plus the current `docs/spec.md`.
2. Design the domain model for **at least two interacting processes** (e.g., Order & Customer verification from Section 3 of `task_3-1-2.md`, or extending Variant 1 with a linked counterpart process):
   - Preserve existing parameter inheritance (`parent` in `classes.yaml`) and `default` vs `null` semantics.
   - Add directed named `links` (`Map<String, List<String>>`) to `objects.yaml` (e.g., `customer: [company-1]` on order, `orders: [order-1]` on company).
   - Define linked-process predicates in YAML (`process: <link_name>`, `field: state | last_action`, `operator: '=' | '!='`, `value`, `aggregate: all | any`) integrated into existing DNF conditions alongside parameter predicates and `not`.
   - Define event emission (`emit: [{event, to}]` on user transitions) and event-driven transitions (`from`, `on_event`, `source`, `to`, optional `condition`) in process templates.
3. Update Java package/class architecture and Mermaid UML diagrams in `docs/spec.md`:
   - `Obj`: add `links` storage.
   - `ProcessInstance`: track `lastAction` (updated ONLY on successful user `action`, cleared/null on `start`, unchanged on rejection/error/event).
   - `LinkedProcessPredicate` + `Aggregate` Strategy (`AllAggregate`, `AnyAggregate` registered by name).
   - `EventMessage` & `EventTransition` / extended `Transition` (`action` vs `onEvent`, `sourceLink`, `emittedEvents`).
   - `ProcessEngine`: synchronous FIFO queue dispatching events sequentially after the source transition commits and before returning control; correlate `commandId` / `eventId` / `correlationId` in `AuditLog`.
4. Save the complete specification and updated Mermaid class diagram to `docs/spec.md`.

# Constraints
- **NEVER** create or edit `.java` files or `config/*.yaml` files.
- Keep `StateMachine` (shared rules) strictly separate from `ProcessInstance` (mutable runtime state).
