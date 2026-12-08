# AI Tool Usage Documentation

## 1. Overview

This document describes how AI tools were used during the development of LicenseGraph. It records the tools used, their purposes, representative prompts, how we identify AI-assisted code, and the associated token usage.

The team used AI tools to support development and problem-solving. The team made implementation decisions, reviewed AI suggestions, and remains responsible for the final implementation.

## 2. AI Tools Used

The team used **ChatGPT and Claude** as programming assistants during development.

Their use included:

- **Project planning and workflow:** Outlining the high-level project structure, identifying module responsibilities, and dividing implementation tasks so team members could work independently with minimal overlap and fewer potential merge conflicts.
- **Interface and integration planning:** Establishing shared method signatures, parameter types, return types, and expected behavior between modules so that team members could implement their respective components against consistent interfaces.
- **Implementation assistance:** Helping with repetitive code and routine implementation patterns while following the project's requirements and existing code structure.
- **Design reasoning:** Exploring implementation approaches, considering design trade-offs, and reasoning about interactions and dependencies between modules.
- **Technical understanding:** Explaining unfamiliar APIs, programming concepts, and potential edge cases to support implementation decisions.

## 3. Representative Prompts

The following examples illustrate the types of prompts used during development. They are representative examples, not a complete transcript of actual interactions.

**Project planning and division of work**
- "Help outline the high-level architecture of this project and identify the responsibilities of each module."
- "Suggest a division of implementation tasks so team members can work independently with minimal overlap and fewer merge conflicts."
- "Identify dependencies between modules and suggest an implementation order that supports parallel development."

**Shared interfaces and integration**
- "Help define the interfaces between these modules, including method signatures, parameter types, return types, and expected behavior."
- "Review these proposed interfaces for consistency so that modules agree on the same arguments and return types."
- "Identify assumptions between modules that should be agreed upon before implementation begins."

**Design reasoning and technical understanding**
- "Explain the trade-offs between these implementation approaches and how they affect the other modules."
- "What edge cases should be considered when implementing this functionality?"

## 4. Identification of AI-Assisted Code

AI-generated or AI-assisted code, including test code, is identified in the relevant source files using comments such as:

```java
/**
 * AI-assisted:
 */
```

This marker is used for code generated or materially assisted by an AI tool, including code subsequently edited manually. The team reviews the resulting code and remains responsible for its correctness and integration.

## 5. Token Usage

The table below records token usage for both tools during the project development period.

| AI tool | Total token usage |
|---|---|
| ChatGPT | ~730K |
| Claude | ~1119K |
| **Combined total** | ~1849K |

### Usage by team member

| Team member | Module | AI tool | Token usage |
|---|---|---|---|
| Abhishek Saxena | B. Asset Registry, Persistence and Conflict Checks | Claude | ~449K |
| Progga Paromita Dutta | D. Use Decisions and Audit Log | ChatGPT (OpenAI) | ~370K |
| Srishti Singh | C. Lineage Graph Engine | Claude | ~470K |
| Yeshitha Bhuvanesh | A. Policy Registry and Use Rules | ChatGPT (OpenAI) | ~360K |
| Riley Tang | E. Platform and Security | Claude | 200k |

### T4 Module A, December 1 to 7, 2026

Yeshitha used ChatGPT in several sessions.

The sessions added the client program, policy validation, the policy API tests and the Module A partitions document. AI-assisted code is identified with `AI-assisted:` comments.

### T4 Module C, December 1 to 7, 2026

Srishti used Claude in several chat sessions.

The sessions added the impact analysis endpoint (Operation 5), the `findConflicts` method for Module D, the impact tests, and the Module C partitions document. Every class written with Claude starts its Javadoc with `AI-assisted:`.

### T4 Module D, December 1 to 7, 2026

Progga used ChatGPT during several sessions.

The sessions added hypothetical policy replacement evaluation (D10), the compliance report endpoint (Operation 6), ancestry and effective restrictions, attribution paths, decision history, and integration with Module C's findConflicts method.

ChatGPT also assisted with unit, controller, and HTTP integration tests, debugging JSON serialization issues, fixing Checkstyle and PMD findings, and preparing Module D's testing partitions documentation. AI-assisted code is identified with AI-assisted: comments.

The existing team table records approximately 370K ChatGPT tokens for Progga. 
### T4 Module E, December 3, 2026

Riley used Cursor with Grok in two sessions.

The first session added the Dockerfile, GitHub Actions workflow, deployment, mentor, release, and partition docs, the Postman collection, `OperationsSecurityApiTest`, `ApiTestBase.asClient`, the Cloud Run port binding, and the README sections for instances and CI.

The second session switched the image build to Maven with Java 17, added `com.google.cloud.sql:postgres-socket-factory` 1.31.0, rewrote the Cloud SQL URL in `docs/deploy.md` to the Java connector form, mapped `NoResourceFoundException` to 404, and made Checkstyle warnings, PMD, and the 80% JaCoCo gate fail `mvn verify`. The PMD ruleset matches Module B's branch. `pom.xml` is shared with Abhi.

No token count is available from either Cursor session, so none is entered here.

### T4 Module E, December 3, 2026, third session

The same Cursor session added `serialVersionUID` on the six shared API exceptions, suppressed PMD `UseUtilityClass` on `LicenseGraphApplication` because Spring instantiates it, allowed the abbreviation `UID` in Checkstyle so that field name is legal, and documented the live Cloud Run URL, rollback, budget, and cleanup. No token count is available, so none is entered.

A later Cursor session on the same day fast-forwarded this branch onto `main` after Modules C and D merged, removed the skip in `OperationsSecurityApiTest`, and cleared the PMD findings that blocked `mvn verify` (empty JPA constructors, preserved exception causes, `Deque` instead of a `LinkedList` variable, and a static label method on `LineageResponses`). Abhi's open branch still owns the deeper asset integrity classification. The same session redeployed Cloud Run revision `licensegraph-00004-4xv` from commit `9290610`. No token count is available, so none is entered.

### T4 Module E, December 4, 2026

Riley used Cursor with Grok to merge `main` into this branch after pull requests 16, 20, and 22 landed. The merge keeps `clientId` on `outcomeAfterChange`, Abhi's unique-constraint classification and NUL rejection, and the Module E quality gates. No token count is available, so none is entered.
