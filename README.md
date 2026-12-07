# <span style="color:hsl(3,80%,58%)">Learning Camunda — BPMN Workflow Orchestration</span>

<img src="image/camunda-logo.png" alt="Camunda" width="110"/>

A Spring Boot project for learning the **Camunda 7 BPM platform**: an embedded BPMN 2.0
workflow engine driving ~20 hand-built process models that exercise every major BPMN
construct — tasks, gateways, events, subprocesses, listeners, async continuations and DMN
decision tables.

---

<a id="table-of-contents"></a>
## <span style="color:hsl(141,80%,58%)"><a name="h-00-table-of-contents"><img src="images/icons/heading/README/00-table-of-contents.svg" height="36" align="middle" alt="Table of contents"></a></span>

1. 🔀 [What is a workflow engine?](#1-what-is-a-workflow-engine)
2. 🔀 [BPMN 2.0 in five minutes](#2-bpmn-20-in-five-minutes)
3. 🔀 [Camunda 7 architecture](#3-camunda-7-architecture)
4. 🔀 [Camunda 7 vs Camunda 8 (Zeebe)](#4-camunda-7-vs-camunda-8-zeebe)
5. 🤖 [Process models in this repo](#5-process-models-in-this-repo)
6. 🧵 [Java delegates, listeners & async continuations](#6-java-delegates-listeners--async-continuations)
7. 🚀 [Running the project](#7-running-the-project)
8. 🔀 [The Camunda webapps](#8-the-camunda-webapps)
9. 🔹 [DMN decision tables](#9-dmn-decision-tables)
10. ⚠️ [Best practices & gotchas](#10-best-practices--gotchas)
11. 🚀 [Camunda 8 module](#11-camunda-8-module-camunda-8)
12. 🏷️ [End-of-life warning & migration](#12-end-of-life-warning--migration)
13. 📚 [Further reading](#13-further-reading)

---

<a id="1-what-is-a-workflow-engine"></a>
## <span style="color:hsl(278,80%,58%)">1. 🔀 <a name="h-01-what-is-a-workflow-engine"><img src="images/icons/heading/README/01-what-is-a-workflow-engine.svg" height="36" align="middle" alt="What is a workflow engine?"></a></span>

Long-running business processes — a leave request, a loan approval, an order fulfilment —
span hours to months, mix automated steps with human decisions, and must survive restarts.
Encoding that as `if/else` + scheduled jobs + status columns scatters the process across the
codebase where nobody can see it.

A **workflow engine** makes the process a first-class, executable artifact:

<ul>

- the process is drawn as a **BPMN diagram** — the same picture business and engineering read
- the engine **persists state** at every wait point (user task, timer, message) — a crash resumes exactly where it stopped
- history of every step is recorded — audit for free
- retries, timeouts, escalations, compensation are declarative diagram elements, not bespoke code

</ul>

```mermaid
flowchart LR
    A[BPMN model<br/>*.bpmn XML] -->|deployed| E[Camunda engine]
    E -->|state at each wait point| DB[(MySQL)]
    E -->|Java delegates| C[Your Spring beans]
    H[Humans] -->|Tasklist UI / REST| E
    O[Operators] -->|Cockpit UI| E
```

<a id="2-bpmn-20-in-five-minutes"></a>
## <span style="color:hsl(56,80%,50%)">2. 🔀 <a name="h-02-bpmn-2-0-in-five-minutes"><img src="images/icons/heading/README/02-bpmn-2-0-in-five-minutes.svg" height="36" align="middle" alt="BPMN 2.0 in five minutes"></a></span>

BPMN 2.0 is an ISO-standard graphical notation **and** execution semantics — the XML behind
the diagram is what the engine runs. Element families this repo covers:

| Family                    | Elements                                                         | Meaning               |
|---------------------------|------------------------------------------------------------------|-----------------------|
| **Events** (circles)      | start, end, timer, message, signal, conditional, boundary, error | Something *happens*   |
| **Tasks** (rounded boxes) | service, user, manual, script, business-rule, send/receive       | Work gets *done*      |
| **Gateways** (diamonds)   | exclusive (XOR), parallel (AND), inclusive (OR), event-based     | Flow *decides*        |
| **Subprocesses**          | embedded, call activity                                          | Composition & scoping |
| **Flows**                 | sequence flow (+ condition expressions)                          | Ordering              |

Most of them in one small process — a message start event, a weekly timer, a task, an exclusive
gateway with two outgoing flows, a send task fed by a data object, and an end event:

<p align="center">
  <img src="image/bpmn-process-normal-flow.svg" alt="BPMN process: message start event, timer event, task, exclusive gateway, send task with a data object input, end event" width="620"/>
</p>

<p align="center"><sub>Diagram: <a href="https://commons.wikimedia.org/wiki/File:BPMN-AProcesswithNormalFlow.svg">BPMN-AProcesswithNormalFlow.svg</a>, Wikimedia Commons, public domain.</sub></p>

Gateway semantics — the part everyone confuses:

```mermaid
flowchart LR
    subgraph "Exclusive XOR — exactly one path"
        X{X} -->|cond A| XA[A]
        X -->|else| XB[B]
    end
    subgraph "Parallel AND — all paths, join waits for all"
        P{+} --> PA[A]
        P --> PB[B]
    end
    subgraph "Inclusive OR — every true condition, join waits for the activated ones"
        I{O} -->|cond A| IA[A]
        I -->|cond B| IB[B]
    end
```

The **event-based gateway** is different again: it routes on *whichever event fires first*
(e.g. reply message vs 10-minute timer) — a race, not a condition.

<a id="3-camunda-7-architecture"></a>
## <span style="color:hsl(193,80%,58%)">3. 🔀 <a name="h-03-camunda-7-architecture"><img src="images/icons/heading/README/03-camunda-7-architecture.svg" height="36" align="middle" alt="Camunda 7 architecture"></a></span>

Camunda 7 is an **embedded engine**: it runs inside this Spring Boot app's JVM and stores
all state in a relational database (MySQL here).

```mermaid
flowchart TD
    subgraph "Spring Boot app (this repo)"
        REST[Camunda REST API<br/>/engine-rest] --> ENG
        WEB[Webapps: Cockpit, Tasklist, Admin] --> ENG
        ENG[Process engine] --> JE[Job executor<br/>async continuations, timers]
        ENG --> DEL[JavaDelegate beans<br/>tasks/*.java]
    end
    ENG --> DB[(MySQL: runtime + history tables)]
```

Key pieces:

<ul>

- **Process engine** — interprets BPMN, advances tokens, writes runtime tables (`ACT_RU_*`) and history (`ACT_HI_*`)
- **Job executor** — background thread pool that fires timers and `camunda:asyncBefore/asyncAfter` continuations; each job is a transaction boundary + retry unit (3 retries → *incident*)
- **JavaDelegate** — your Spring bean invoked by a service task (`${beanName}` expression or class binding)
- **Shared ACID transaction** — engine state and your business writes commit together; the property Camunda 8 gives up (see below)
- **Spin plugin** (in this pom) — JSON/XML process-variable serialization

</ul>

<a id="4-camunda-7-vs-camunda-8-zeebe"></a>
## <span style="color:hsl(331,80%,58%)">4. 🔀 <a name="h-04-camunda-7-vs-camunda-8-zeebe"><img src="images/icons/heading/README/04-camunda-7-vs-camunda-8-zeebe.svg" height="36" align="middle" alt="Camunda 7 vs Camunda 8 (Zeebe)"></a></span>

([Pretius comparison](https://pretius.com/blog/camunda-7-vs-camunda-8), [Camunda docs: conceptual differences](https://docs.camunda.io/docs/guides/migrating-from-camunda-7/conceptual-differences/), [Altkom 2026 view](https://www.altkomsoftware.com/blog/camunda-7-vs-camunda-8-in-2026/))

|                     | **Camunda 7** (this repo)                   | **Camunda 8**                                                                                                                      |
|---------------------|---------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------|
| Engine              | Embedded in your JVM (or shared app server) | **Zeebe** — distributed, cloud-native, runs on Kubernetes                                                                          |
| State storage       | Relational DB (the scaling bottleneck)      | Event-sourced log on partitioned brokers (RocksDB + replication)                                                                   |
| Business logic      | [`JavaDelegate`][JavaDelegate] in-process   | External **job workers** over gRPC — any language                                                                                  |
| Transactions        | Shared ACID with your code                  | No shared transaction — eventual consistency, idempotent workers required                                                          |
| Expressions         | JUEL (`${...}`), scripting                  | FEEL                                                                                                                               |
| History/ops         | Cockpit on same DB                          | Exported to Elasticsearch → Operate, Optimize                                                                                      |
| Scale               | Vertical + DB tuning                        | Horizontal by adding partitions ([Intuit case](https://camunda.com/blog/2024/08/scaling-workflow-engines-intuit-camunda-8-zeebe/)) |
| Licence status 2026 | **Community edition EOL** — no patches      | Actively developed (8.x)                                                                                                           |

The migration is not an upgrade — process models mostly carry over, but every delegate
becomes a worker and every transactional assumption must be re-examined.

<a id="5-process-models-in-this-repo"></a>
## <span style="color:hsl(108,80%,58%)">5. 🤖 <a name="h-05-process-models-in-this-repo"><img src="images/icons/heading/README/05-process-models-in-this-repo.svg" height="36" align="middle" alt="Process models in this repo"></a></span>

`src/main/resources/`:

| BPMN file                      | Demonstrates                                                                         |
|--------------------------------|--------------------------------------------------------------------------------------|
| `process.bpmn`                 | Minimal start → service task → end                                                   |
| `task-learning.bpmn`           | Task types: service, user, send, script (JUEL), business-rule (`check-adult.dmn`)    |
| `manual-task-learning.bpmn`    | Manual tasks (documented-only steps)                                                 |
| `exclusive-gateway.bpmn`       | XOR routing on condition expressions                                                 |
| `parallel-gateway.bpmn`        | AND fork/join                                                                        |
| `inclusive-gateway.bpmn`       | OR fork/join                                                                         |
| `event-based-gateway.bpmn`     | First-event-wins routing                                                             |
| `message-start-event.bpmn`     | Start a process by correlated message                                                |
| `signal-start-event.bpmn`      | Broadcast signal starts                                                              |
| `conditional-start.event.bpmn` | Condition-triggered start                                                            |
| `subprocess-test.bpmn`         | Embedded subprocess scoping                                                          |
| `asynchornous-test.bpmn`       | `asyncBefore` job-executor continuations                                             |
| `leave-management.bpmn`        | End-to-end example: request → balance check (delegate) → manager, then HR user tasks |

`src/test/resources/7.12-bpmn-dmn-files/` adds boundary events, error throw/catch,
BPMN-in-BPMN (call activities), connectors, task listeners, incidents from failed
expressions, and a DMN table (`Numbernature.dmn`).

Leave-management flow (a straight line: the delegate only logs the balance, nothing branches on it yet):

```mermaid
flowchart LR
    S(("Apply Leave")) --> B["Check-Leave Balance<br/>LeaveBalanceCheck (JavaDelegate)"]
    B --> M[/"Manager Approval<br/>user task, assignee manager"/]
    M --> H[/"HR Approval<br/>user task, assignee hr"/]
    H --> E(("Completed"))
```

<a id="6-java-delegates-listeners--async-continuations"></a>
## <span style="color:hsl(246,80%,58%)">6. 🧵 <a name="h-06-java-delegates-listeners-async-continuations"><img src="images/icons/heading/README/06-java-delegates-listeners-async-continuations.svg" height="36" align="middle" alt="Java delegates, listeners &amp; async continuations"></a></span>

| Class                                                                | Role                                                   |
|----------------------------------------------------------------------|--------------------------------------------------------|
| `tasks/*.java` (`LeaveBalanceCheck`, `WelcomeTasks`, `Asyn*Task`, …) | [`JavaDelegate`][JavaDelegate]s bound to service tasks |
| `listeners/SampleExecutionListener`                                  | Fires on flow-element start/end — cross-cutting hooks  |
| `listeners/SampleTaskListener`                                       | Fires on user-task lifecycle (create/assign/complete)  |

Async continuation is the pattern to internalize: marking a task `asyncBefore="true"` makes
the engine **commit and hand the token to the job executor**. That decouples the HTTP thread
from long work, creates a retry boundary, and is where incidents appear when retries are
exhausted.

<a id="7-running-the-project"></a>
## <span style="color:hsl(23,80%,58%)">7. 🚀 <a name="h-07-running-the-project"><img src="images/icons/heading/README/07-running-the-project.svg" height="36" align="middle" alt="Running the project"></a></span>

Prereqs: Java 27, Maven, MySQL on `localhost:3306` (`root`/`password` — the schema
`camunda` auto-creates). `docker compose up -d mysql` starts one (MySQL 8.4).

> MySQL defaults to `REPEATABLE_READ`; Camunda 7.20+ refuses to start on it (ENGINE-12019).
> `application.yaml` sets Hikari's `transaction-isolation: TRANSACTION_READ_COMMITTED` —
> don't "fix" it with `skipIsolationLevelCheck`.

```bash
mvn spring-boot:run
```

> **Java 27.** The pom compiles with `release` 27 and the app runs on JDK 27, even though Camunda
> 7.24 is only certified up to Java 21. The risky part is bytecode parsing: Spring 6.2 scans the
> compiled classes with its own ASM fork, and a parser that rejects class files newer than it
> knows would stop the app at startup. It doesn't: `ApplicationSmokeTest` boots the whole app
> (engine, REST API, webapps) on JDK 27 in every build. It was also checked by hand against
> MySQL 8.4: all 13 process models deploy, and the `leave-management` call below runs the delegate and
> stops at *Manager Approval*. If a future JDK breaks this, lower `java.version` in `pom.xml`.

| Thing                            | URL                                           |
|----------------------------------|-----------------------------------------------|
| Webapps (Cockpit/Tasklist/Admin) | http://localhost:8080 — login `admin`/`admin` |
| REST API                         | http://localhost:8080/engine-rest             |

Start a process instance via REST:

```bash
curl -s -X POST http://localhost:8080/engine-rest/process-definition/key/leave-management/start \
  -H 'Content-Type: application/json' \
  -d '{"variables":{"empName":{"value":"himansu"},"days":{"value":3,"type":"Integer"}}}'
```

Tests: `mvn verify` (H2 only, no MySQL needed):

<ul>

- `CamundaIntegrationTest` — engine-level BPMN test on the in-memory engine from `camunda.cfg.xml`: JUnit 5 with `camunda-bpm-junit5`, `camunda-bpm-assert` and the community process-test-coverage extension (report under `target/process-test-coverage/`)
- `ApplicationSmokeTest` — boots the whole Spring Boot app on an in-memory H2 (`test` profile), checks that every model auto-deploys and walks `leave-management` through both user tasks
- `BpmnClassReferencesTest` — fails the build when a `camunda:class` or a listener `class` in a model doesn't resolve. The engine itself only notices at runtime (ENGINE-09008), which is how four models once shipped pointing at a stale package

</ul>

<a id="8-the-camunda-webapps"></a>
## <span style="color:hsl(161,80%,58%)">8. 🔀 <a name="h-08-the-camunda-webapps"><img src="images/icons/heading/README/08-the-camunda-webapps.svg" height="36" align="middle" alt="The Camunda webapps"></a></span>

<ul>

- **Cockpit** — operations: live instances, where tokens sit, incidents, retries, variable inspection
- **Tasklist** — human work: claim/complete user tasks with generated or embedded forms
- **Admin** — users, groups, authorizations

</ul>

Cockpit on the history tables is the killer feature of C7 for debugging: click any finished
instance and see the exact path the token took.

<a id="9-dmn-decision-tables"></a>
## <span style="color:hsl(298,80%,58%)">9. 🔹 <a name="h-09-dmn-decision-tables"><img src="images/icons/heading/README/09-dmn-decision-tables.svg" height="36" align="middle" alt="DMN decision tables"></a></span>

**DMN** is the companion standard to BPMN: decision tables evaluate business rules (hit
policies, FEEL expressions) and are invoked from BPMN via a business-rule task. Rules change
without redeploying diagrams — the classic "decision logic belongs to the business" separation.

<ul>

- `check-adult.dmn` (deployed with the app) — the decision behind the `adult-impl` business-rule task in `task-learning.bpmn`: `age >= 18` → `"adult"`, otherwise `"child"`, stored in `adult-or-child`
- `Numbernature.dmn` (test resources) — a three-rule table (`0`, `>0`, `<0`) classifying a number

</ul>

The same model classifies the age twice, once with the script task before it. That script is
JUEL (`${age >= 18 ? 'adult' : 'child'}`) because the JDK has had no built-in JavaScript engine
since Nashorn was removed in Java 15: a `scriptFormat="js"` task fails at runtime unless GraalJS
is on the classpath.

<a id="10-best-practices--gotchas"></a>
## <span style="color:hsl(76,80%,58%)">10. ⚠️ <a name="h-10-best-practices-gotchas"><img src="images/icons/heading/README/10-best-practices-gotchas.svg" height="36" align="middle" alt="Best practices &amp; gotchas"></a></span>

| Practice                                                  | Why                                                                                    |
|-----------------------------------------------------------|----------------------------------------------------------------------------------------|
| `historyTimeToLive` set (this repo: `P1D`)                | Mandatory since 7.20 for cleanup; unbounded history eats the DB                        |
| Async boundaries before external calls                    | Retry + incident isolation instead of failing the user's HTTP request                  |
| Expression-bound delegates (`${bean}`) over class binding | Spring-managed, mockable, no engine classloading surprises                             |
| Correlate messages with business keys                     | `runtimeService.correlateMessage` needs uniqueness — business key beats variable scans |
| Keep delegates idempotent                                 | Job retries re-execute them                                                            |
| Version process definitions, never edit deployed XML      | Running instances stay on their version; new starts get the new one                    |
| Don't put big payloads in process variables               | They serialize into the DB per step; store a reference instead                         |

<a id="11-camunda-8-module-camunda-8"></a>
## <span style="color:hsl(213,80%,58%)">11. 🚀 <a name="h-11-camunda-8-module-camunda-8"><img src="images/icons/heading/README/11-camunda-8-module-camunda-8.svg" height="36" align="middle" alt="Camunda 8 module (camunda-8/)"></a></span>

A self-contained sibling project — separate `pom.xml`, own `mvn` lifecycle — so the C7 app
above keeps building unmodified. Same order-approval idea, rebuilt on the Camunda 8
architecture: no shared transaction, no embedded engine, business logic runs as external
**job workers** talking to the Zeebe broker over gRPC.

```mermaid
flowchart LR
    C["POST /api/orders<br/>(REST, :8081)"] -->|CamundaClient gRPC| B[Camunda 8.9 cluster<br/>:26500]
    B -->|job stream| W1["@JobWorker<br/>validate-order"]
    B -->|job stream| W2["@JobWorker<br/>charge-payment"]
    W1 -->|complete / throw BPMN error| B
    W2 -->|complete| B
```

`order-process.bpmn` is hand-written with Zeebe extensions
(`zeebe:taskDefinition type="validate-order"`, etc.) and auto-deployed on startup. Run it:

```bash
docker compose up -d camunda  # camunda/camunda:8.9.21 with H2 secondary storage (repo root)
cd camunda-8
mvn spring-boot:run           # port 8081 — the C7 app owns 8080
curl -s -X POST localhost:8081/api/orders -H 'Content-Type: application/json' \
  -d '{"orderId":"1","amount":99.50}'
```

Stack (as of Sep 2026): Camunda **8.9.21** on Spring Boot **4.0.8** (the Boot line 8.9 is built
on) via `camunda-spring-boot-starter`, compiled for Java 27 like the C7 app. 8.8 renamed the SDK: `ZeebeClient` → `CamundaClient`,
`io.camunda.zeebe.spring.client.annotation.*` → `io.camunda.client.annotation.*`, and
`camunda.client.zeebe.*` properties → `camunda.client.*`. Gotcha: Boot 4.0.8 pins httpclient5
5.5.2, but the 8.9 client needs 5.6 (`NoSuchMethodError: disableContentCompression`), so the pom
overrides `httpclient5.version`.

Tests use **Camunda Process Test** (`camunda-process-test-spring`, successor of
`zeebe-process-test`): `@CamundaSpringProcessTest` boots the real app against a managed
`camunda/camunda` container (Testcontainers — Docker required), so the Spring `@JobWorker`s
themselves drive both the happy path and the BPMN-error path.

<a id="12-end-of-life-warning--migration"></a>
## <span style="color:hsl(351,80%,58%)">12. 🏷️ <a name="h-12-end-of-life-warning-migration"><img src="images/icons/heading/README/12-end-of-life-warning-migration.svg" height="36" align="middle" alt="End-of-life warning &amp; migration"></a></span>

This repo pins **Camunda 7.24.0** — the final Community Edition release — on Spring Boot
**3.5.16**, the newest Boot line 7.24 supports (no Boot 4). As of 2026 the **Camunda 7 Community
Edition is end-of-life** — no security patches or updates ([Altkom, 2026](https://www.altkomsoftware.com/blog/camunda-7-vs-camunda-8-in-2026/)).
Options: commercial C7 extended support (until 2030), migrate to Camunda 8
(re-platform: delegates → gRPC job workers, JUEL → FEEL, no shared transactions), or an
alternative embedded engine (Flowable, jBPM descendants). For a learning repo C7 remains
the fastest way to grasp BPMN semantics — the notation itself transfers 1:1 to Camunda 8.

<a id="13-further-reading"></a>
## <span style="color:hsl(128,80%,58%)">13. 📚 <a name="h-13-further-reading"><img src="images/icons/heading/README/13-further-reading.svg" height="36" align="middle" alt="Further reading"></a></span>

<ul>

- [Camunda 7 docs](https://docs.camunda.org/manual/7.24/) · [BPMN 2.0 reference](https://camunda.com/bpmn/reference/)
- [Camunda 8 docs — migrating from 7](https://docs.camunda.io/docs/guides/migrating-from-camunda-7/conceptual-differences/)
- [Camunda 7 vs 8 — Pretius](https://pretius.com/blog/camunda-7-vs-camunda-8) · [Altkom 2026](https://www.altkomsoftware.com/blog/camunda-7-vs-camunda-8-in-2026/) · [RST Software](https://www.rst.software/blog/camunda-7-vs-camunda-8---key-differences-and-considerations-before-migration)
- [Scaling Zeebe at Intuit](https://camunda.com/blog/2024/08/scaling-workflow-engines-intuit-camunda-8-zeebe/)

</ul>

<!-- Library classes mentioned above, linked to their source at the versions this project builds with. -->

[JavaDelegate]: https://github.com/camunda/camunda-bpm-platform/blob/7.24.0/engine/src/main/java/org/camunda/bpm/engine/delegate/JavaDelegate.java
