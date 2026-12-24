package com.learning.camunda;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.camunda.bpm.engine.ManagementService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.runtime.Job;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.task.Task;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Walks through the models that make a decision or continue asynchronously. Deploying a model
 * doesn't evaluate its conditions, so a condition that can't run is only found by getting there.
 */
@SpringBootTest
@ActiveProfiles("test")
class ProcessModelsTest {

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private ManagementService managementService;

    @ParameterizedTest
    @CsvSource({"17, child-age", "18, adult-age", "50, adult-age", "51, old-age"})
    void exclusiveGatewayTakesExactlyOnePath(long age, String expectedTask) {
        ProcessInstance instance = runtimeService.startProcessInstanceByKey("exclusive-gateway");
        completeOnlyTask(instance, Map.of("age", age));

        assertThat(openTasks(instance)).containsExactly(expectedTask);
        assertRunsToTheEnd(instance);
    }

    @ParameterizedTest
    @CsvSource({"true, false, received-order", "false, true, cash-paid", "false, false, cash-paid;received-order"})
    void inclusiveGatewayTakesEveryPathThatApplies(boolean payment, boolean orderReceived, String expectedTasks) {
        ProcessInstance instance = runtimeService.startProcessInstanceByKey("inclusive-gateway");
        completeOnlyTask(instance, Map.of("payment", payment, "orderReceived", orderReceived));

        assertThat(openTasks(instance)).containsExactlyInAnyOrder(expectedTasks.split(";"));
        assertRunsToTheEnd(instance);
    }

    @Test
    void inclusiveGatewayClosesTheTicketWhenNothingIsMissing() {
        ProcessInstance instance = runtimeService.startProcessInstanceByKey("inclusive-gateway");
        completeOnlyTask(instance, Map.of("payment", true, "orderReceived", true));

        assertThat(isEnded(instance)).isTrue();
    }

    @Test
    void conditionalStartEventStartsOnlyWhenTheConditionIsTrue() {
        assertThat(evaluateStartConditions(17)).isEmpty();

        List<ProcessInstance> started = evaluateStartConditions(18);
        assertThat(started).hasSize(1);
        assertRunsToTheEnd(started.getFirst());
    }

    @Test
    void asyncAfterLeavesTheRestToTheJobExecutor() {
        ProcessInstance instance = runtimeService.startProcessInstanceByKey("asynchornous-test");
        completeOnlyTask(instance, Map.of("age", 30L));

        // complete() has returned, but the instance waits for a background thread
        Job job = managementService.createJobQuery().processInstanceId(instance.getId()).singleResult();
        assertThat(job).isNotNull();
        assertThat(isEnded(instance)).isFalse();

        managementService.executeJob(job.getId()); // the job executor is off in the test profile
        assertThat(isEnded(instance)).isTrue();
    }

    private void completeOnlyTask(ProcessInstance instance, Map<String, Object> variables) {
        Task task = taskService.createTaskQuery().processInstanceId(instance.getId()).singleResult();
        taskService.complete(task.getId(), variables);
    }

    /** Completes every open task. For the inclusive gateway this also shows that the join lets the token through. */
    private void assertRunsToTheEnd(ProcessInstance instance) {
        taskService.createTaskQuery().processInstanceId(instance.getId()).list()
                .forEach(task -> taskService.complete(task.getId()));
        assertThat(isEnded(instance)).isTrue();
    }

    private List<String> openTasks(ProcessInstance instance) {
        return taskService.createTaskQuery().processInstanceId(instance.getId()).list().stream()
                .map(Task::getTaskDefinitionKey)
                .toList();
    }

    private boolean isEnded(ProcessInstance instance) {
        return runtimeService.createProcessInstanceQuery().processInstanceId(instance.getId()).count() == 0;
    }

    private List<ProcessInstance> evaluateStartConditions(long age) {
        return runtimeService.createConditionEvaluation().setVariable("age", age).evaluateStartConditions();
    }
}
