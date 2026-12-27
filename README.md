# <span style="color:hsl(3,80%,58%)">Learning Camunda — BPMN Workflow Orchestration</span>

<img src="image/camunda-logo.png" alt="Camunda" width="110"/>

This project shows how to run a business process from a diagram. It has two parts:

- **The main project** runs Camunda 7 inside a Spring Boot application, with 13 small processes. Each one shows a single element of the BPMN notation.
- **`camunda-8/`** builds an order process for Camunda 8, where the engine is a separate server.

Start with the first part. The notation is the same in both, and it's easier to learn with an engine that runs in your own application.

---

<a id="table-of-contents"></a>
## <span style="color:hsl(141,80%,58%)"><a name="h-00-table-of-contents"><img src="images/icons/heading/README/00-table-of-contents.svg" height="36" align="middle" alt="Table of contents"></a></span>

**The idea**

1. ❗ [Why use a workflow engine?](#why-a-workflow-engine)
2. 🔀 [How do you read a BPMN diagram?](#reading-bpmn)

**Camunda 7**

3. 🏗️ [How does Camunda 7 work?](#how-camunda-7-works)
4. 🚀 [Running it](#running-it)
5. 🗂️ [The processes in this project](#the-processes)
6. 🧵 [How does a process call your code?](#calling-your-code)
7. ⚠️ [What happens when a step fails?](#when-a-step-fails)
8. ⏰ [How does a process wait?](#how-a-process-waits)
9. 📦 [What belongs in process variables?](#process-variables)
10. 📋 [Decision tables with DMN](#decision-tables)

**Camunda 8**

11. ☁️ [What is different in Camunda 8?](#what-is-different-in-camunda-8)
12. 🛒 [The order process](#the-order-process)
13. 🔁 [What happens when a worker fails?](#when-a-worker-fails)
14. 🏷️ [Which version should you use?](#which-version)

**Reference**

15. 🧪 [Tests](#tests)
16. ⚙️ [Configuration notes](#configuration-notes)
17. ✅ [Before you use this in production](#before-production)
18. 📚 [Further reading](#further-reading)

---

<a id="why-a-workflow-engine"></a>
## <span style="color:hsl(278,80%,58%)">1. ❗ <a name="h-01-why-use-a-workflow-engine"><img src="images/icons/heading/README/01-why-use-a-workflow-engine.svg" height="36" align="middle" alt="Why use a workflow engine?"></a></span>

Think of a request for leave. An employee applies, a program checks the balance, a manager approves, and HR approves too. The manager may take a week to answer. In the meantime the application is restarted twice.

You can program that with a status column, some `if` statements and a nightly job that sends reminders. It works, but nobody can *see* the process any more. It's spread over the code, and the question "where is this request, and why is it stuck?" needs a developer.

A **workflow engine** turns it around. You draw the process as a diagram, and the engine executes the diagram:

- It remembers in a database where every request is, so a restart doesn't matter.
- It waits, for people, messages or dates, without keeping a thread busy.
- It records every step, so you can see later what happened.
- It repeats failed steps, and shows an operator the ones that keep failing.

It isn't worth it for a process that runs through in one request and never waits.

<a id="reading-bpmn"></a>
## <span style="color:hsl(56,80%,50%)">2. 🔀 <a name="h-02-how-do-you-read-a-bpmn-diagram"><img src="images/icons/heading/README/02-how-do-you-read-a-bpmn-diagram.svg" height="36" align="middle" alt="How do you read a BPMN diagram?"></a></span>

BPMN 2.0 is the standard notation for such diagrams. A `.bpmn` file is XML, and it holds both the picture and what the engine executes.

Imagine a token, like a piece in a board game. It appears at the start event, moves along the arrows, and disappears at the end event. The shapes say what happens to it:

<img src="images/tables/README/how-do-you-read-a-bpmn-diagram.webp" width="700" alt="Table: How do you read a BPMN diagram? (Circle: event, Rounded box: task, Diamond: gateway, Large box: subprocess)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: How do you read a BPMN diagram? -->
| Shape                 | What it does with the token                                | Examples                                            |
|-----------------------|------------------------------------------------------------|-----------------------------------------------------|
| Circle: **event**     | Something happens, or the token waits until it does        | start, end, timer, message, signal, condition, error |
| Rounded box: **task** | Work is done                                               | service (code), user (a person), script, send, receive |
| Diamond: **gateway**  | The path splits or joins                                   | exclusive, parallel, inclusive, event-based          |
| Large box: **subprocess** | Several steps are grouped                              | a time limit for all of them together               |

</details>

An event can also sit on the edge of a task. This **boundary event** says what to do if something happens *while* the task is running, for example "after 30 seconds, go this way instead".

<p align="center">
  <img src="image/bpmn-process-normal-flow.svg" alt="BPMN process: message start event, timer event, task, exclusive gateway, send task with a data object input, end event" width="620"/>
</p>

<p align="center"><sub>Diagram: <a href="https://commons.wikimedia.org/wiki/File:BPMN-AProcesswithNormalFlow.svg">BPMN-AProcesswithNormalFlow.svg</a>, Wikimedia Commons, public domain.</sub></p>

### <span style="color:hsl(120,70%,45%)">The four gateways</span>

<img src="images/tables/README/the-four-gateways.webp" width="700" alt="Table: The four gateways (Exclusive, Parallel, Inclusive, Event-based)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: The four gateways -->
| Gateway         | Which paths are taken                       | When paths join again                 |
|-----------------|---------------------------------------------|---------------------------------------|
| **Exclusive**   | The first one whose condition is true       | Continues at once                     |
| **Parallel**    | All, without conditions                     | Waits for all of them                 |
| **Inclusive**   | Every one whose condition is true           | Waits for those that were taken       |
| **Event-based** | The one whose event happens first           |                                       |

</details>

If no condition is true, an exclusive or inclusive gateway fails with an error. Make sure that the conditions cover every case, or mark one path as the **default flow**, which is taken when nothing else fits. `inclusive-gateway.bpmn` has one.

---

<a id="how-camunda-7-works"></a>
## <span style="color:hsl(193,80%,58%)">3. 🏗️ <a name="h-03-how-does-camunda-7-work"><img src="images/icons/heading/README/03-how-does-camunda-7-work.svg" height="36" align="middle" alt="How does Camunda 7 work?"></a></span>

Camunda 7 is a library. The engine runs inside your application and keeps its data in your relational database, here MySQL.

<img src="images/diagrams/readme-01-how-does-camunda-7-work.jpg" width="402" alt="How does Camunda 7 work?">

- The **process engine** moves the tokens. It works only when somebody calls it: a request to start a process, or to complete a task.
- The **job executor** takes care of everything that nobody calls for, such as timers. It looks into the database for work that is due.
- The **database** has tables for running processes (`ACT_RU_*`) and for their history (`ACT_HI_*`).

The engine uses the same database transaction as your code. If your code saves something with the same data source, both are committed together or not at all. That is the big advantage of an engine inside the application, and Camunda 8 can't offer it.

Three web pages belong to it: **Cockpit** shows where each token is and what failed, **Tasklist** is for people who complete tasks, and **Admin** manages users.

<a id="running-it"></a>
## <span style="color:hsl(23,80%,58%)">4. 🚀 <a name="h-04-running-it"><img src="images/icons/heading/README/04-running-it.svg" height="36" align="middle" alt="Running it"></a></span>

You need Java 27, Maven and Docker.

```bash
docker compose up -d mysql
mvn spring-boot:run
```

The web pages are at <http://localhost:8080> (login `admin` / `admin`), and the REST API is at `http://localhost:8080/engine-rest`. All 13 processes are deployed when the application starts.

Now start a request for leave:

```bash
curl -s -X POST http://localhost:8080/engine-rest/process-definition/key/leave-management/start \
  -H 'Content-Type: application/json' \
  -d '{"variables":{"empName":{"value":"himansu"},"days":{"value":3,"type":"Integer"}}}'
```

<img src="images/diagrams/readme-02-running-it.jpg" width="1000" alt="Running it">

The first step runs immediately and logs a line. Then the process waits for the manager: you see it in Cockpit, and as a task in Tasklist. Restart the application if you like. The request will still be there.

The example is deliberately simple. The check only writes to the log, and the process has no gateway yet. So it also continues to HR if the manager says no. Adding an exclusive gateway after the approval is a good first exercise.

<a id="logs-in-splunk"></a>
### <span style="color:hsl(100,80%,45%)">Logs in Splunk</span>

Every application writes its log to the console as text, and as JSON to its own file in the folder `logs`, for example `logs/learning-camunda.log`. Splunk can collect these files and make them searchable. The code doesn't know about Splunk.

Splunk starts only when you accept its [General Terms](https://www.splunk.com/en_us/legal/splunk-general-terms.html). If you do, copy `.env.example` to `.env` and remove the `#` before the two settings. Then:

```bash
docker compose up -d splunk        # the first start takes a minute or two
docker compose rm -sfv splunk      # stop it and delete what it has collected
```

Open http://localhost:8000 (`admin` / `observability`), choose "Search & Reporting" and search for `index=services`, or for one application with `index=services service=learning-camunda`. `index=services level=ERROR` shows only the errors.

Splunk reads the folder `logs` of this repo. `mvn spring-boot:run` always writes there; in all other cases, start the applications in the main folder of the repo, or set `LOG_DIR`. All `learning-*` projects use port 8000 for Splunk, so run it for one project at a time. [learning-observability](https://github.com/himnay/learning-observability#9-logs-in-splunk) explains how it works, and how it is done in production.

<a id="the-processes"></a>
## <span style="color:hsl(108,80%,58%)">5. 🗂️ <a name="h-05-the-processes-in-this-project"><img src="images/icons/heading/README/05-the-processes-in-this-project.svg" height="36" align="middle" alt="The processes in this project"></a></span>

They are in `src/main/resources`. Open them with the free [Camunda Modeler](https://camunda.com/download/modeler/).

<img src="images/tables/README/the-processes-in-this-project.webp" width="860" alt="Table: The processes in this project (process.bpmn, leave-management.bpmn, task-learning.bpmn, manual-task-learning.bpmn, exclusive-gateway.bpmn, parallel-gateway.bpmn, inclusive-gateway.bpmn, …)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: The processes in this project -->
| File                           | Shows                                                                                          |
|--------------------------------|------------------------------------------------------------------------------------------------|
| `process.bpmn`                 | The smallest process: start, one user task, end                                                |
| `leave-management.bpmn`        | Code first, then two people                                                                    |
| `task-learning.bpmn`           | Most task types in a row, with listeners, input and output variables, and a time limit         |
| `manual-task-learning.bpmn`    | A manual task. It only documents that somebody does something; the engine passes through       |
| `exclusive-gateway.bpmn`       | One of three paths, depending on an age                                                        |
| `parallel-gateway.bpmn`        | Three tasks at the same time                                                                   |
| `inclusive-gateway.bpmn`       | One task, two tasks or none, depending on what is missing in an order                          |
| `event-based-gateway.bpmn`     | The pizza arrives, or 60 seconds pass                                                          |
| `message-start-event.bpmn`     | A message starts the process                                                                   |
| `signal-start-event.bpmn`      | A signal starts it. A message goes to one receiver, a signal to everybody who listens          |
| `conditional-start.event.bpmn` | A condition on a variable starts it                                                            |
| `subprocess-test.bpmn`         | Cooking as a subprocess, which a dinner invitation interrupts                                  |
| `asynchornous-test.bpmn`       | A step after which a background thread takes over                                              |

</details>

A few to try with the REST API:

```bash
API=http://localhost:8080/engine-rest

# starts conditional-start-event, because 20 >= 18
curl -s -X POST $API/condition -H 'Content-Type: application/json' \
  -d '{"variables":{"age":{"value":20,"type":"Long"}}}'

# starts message-start-event
curl -s -X POST $API/message -H 'Content-Type: application/json' -d '{"messageName":"userId"}'

# starts every process that listens for this signal
curl -s -X POST $API/signal -H 'Content-Type: application/json' -d '{"name":"user-verified"}'
```

More examples are in `src/test/resources/7.12-bpmn-dmn-files`: error and escalation events, a process that calls another one, connectors, and scripts in listeners. They were made for an older installation with extra plugins. Except for `testCaseSample.bpmn` they are there to read, and aren't deployed or tested.

<a id="calling-your-code"></a>
## <span style="color:hsl(246,80%,58%)">6. 🧵 <a name="h-06-how-does-a-process-call-your-code"><img src="images/icons/heading/README/06-how-does-a-process-call-your-code.svg" height="36" align="middle" alt="How does a process call your code?"></a></span>

A service task names a Java class, and the class implements [`JavaDelegate`][JavaDelegate]:

```java
public class FinalCheck implements JavaDelegate {
    @Override
    public void execute(DelegateExecution execution) {
        System.out.println("Global Gender is: " + execution.getVariable("global-gender"));
    }
}
```

When `execute` returns, the token moves on. The classes are in `tasks/`.

There are two ways to connect them. All processes here use `camunda:class` with the full class name, and the engine creates the object. The other way is `camunda:delegateExpression="${finalCheck}"`, which uses a Spring bean. In a real application the second one is better, because your code can then have its services injected. A wrong class name is only noticed when a token arrives there, which is why `BpmnClassReferencesTest` checks them all.

A **listener** runs code when something happens *around* a step, without appearing in the diagram. `SampleExecutionListener` is called when the token reaches the user task in `task-learning.bpmn`, and `SampleTaskListener` when somebody completes that task.

<a id="when-a-step-fails"></a>
## <span style="color:hsl(351,80%,58%)">7. ⚠️ <a name="h-07-what-happens-when-a-step-fails"><img src="images/icons/heading/README/07-what-happens-when-a-step-fails.svg" height="36" align="middle" alt="What happens when a step fails?"></a></span>

That depends on whether somebody is waiting for the answer.

### <span style="color:hsl(30,80%,50%)">Without a background thread, everything is undone</span>

When a user completes a task, the engine moves the token as far as it can: through the next service task, the one after it, and so on, until it has to wait. All that happens in the user's request and in one transaction. If the third step throws an exception, the transaction is rolled back. The user sees an error, and the process is back where it was, *before* the completed task.

Your database is rolled back too, but the outside world isn't. If the first step sent an e-mail, the e-mail is gone, and it will be sent again next time.

### <span style="color:hsl(170,80%,40%)">Save points</span>

With `camunda:asyncBefore="true"` or `asyncAfter="true"` on a step you add a save point. The engine commits there and leaves the rest to the job executor. In `asynchornous-test.bpmn` it comes after the registration:

<img src="images/diagrams/readme-03-save-points.jpg" width="1000" alt="Save points">

The user doesn't wait for the rest, and a failure there no longer undoes the user's work. Put a save point before every call to another system.

### <span style="color:hsl(290,70%,60%)">Retries and incidents</span>

If a job fails, the job executor tries it again. By default there are three attempts, one right after the other. When all have failed, the engine creates an **incident**. The token stays where it is, and the incident appears in Cockpit with the error message. Once you have fixed the cause, set the number of retries to 1 there, and the process continues.

Three attempts within seconds don't help if the other system is down for ten minutes. `camunda:failedJobRetryTimeCycle` on the step sets something better: `R5/PT10M` means five attempts, ten minutes apart.

Every retry runs your code again. So a delegate must be **idempotent**: running it twice must have the same result as running it once.

### <span style="color:hsl(215,80%,58%)">A failure or a "no"?</span>

Not every problem should be repeated. Distinguish two kinds:

<img src="images/tables/README/not-every-problem-should-be-repeated-distinguish-t.webp" width="700" alt="Table: Two kinds of problems: which should be repeated? (Example, Does a retry help?, What your code throws, What happens)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Two kinds of problems: which should be repeated? -->
|                       | Technical failure                     | Business error                                             |
|-----------------------|---------------------------------------|------------------------------------------------------------|
| Example               | The payment service doesn't answer    | The card was refused                                       |
| Does a retry help?    | Often                                 | No                                                         |
| What your code throws | Any exception                         | `new BpmnError("CARD_REFUSED")`                            |
| What happens          | Retries, then an incident             | The token takes the path of the matching error boundary event |

</details>

**Watch out:** if no error event in the process catches a `BpmnError`, Camunda 7 only logs it and ends that path. The process looks finished, although nothing was done. The setting `enableExceptionsAfterUnhandledBpmnError` turns that into a real error.

No process of the main project throws a `BpmnError`. You find one in the [Camunda 8 part](#the-order-process) and one in the example file `HandlingBoundaryEvent_2.bpmn`. In `HandlingBoundaryEvent_3.bpmn` an error end event does the same without code.

<a id="how-a-process-waits"></a>
## <span style="color:hsl(161,80%,45%)">8. ⏰ <a name="h-08-how-does-a-process-wait"><img src="images/icons/heading/README/08-how-does-a-process-wait.svg" height="36" align="middle" alt="How does a process wait?"></a></span>

At a user task, a receive task or a catching event, the engine writes the state to the database and forgets about it. A thousand waiting processes cost a thousand rows, and no threads.

`event-based-gateway.bpmn` shows the two usual ways to continue. After the order it waits for whichever comes first:

<img src="images/diagrams/readme-04-how-does-a-process-wait.jpg" width="383" alt="How does a process wait?">

- **A message** has to find the one process it is meant for. You send it with something that identifies the process, such as an order number that you gave it as **business key** at the start. If no process or more than one matches, you get an error.
- **A timer** is a job with a due date. The job executor looks for due jobs at intervals, so a timer never fires early, but often some seconds late. When we tried it, the task appeared about 70 seconds after the order. Don't use timers where seconds count.

Timers can say "after 60 seconds" (`PT60S`), "at this date", or "every minute", as in `timer-start-event.bpmn`. That one is only in the test resources, because it would start a new process every minute.

<a id="process-variables"></a>
## <span style="color:hsl(80,80%,42%)">9. 📦 <a name="h-09-what-belongs-in-process-variables"><img src="images/icons/heading/README/09-what-belongs-in-process-variables.svg" height="36" align="middle" alt="What belongs in process variables?"></a></span>

Every process carries variables: `empName` and `days` in the request for leave, or what somebody typed into a form. Your code reads them with `getVariable`, and conditions use them as `${age >= 18}`.

A variable normally belongs to the whole process. With an input mapping it exists for one step only. The send task in `task-learning.bpmn` has both: `local-gender` is visible only inside the task, and `global-gender` is passed on to the rest.

Three rules avoid most trouble:

- **Store references and not documents.** Variables are saved in the database, and every change also goes into the history. Keep the order number in the process and the order in its own table.
- **Prefer simple types or JSON.** A serialized Java object can't be read any more after you change its class, and a process may live for months.
- **A misspelled name isn't an error.** `getVariable("adress")` just returns null.

<a id="decision-tables"></a>
## <span style="color:hsl(298,80%,58%)">10. 📋 <a name="h-10-decision-tables-with-dmn"><img src="images/icons/heading/README/10-decision-tables-with-dmn.svg" height="36" align="middle" alt="Decision tables with DMN"></a></span>

A gateway is fine for two or three conditions. For a price table with twenty rows it isn't. DMN is the sister standard of BPMN for this: rules are written as a table, and a business-rule task in the process asks it for the result.

`check-adult.dmn` is the smallest possible one:

<img src="images/tables/README/check-adult-dmn-is-the-smallest-possible-one.webp" width="700" alt="Table: The smallest decision table: check-adult.dmn (&gt;= 18, &lt; 18)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: The smallest decision table: check-adult.dmn -->
| Age     | Adult or child |
|---------|----------------|
| `>= 18` | `"adult"`      |
| `< 18`  | `"child"`      |

</details>

The task `adult-impl` in `task-learning.bpmn` evaluates it and stores the answer in the variable `adult-or-child`. The table is deployed on its own, so a rule can change without touching the process.

---

<a id="what-is-different-in-camunda-8"></a>
## <span style="color:hsl(331,80%,58%)">11. ☁️ <a name="h-11-what-is-different-in-camunda-8"><img src="images/icons/heading/README/11-what-is-different-in-camunda-8.svg" height="36" align="middle" alt="What is different in Camunda 8?"></a></span>

Camunda 8 isn't a newer version of the same library. It has a different engine, called **Zeebe**, which runs as a server of its own. Your application is only a client:

<img src="images/diagrams/readme-05-what-is-different-in-camunda-8.jpg" width="1000" alt="What is different in Camunda 8?">

The engine never calls your code. A service task only has a *type*, such as `charge-payment`. Your program asks the cluster for jobs of that type, does the work, and reports back. Such a program is called a **job worker**. Camunda 7 has the same idea as an option, called *external tasks*.

<img src="images/tables/README/what-is-different-in-camunda-8.webp" width="700" alt="Table: What is different in Camunda 8? (Engine, State, Your code, Transaction, Expressions, Growing, Watching it)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: What is different in Camunda 8? -->
|                  | Camunda 7                               | Camunda 8                                                      |
|------------------|-----------------------------------------|----------------------------------------------------------------|
| Engine           | A library in your application           | A cluster of servers                                           |
| State            | Your relational database                | Its own replicated log, split into partitions                  |
| Your code        | Called by the engine                    | Asks for work, in any language                                 |
| Transaction      | Shared with your code                   | None shared, so workers must be idempotent                     |
| Expressions      | JUEL: `${age >= 18}`                    | FEEL: `= age >= 18`                                            |
| Growing          | A bigger database                       | More partitions ([example from Intuit](https://camunda.com/blog/2024/08/scaling-workflow-engines-intuit-camunda-8-zeebe/)) |
| Watching it      | Cockpit                                 | Operate                                                        |

</details>

<a id="the-order-process"></a>
## <span style="color:hsl(213,80%,58%)">12. 🛒 <a name="h-12-the-order-process"><img src="images/icons/heading/README/12-the-order-process.svg" height="36" align="middle" alt="The order process"></a></span>

`camunda-8/` is a separate Maven project with one process, `order-process.bpmn`:

<img src="images/diagrams/readme-06-the-order-process.jpg" width="1000" alt="The order process">

```bash
docker compose up -d camunda      # in the root folder
cd camunda-8
mvn spring-boot:run               # port 8081

curl -s -X POST localhost:8081/api/orders -H 'Content-Type: application/json' \
  -d '{"orderId":"1","amount":99.50}'
```

The answer is `202 Accepted` with the key of the new process. At that moment the order is recorded, but the workers may not have started. Try it again with `"amount":-1` to see an order rejected.

The two workers show two styles:

- **`ChargePaymentWorker`** simply returns a map. The library reports the job as done, and the map's entries become process variables.
- **`ValidateOrderWorker`** has `autoComplete = false` and reports the result itself. For an order without an id or a positive amount it reports the error `INVALID_ORDER`, and the boundary event leads to "Order rejected".

<a id="when-a-worker-fails"></a>
## <span style="color:hsl(12,80%,58%)">13. 🔁 <a name="h-13-what-happens-when-a-worker-fails"><img src="images/icons/heading/README/13-what-happens-when-a-worker-fails.svg" height="36" align="middle" alt="What happens when a worker fails?"></a></span>

The difference from [section 7](#when-a-step-fails) is the same: a business error takes its own path, and any other exception is a technical failure. The job then counts one retry less and is offered again. After three attempts, the default, there is an incident, which you see in Operate. `retryBackoff` on `@JobWorker` sets a pause between the attempts; without it there is none.

A distributed system adds one more case. The worker does its job, and then the answer is lost:

<img src="images/diagrams/readme-07-what-happens-when-a-worker-fails.jpg" width="855" alt="What happens when a worker fails?">

A job is reserved for a worker for a limited time, 5 minutes by default. Afterwards it is offered again, because the cluster can't know whether the worker is slow, or dead, or has finished. So jobs run *at least once*, and the customer must still pay only once.

The solution is an id that stays the same on every attempt. The job key does. `ChargePaymentWorker` builds the payment id from it, and a payment provider that knows the id already doesn't charge again. (The provider is only imagined here: the worker just writes a log line.) A random id would look like a new payment each time.

<a id="which-version"></a>
## <span style="color:hsl(40,80%,50%)">14. 🏷️ <a name="h-14-which-version-should-you-use"><img src="images/icons/heading/README/14-which-version-should-you-use.svg" height="36" align="middle" alt="Which version should you use?"></a></span>

The free Community Edition of Camunda 7 has reached its end of life. 7.24, used here, is the last release, and it gets no more security fixes (as of 2026). Companies can buy support for longer. So for something new, choose Camunda 8 or another engine that runs inside the application, such as Flowable. Check the licence too: running Camunda 8 yourself in production needs a paid one.

Moving from 7 to 8 is a rebuild and not an upgrade. The diagrams mostly survive. But each delegate becomes a worker, each expression is rewritten in FEEL, and each place that relied on the shared transaction has to be thought through again.

For learning, Camunda 7 is still useful, because there is nothing to operate, and the notation carries over.

---

<a id="tests"></a>
## <span style="color:hsl(258,80%,60%)">15. 🧪 <a name="h-15-tests"><img src="images/icons/heading/README/15-tests.svg" height="36" align="middle" alt="Tests"></a></span>

`mvn verify` in the root folder tests the Camunda 7 part with an in-memory database, without Docker:

<img src="images/tables/README/tests.webp" width="700" alt="Table: Tests (ApplicationSmokeTest, ProcessModelsTest, BpmnClassReferencesTest, CamundaIntegrationTest)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Tests -->
| Test                      | Checks                                                                                                             |
|---------------------------|--------------------------------------------------------------------------------------------------------------------|
| `ApplicationSmokeTest`    | The whole application starts, all models are deployed, and `leave-management` and `task-learning` run             |
| `ProcessModelsTest`       | The gateways take the right paths, the conditional start works, and the async process continues in the background  |
| `BpmnClassReferencesTest` | Every Java class named in a model exists                                                                           |
| `CamundaIntegrationTest`  | How to test a model without Spring, with a coverage report in `target/process-test-coverage/`                      |

</details>

Deploying a model doesn't check its conditions. An error in one shows up only when a token gets there, so test every path.

`mvn verify` in `camunda-8/` needs Docker. **Camunda Process Test** starts a real cluster in a container, and the tests send orders through it: a good one, two invalid ones, and one that ends in an incident.

<a id="configuration-notes"></a>
## <span style="color:hsl(180,80%,40%)">16. ⚙️ <a name="h-16-configuration-notes"><img src="images/icons/heading/README/16-configuration-notes.svg" height="36" align="middle" alt="Configuration notes"></a></span>

**Camunda 7**

- **MySQL's isolation level.** MySQL uses `REPEATABLE_READ` by default, and Camunda refuses to start with it. `application.yaml` therefore sets `TRANSACTION_READ_COMMITTED`. Don't switch the check off instead.
- **`historyTimeToLive: P1D`.** Camunda wants to know how long to keep the history of finished processes, and doesn't deploy a model without an answer. Here it's one day. In real use, ask who needs the history.
- **Conditions are written in JUEL,** `${...}`. The JDK has had no JavaScript engine since version 15, so `language="js"` fails unless you add one, such as GraalJS.
- **Versions.** Camunda 7.24.0 runs on Spring Boot 3.5.16, because it doesn't support Boot 4. It is certified only up to Java 21. This project runs it on Java 27, and `ApplicationSmokeTest` proves in every build that it starts. If a future JDK breaks it, lower `java.version` in `pom.xml`.

**Camunda 8**

- **Versions.** Camunda 8.9.21 with `camunda-spring-boot-starter` on Spring Boot 4.0.8 (as of Sep 2026). The client needs a newer `httpclient5` than Boot 4.0.8 brings, so the `pom.xml` sets it.
- **Names changed in 8.8.** Older examples use `ZeebeClient` and `camunda.client.zeebe.*`. Now it's `CamundaClient` and `camunda.client.*`.
- **REST or gRPC.** The client knows both addresses. It uses REST for everything that both can do, unless you set `camunda.client.prefer-rest-over-grpc=false`.
- **The database of the container** is a small built-in H2 instead of Elasticsearch, and the API needs no login. That is only for learning.

<a id="before-production"></a>
## <span style="color:hsl(76,80%,45%)">17. ✅ <a name="h-17-before-you-use-this-in-production"><img src="images/icons/heading/README/17-before-you-use-this-in-production.svg" height="36" align="middle" alt="Before you use this in production"></a></span>

- **Protect the REST API.** The web pages of Camunda 7 ask for a login, but `/engine-rest` doesn't. Anyone who can reach it can deploy a process with a script in it, and so run code on your server. Configure its authentication filter or Spring Security, and change `admin` / `admin`.
- **Put a save point before every external call,** and set sensible pauses between the retries.
- **Make every delegate and worker idempotent.**
- **Watch the incidents.** An incident waits silently until somebody looks.
- **Expect old versions to live on.** A running process keeps the version of the diagram it was started with. Only new ones use the new version. So the Java classes of the old diagram must stay until its last process has ended.

<a id="further-reading"></a>
## <span style="color:hsl(128,80%,45%)">18. 📚 <a name="h-18-further-reading"><img src="images/icons/heading/README/18-further-reading.svg" height="36" align="middle" alt="Further reading"></a></span>

- [Camunda 7 manual](https://docs.camunda.org/manual/7.24/), above all [transactions in processes](https://docs.camunda.org/manual/7.24/user-guide/process-engine/transactions-in-processes/)
- [BPMN 2.0 reference with pictures](https://camunda.com/bpmn/reference/)
- [Camunda 8: differences from Camunda 7](https://docs.camunda.io/docs/guides/migrating-from-camunda-7/conceptual-differences/)
- Comparisons: [Pretius](https://pretius.com/blog/camunda-7-vs-camunda-8), [Altkom 2026](https://www.altkomsoftware.com/blog/camunda-7-vs-camunda-8-in-2026/), [RST Software](https://www.rst.software/blog/camunda-7-vs-camunda-8---key-differences-and-considerations-before-migration)
- [Wiki note: Camunda](https://github.com/himnay/learning/blob/main/learning-spring-camunda.md), with interview questions

<!-- Library classes mentioned above, linked to their source at the versions this project builds with. -->

[JavaDelegate]: https://github.com/camunda/camunda-bpm-platform/blob/7.24.0/engine/src/main/java/org/camunda/bpm/engine/delegate/JavaDelegate.java
