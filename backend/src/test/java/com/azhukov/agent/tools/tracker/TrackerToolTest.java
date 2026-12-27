package com.azhukov.agent.tools.tracker;

import com.azhukov.agent.core.model.Session;
import com.azhukov.agent.service.ProfileEnvStore;
import com.azhukov.agent.service.ProfileExecutionConfiguration;
import com.azhukov.agent.service.ProfileServiceAccountVerifier;
import com.azhukov.agent.tools.workflow.ProjectWorkflowTool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class TrackerToolTest {
    private static final String TOKEN = "pdlc_pat_tracker_fixture";
    private static final String HASH = "c".repeat(64);
    private final ObjectMapper json = new ObjectMapper();
    private final TrackerRunScope scope = new TrackerRunScope(id(), id(), "market", id(), id(), id(), id(), 3, null);
    private final String owner = id();
    private final LinkedBlockingQueue<JsonNode> publications = new LinkedBlockingQueue<>();
    private HttpServer server;
    private TrackerTool tool;
    private Session session;
    private volatile String stage = "Draft";
    private volatile String author = scope.machineSubject();

    @BeforeEach
    void setUp() throws IOException {
        var env = mock(ProfileEnvStore.class);
        var verifier = mock(ProfileServiceAccountVerifier.class);
        when(env.readAll("pm")).thenReturn(Map.of("TASKTRACKER_TOKEN", TOKEN));
        when(verifier.verify(TOKEN, Set.of("task-tracker:read", "task-tracker:write")))
            .thenReturn(scope.machineSubject());
        session = Session.create("fleet-profile:pm", "demo", "demo")
            .withMetadata("profile", "pm")
            .withMetadata(ProjectWorkflowTool.TASK_METADATA, "SDLC-1")
            .withMetadata(TrackerRunScope.METADATA, json.writeValueAsString(scope));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String root = "/api/v1/issues/" + scope.taskId() + "/sdlc/";
        server.createContext(root + "context", exchange -> {
            var value = json.createObjectNode().put("task_id", scope.taskId())
                .put("project_id", scope.projectId()).put("tracker_instance_id", scope.trackerInstanceId())
                .put("workflow_task_key", "SDLC-1").put("interaction_protocol", "configured-cli-v1")
                .put("stage", stage).put("status", "InProgress").put("owner_subject", owner)
                .put("requirement_revision", 5).put("content_hash", HASH);
            value.putObject("assignment").put("assignment_id", scope.assignmentId())
                .put("execution_id", scope.executionId()).put("agent_id", scope.agentId())
                .put("machine_subject", scope.machineSubject()).put("version", scope.assignmentVersion());
            reply(exchange, value);
        });
        server.createContext(root + "requirements", exchange -> {
            var body = json.readTree(exchange.getRequestBody());
            publications.add(body);
            var value = json.createObjectNode().put("revision", 5).put("content_hash", HASH)
                .put("goal", body.path("document").path("goal").asText()).put("author_subject", author);
            reply(exchange, value);
        });
        server.createContext(root + "requirements/5/confirmation", exchange -> reply(exchange,
            json.createObjectNode().put("id", id()).put("task_id", scope.taskId()).put("revision", 5)
                .put("owner_subject", owner).put("content_hash", HASH)));
        server.start();
        tool = new TrackerTool(env, json, verifier, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void publicationReplaysTheOriginalRevisionAndBindsTheCurrentAssignment() {
        String arguments = """
            {"action":"publish_requirements","operation_key":"pm-req","expected_requirement_revision":4,
             "document":{"goal":"Saved MARKET goal"}}
            """;
        try (var configuration = mockStatic(ProfileExecutionConfiguration.class)) {
            configuration.when(() -> ProfileExecutionConfiguration.current("pm"))
                .thenReturn(mock(ProfileExecutionConfiguration.Snapshot.class));
            assertTrue(tool.execute(arguments, null, session).success());
            assertTrue(tool.execute(arguments, null, session).success());
            assertTrue(tool.execute("{\"action\":\"confirmation\"}", null, session).success());
        }
        JsonNode request = publications.remove();
        assertEquals(4, request.path("expected_requirement_revision").asInt());
        assertEquals("pm-req", request.path("idempotency_key").asText());
        assertEquals(scope.assignmentId(), request.path("fence").path("assignment_id").asText());
        assertEquals(scope.executionId(), request.path("fence").path("execution_id").asText());
        assertEquals(scope.agentId(), request.path("fence").path("agent_id").asText());
        assertEquals(scope.assignmentVersion(), request.path("fence").path("assignment_version").asLong());
        assertEquals(request, publications.remove());
    }

    @Test
    void publicationRejectsAnotherStageAndAReceiptFromAnotherAuthor() {
        String arguments = """
            {"action":"publish_requirements","operation_key":"pm-req","expected_requirement_revision":4,
             "document":{"goal":"Saved MARKET goal"}}
            """;
        try (var configuration = mockStatic(ProfileExecutionConfiguration.class)) {
            configuration.when(() -> ProfileExecutionConfiguration.current("pm"))
                .thenReturn(mock(ProfileExecutionConfiguration.Snapshot.class));
            stage = "Analysis";
            assertFalse(tool.execute(arguments, null, session).success());
            assertTrue(publications.isEmpty());
            stage = "Draft";
            author = id();
            assertFalse(tool.execute(arguments, null, session).success());
            assertEquals(1, publications.size());
        }
    }

    private void reply(com.sun.net.httpserver.HttpExchange exchange, JsonNode value) throws IOException {
        try (exchange) {
            byte[] body = json.writeValueAsBytes(value);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }
}
