# Project Rules & Agent Workflow (MOPIS Task 3-1-2 — Interacting Processes)

## Environment & Stack
- **Runtime:** Native OpenCode v2 (`2.2.5+`) running directly on host OS with strict sandbox permissions (`opencode.jsonc`).
- **Stack:** Java 25 (OpenJDK), Maven (`pom.xml`), Jackson YAML/JSON, JUnit 6 (`org.junit.jupiter.api.*`).
- **Build:** `mvn clean compile`
- **Run Demo:** `mvn exec:java`
- **Test:** `mvn test`

## Domain & Architecture Rules
- **Source Requirements:** Always refer to `docs/task_3-1-2.md` (and `docs/task_3-1-1.md` for base rules) for exact behavior: named object `links`, linked-process predicates (`state`, `last_action`, `all`/`any` strategy), event emission (`emit`), event-driven transitions (`on_event`, `source`), FIFO in-memory event queue, and JSONL event audit logging.
- **Scope:** Extend the existing 3-1-1 engine without breaking backward compatibility. Demonstrate at least two interacting process instances (e.g., Order preparation + Customer verification, or Component inclusion + Supplier/Customer verification).
- **Decoupled Engine:** NEVER hardcode domain class names, link names, states, actions, event names, or scenario rules in Java code. Everything comes from YAML config files.
- **Core Patterns:**
  - `Type Object`: `ObjectClass`, `Param`, `Obj` (with named `links: Map<String, List<String>>`), `ClassRegistry`.
  - `Table-Driven FSM & Event Queue`: `StateMachine`, `ProcessInstance` (tracks `state` and `lastAction`), `Transition` (user action OR event-triggered), `EventMessage`, in-memory FIFO event queue in `ProcessEngine`.
  - `Interpreter & Strategy`: DNF condition tree (`Or`, `And`, `Not`, `ParamPredicate`, `ClassPredicate`, `LinkedProcessPredicate`, `Always`) + pluggable `Aggregate` strategy (`all`, `any`).
  - `Command & Log`: `ProcessService`, `Command` (`Start`, `Action`), `AuditLog` (`JsonLinesLog`, `MemoryLog`).
- **Mandatory Logging (Task 3-1-1 Section 2.4 & Task 3-1-2 Section 2):** Every external command (`start`, `action`) AND every event delivery attempt (accepted, rejected, or errored) must write a distinct JSONL record via `AuditLog` (`logs/audit.jsonl`), linking events to their triggering command/event ID and leaving state unchanged on failure. Do NOT add third-party logging frameworks (no SLF4J/Logback).

## Security & Operational Constraints
- Never read, print, or modify `.env` files or files outside the project root directory.
- Do not modify `opencode.jsonc` or `pom.xml` without explicit user approval.
- Follow standard Maven layout (`src/main/java`, `src/test/java`).
- Execute only ONE subagent stage per turn when instructed, strictly following `.opencode/skills/<role>/SKILL.md`.
