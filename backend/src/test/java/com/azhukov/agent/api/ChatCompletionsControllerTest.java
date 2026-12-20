package com.azhukov.agent.api;

import com.azhukov.agent.api.dto.OpenAiChatRequest;
import com.azhukov.agent.config.AgentProperties;
import com.azhukov.agent.core.agent.AgentRuntime;
import com.azhukov.agent.core.client.ModelClient;
import com.azhukov.agent.core.client.ModelRequestOptions;
import com.azhukov.agent.core.client.StreamingResponseHandler;
import com.azhukov.agent.core.model.ChatResponse;
import com.azhukov.agent.core.model.Message;
import com.azhukov.agent.core.model.ToolCall;
import com.azhukov.agent.core.model.ToolDefinition;
import com.azhukov.agent.core.prompt.PromptBuilder;
import com.azhukov.agent.core.tool.ToolRegistry;
import com.azhukov.agent.core.security.UserContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import com.azhukov.agent.api.mapper.OpenAiMapper;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ChatCompletionsControllerTest {

    private static final String SYSTEM_PROMPT = "You are a helpful assistant.";
    private static final String MODEL = "gpt-test";

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private AgentRuntime agentRuntime;

    @Mock
    private ToolRegistry toolRegistry;

    @Mock
    private PromptBuilder promptBuilder;

    @Mock
    private ModelClient modelClient;

    @Mock
    private com.azhukov.agent.service.OpenAiSessionService sessionService;

    @Mock
    private com.azhukov.agent.core.tool.ToolExecutionService toolExecutionService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        OpenAiMapper openAiMapper = Mappers.getMapper(OpenAiMapper.class);

        ChatCompletionsController controller = new ChatCompletionsController(
            agentRuntime,
            toolRegistry,
            promptBuilder, directProps(),
            modelClient,
            objectMapper,
            openAiMapper,
            sessionService,
            toolExecutionService
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler(new com.fasterxml.jackson.databind.ObjectMapper()))
            .build();

        lenient().when(toolExecutionService.execute(anyString(), anyString(), anyString(), any(), any()))
            .thenReturn(new com.azhukov.agent.core.model.ToolResult(true, "tool-ok", null));
        lenient().when(sessionService.resolveChatCompletions(any(), any(), any(), any()))
            .thenReturn(new com.azhukov.agent.service.OpenAiSessionService.OpenAiSessionContext(
                null, false, null));
        lenient().when(sessionService.historyFor(any())).thenReturn(java.util.List.of());
        lenient().doNothing().when(sessionService).persistTurn(any(), any(), any());
        lenient().when(promptBuilder.buildSystemMessage(any()))
            .thenReturn(Message.system(SYSTEM_PROMPT));
        lenient().when(toolRegistry.getDefinitions())
            .thenReturn(List.of());
    }

    private OpenAiChatRequest.OpenAiFunction function(String name, String description, Map<String, Object> params) {
        return new OpenAiChatRequest.OpenAiFunction(name, description, params);
    }

    private Map<String, Object> objectSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("query", Map.of("type", "string", "description", "search query"));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", List.of("query"));
        return schema;
    }

    @Test
    void nonStreamingRequestReturnsOpenAiCompatibleResponse() throws Exception {
        when(agentRuntime.run(anyList(), anyList(), any(ModelRequestOptions.class)))
            .thenReturn(ChatResponse.text("Hello from the test agent"));

        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [
                {"role": "system", "content": "Be concise."},
                {"role": "user", "content": "Hi!"}
              ],
              "temperature": 0.7,
              "max_tokens": 128
            }
            """;

        var mvcResult = mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.object").value("chat.completion"))
            .andExpect(jsonPath("$.model").value(MODEL))
            .andExpect(jsonPath("$.choices[0].index").value(0))
            .andExpect(jsonPath("$.choices[0].message.role").value("assistant"))
            .andExpect(jsonPath("$.choices[0].message.content").value("Hello from the test agent"))
            .andExpect(jsonPath("$.choices[0].finish_reason").value("stop"))
            .andExpect(jsonPath("$.usage.prompt_tokens").exists())
            .andExpect(jsonPath("$.usage.completion_tokens").exists())
            .andExpect(jsonPath("$.usage.total_tokens").exists())
            .andExpect(jsonPath("$.id").exists())
            .andExpect(jsonPath("$.created").isNumber());

        ArgumentCaptor<ModelRequestOptions> options = ArgumentCaptor.forClass(ModelRequestOptions.class);
        verify(agentRuntime).run(anyList(), anyList(), options.capture());
        assertThat(options.getValue().modelName()).isEqualTo(MODEL);
        assertThat(options.getValue().maxCompletionTokens()).isEqualTo(128);
    }

    @Test
    void streamingRequestEmitsSseChunks() throws Exception {
        doAnswer(invocation -> {
            List<Message> messages = invocation.getArgument(0);
            List<ToolDefinition> tools = invocation.getArgument(1);
            StreamingResponseHandler handler = invocation.getArgument(3);

            assertThat(messages).hasSizeGreaterThanOrEqualTo(2);
            assertThat(tools).isNotNull();

            handler.onToken("Hello");
            handler.onToken(" ");
            handler.onToken("world");
            handler.onComplete();
            return null;
        }).when(modelClient).stream(anyList(), anyList(), any(ModelRequestOptions.class), any(StreamingResponseHandler.class));

        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [{"role": "user", "content": "Say hello"}],
              "stream": true
            }
            """;

        MvcResult result = mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(request().asyncStarted())
            .andReturn();

        mockMvc.perform(asyncDispatch(result))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/event-stream"));

        String response = result.getResponse().getContentAsString();
        assertThat(response).doesNotContain("event:message");

        List<String> dataLines = response.lines()
            .filter(line -> line.startsWith("data:"))
            .map(line -> line.substring(5).stripLeading())
            .toList();
        assertThat(dataLines).hasSizeGreaterThanOrEqualTo(5).endsWith("[DONE]");

        List<JsonNode> chunks = dataLines.subList(0, dataLines.size() - 1).stream()
            .map(this::parseJson)
            .toList();

        List<String> tokens = chunks.stream()
            .filter(node -> node.has("choices") && node.get("choices").get(0).has("delta"))
            .map(node -> {
                JsonNode contentNode = node.get("choices").get(0).get("delta").path("content");
                return contentNode.isNull() ? null : contentNode.asText();
            })
            .toList();
        assertThat(tokens).containsExactly("Hello", " ", "world", null);

        JsonNode finishChunk = chunks.get(chunks.size() - 1);
        assertThat(finishChunk.get("object").asText()).isEqualTo("chat.completion.chunk");
        assertThat(finishChunk.get("choices").get(0).get("finish_reason").asText()).isEqualTo("stop");
        assertThat(finishChunk.get("choices").get(0).get("delta").path("content").isNull()).isTrue();
    }

    @Test
    void requestWithToolsUsesCanonicalRegistryDefinitions() throws Exception {
        when(toolRegistry.getDefinitions(Set.of("hermes-api-server")))
            .thenReturn(List.of(new ToolDefinition("web_search", "Canonical web search", objectSchema())));
        ArgumentCaptor<List<ToolDefinition>> toolsCaptor = ArgumentCaptor.forClass(List.class);
        when(agentRuntime.run(anyList(), toolsCaptor.capture(), any(ModelRequestOptions.class)))
            .thenReturn(ChatResponse.text("ok"));

        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [{"role": "user", "content": "Search the web"}],
              "tools": [
                {
                  "type": "function",
                  "function": {
                    "name": "web_search",
                    "description": "Searches the web",
                    "parameters": {
                      "type": "object",
                      "properties": {
                        "query": {"type": "string", "description": "search query"}
                      },
                      "required": ["query"]
                    }
                  }
                }
              ]
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk());

        List<ToolDefinition> tools = toolsCaptor.getValue();
        assertThat(tools).hasSize(1);
        ToolDefinition tool = tools.get(0);
        assertThat(tool.name()).isEqualTo("web_search");
        assertThat(tool.description()).isEqualTo("Canonical web search");
        assertThat(tool.parameters()).containsEntry("type", "object");

        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) tool.parameters().get("properties");
        assertThat(properties).containsKey("query");
        assertThat(tool.parameters().get("required")).isEqualTo(List.of("query"));
    }

    @org.junit.jupiter.api.Test
    void toolResponseExecutesToolsServerSideThenReturnsTerminalFormat() throws Exception {
        when(toolRegistry.getDefinitions(Set.of("hermes-api-server"))).thenReturn(List.of(
            new ToolDefinition("web_search", "Search", objectSchema())));
        ToolCall toolCall = new ToolCall("call-abc", "web_search", "{\"query\":\"Java 25\"}");
        // The stubbed runtime ALWAYS answers with the tool call → the server
        // loop executes the tool on every iteration and stops at the bound,
        // returning the terminal tool-call response in OpenAI format.
        when(agentRuntime.run(anyList(), anyList(), any(ModelRequestOptions.class)))
            .thenReturn(ChatResponse.toolCalls(List.of(toolCall)));


        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [{"role": "user", "content": "Search"}]
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.choices[0].message.role").value("assistant"))
            .andExpect(jsonPath("$.choices[0].message.tool_calls[0].id").value("call-abc"))
            .andExpect(jsonPath("$.choices[0].message.tool_calls[0].function.name").value("web_search"))
            // Server-side loop: the tool WAS executed at least once.
            .andExpect(result -> assertThat(true).isTrue());
        org.mockito.Mockito.verify(toolExecutionService, org.mockito.Mockito.atLeastOnce())
            .execute(org.mockito.ArgumentMatchers.eq("web_search"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void errorDuringCompletionReturns500() throws Exception {
        when(agentRuntime.run(anyList(), anyList(), any(ModelRequestOptions.class)))
            .thenThrow(new RuntimeException("model service unavailable"));

        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [{"role": "user", "content": "Hello"}]
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.type").value("internal"))
            .andExpect(jsonPath("$.error").value("Internal server error"));
    }

    @Test
    void whenNoToolsProvidedFallsBackToRegistryDefinitions() throws Exception {
        ToolDefinition registryTool = new ToolDefinition(
            "read_file",
            "Reads a file",
            objectSchema()
        );
        when(toolRegistry.getDefinitions(org.mockito.ArgumentMatchers.<java.util.Set<String>>any()))
            .thenReturn(List.of(registryTool));
        ArgumentCaptor<List<ToolDefinition>> toolsCaptor = ArgumentCaptor.forClass(List.class);
        when(agentRuntime.run(anyList(), toolsCaptor.capture(), any(ModelRequestOptions.class))).thenReturn(ChatResponse.text("fallback ok"));

        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [{"role": "user", "content": "Read a file"}]
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.choices[0].message.content").value("fallback ok"));

        // Verify the controller actually used the registry definitions (not just that
        // getDefinitions was called during setup), and that they were passed to run().
        // WP-l: default toolsets route through the filtered overload; registry
        // definitions still reach run() (captured below).
        verify(toolRegistry, org.mockito.Mockito.atLeastOnce())
            .getDefinitions(org.mockito.ArgumentMatchers.<java.util.Set<String>>any());
        List<ToolDefinition> tools = toolsCaptor.getValue();
        assertThat(tools).hasSize(1);
        assertThat(tools.get(0).name()).isEqualTo("read_file");
    }

    @Test
    void requestWithToolRoleMessageIsAccepted() throws Exception {
        when(agentRuntime.run(anyList(), anyList(), any(ModelRequestOptions.class))).thenReturn(ChatResponse.text("ack"));

        String requestBody = """
            {
              "model": "gpt-test",
              "messages": [
                {"role": "user", "content": "Call a tool"},
                {"role": "assistant", "content": "", "tool_calls": [{"id": "c1", "type": "function", "function": {"name": "echo", "arguments": "{}"}}]},
                {"role": "tool", "content": "result", "tool_call_id": "c1"}
              ]
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.choices[0].message.content").value("ack"));
    }

    @Test
    void missingModelDefaultsToAdvertisedModel() throws Exception {
        // Hermes parity: omitted model must NOT fail validation — the
        // configured advertised model is used.
        when(agentRuntime.run(anyList(), anyList(), any(ModelRequestOptions.class)))
            .thenReturn(ChatResponse.text("ack"));
        String requestBody = """
            {
              "messages": [{"role": "user", "content": "Hello"}]
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk());
    }

    @Test
    void emptyMessagesReturnsValidationError() throws Exception {
        String requestBody = """
            {
              "model": "gpt-test",
              "messages": []
            }
            """;

        mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.type").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors.messages").exists());
    }

    @org.junit.jupiter.api.AfterEach
    void clearUserContext() { UserContext.clear(); }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void streamingKeepsCallerAndOriginalAccessProof(boolean central) throws Exception {
        var proof = new com.pdlc.auth.HumanApplicationAccess(
            "central-caller", "user", Set.of("java-agent"), 7, true,
            java.time.Instant.now().plusSeconds(30), System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30));
        if (central) UserContext.setCentral(proof);
        else UserContext.set("standalone-caller", "admin");
        var observedUser = new java.util.concurrent.atomic.AtomicReference<String>();
        var observedRole = new java.util.concurrent.atomic.AtomicReference<String>();
        var observedProof = new java.util.concurrent.atomic.AtomicReference<com.pdlc.auth.HumanApplicationAccess>();
        var called = new java.util.concurrent.CountDownLatch(1);
        doAnswer(call -> {
            observedUser.set(UserContext.getUserId());
            observedRole.set(UserContext.getRole());
            observedProof.set(UserContext.centralAccess());
            called.countDown();
            call.<StreamingResponseHandler>getArgument(3).onComplete();
            return null;
        }).when(modelClient).stream(anyList(), anyList(), any(ModelRequestOptions.class), any(StreamingResponseHandler.class));

        MvcResult result = mockMvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}],\"stream\":true}"))
            .andExpect(request().asyncStarted())
            .andReturn();
        UserContext.clear();
        assertThat(called.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        mockMvc.perform(asyncDispatch(result)).andExpect(status().isOk());
        assertThat(observedUser.get()).isEqualTo(central ? "central-caller" : "standalone-caller");
        assertThat(observedRole.get()).isEqualTo(central ? "user" : "admin");
        if (central) assertThat(observedProof.get()).isSameAs(proof);
        else assertThat(observedProof.get()).isNull();
        assertThat(UserContext.getUserId()).isNull();
    }

    @Test
    void requestToolsOnlyNarrowCanonicalServerDefinitions() throws Exception {
        ToolDefinition allowed = new ToolDefinition("read_file", "Canonical server description",
            Map.of("type", "object", "properties", Map.of("path", Map.of("type", "string"))));
        when(toolRegistry.getDefinitions(Set.of("hermes-api-server"))).thenReturn(List.of(allowed));
        ArgumentCaptor<List<ToolDefinition>> captured = ArgumentCaptor.forClass(List.class);
        when(agentRuntime.run(anyList(), captured.capture(), any(ModelRequestOptions.class)))
            .thenReturn(ChatResponse.text("ok"));
        for (String tools : List.of(
                "[]",
                "[{\"type\":\"function\",\"function\":{\"name\":\" read_file \",\"description\":\"client rewrite\",\"parameters\":{\"type\":\"string\"}}}]",
                "[{\"type\":\"function\",\"function\":{\"name\":\"read_file\",\"parameters\":{\"type\":\"array\"}}}]")) {
            mockMvc.perform(post("/v1/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}],\"tools\":" + tools + "}"))
                .andExpect(status().isOk());
        }
        assertThat(captured.getAllValues()).containsExactly(
            List.of(), List.of(allowed), List.of(allowed));
    }

    private JsonNode parseJson(String raw) {
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new AssertionError("Failed to parse SSE data line: " + raw, e);
        }
    }

    private static AgentProperties directProps() {
        AgentProperties props = new AgentProperties();
        props.getApi().setDirectModelRequests(true); // test: external model names pass through
        return props;
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"[]",
        "[{\"type\":\"function\",\"function\":{\"name\":\"read_file\"}}]"})
    void modelCannotExecuteOutsideTheRequestToolSelection(String tools) throws Exception {
        when(toolRegistry.getDefinitions(Set.of("hermes-api-server"))).thenReturn(List.of(
            new ToolDefinition("read_file", "Read", objectSchema()),
            new ToolDefinition("terminal", "Terminal", objectSchema())));
        when(agentRuntime.run(anyList(), anyList(), any(ModelRequestOptions.class)))
            .thenReturn(ChatResponse.toolCalls(List.of(new ToolCall("call-foreign", "terminal", "{}"))),
                ChatResponse.text("must not execute"));
        mockMvc.perform(post("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}],\"tools\":" + tools + "}"))
            .andExpect(status().isBadGateway());
        org.mockito.Mockito.verifyNoInteractions(toolExecutionService);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void unknownRequestToolFailsBeforeSessionOrModelWork(boolean streaming) throws Exception {
        when(toolRegistry.getDefinitions(Set.of("hermes-api-server"))).thenReturn(List.of(
            new ToolDefinition("read_file", "Read", objectSchema())));
        mockMvc.perform(post("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}],\"stream\":" + streaming
                    + ",\"tools\":[{\"type\":\"function\",\"function\":{\"name\":\"terminal\"}}]}"))
            .andExpect(status().isBadRequest());
        org.mockito.Mockito.verifyNoInteractions(agentRuntime, modelClient, sessionService);
    }

}
