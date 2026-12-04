package com.azhukov.agent.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.MissingPathVariableException;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Verifies actual MVC argument binding and redaction through the advice, including SSE errors. */
class GlobalExceptionHandlerBindingTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new BindingController())
            .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/binding/not-a-uuid", "/binding/not-a-uuid/messages",
        "/binding?limit=invalid", "/binding?offset=invalid", "/required"
    })
    void malformedOrMissingParametersReturnSafe400(String path) throws Exception {
        MvcResult result = mvc.perform(get(path))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.type").value("bad_request"))
            .andExpect(jsonPath("$.error").value("Invalid or missing request parameter"))
            .andReturn();
        assertThat(result.getResponse().getContentAsString())
            .doesNotContain("java.util.UUID", "NumberFormatException", "not-a-uuid");
    }

    @Test
    void validParametersStillReachController() throws Exception {
        mvc.perform(get("/binding/550e8400-e29b-41d4-a716-446655440000"))
            .andExpect(status().isOk());
        mvc.perform(get("/binding?limit=2&offset=1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.limit").value(2));
    }

    @ParameterizedTest
    @CsvSource({
        "/missing-route-variable, application/json",
        "/missing-route-variable, text/event-stream",
        "/unsupported-parameter?value=valid-input, application/json",
        "/unsupported-parameter?value=valid-input, text/event-stream"
    })
    void internalBindingFailuresRemainSafe500(String path, String accept) throws Exception {
        MvcResult result = mvc.perform(get(path).header("Accept", accept))
            .andExpect(status().isInternalServerError()).andReturn();
        assertThat(result.getResolvedException()).isInstanceOfAny(
            ConversionNotSupportedException.class, MissingPathVariableException.class);
        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("java.lang.Runnable", "valid-input", "Required URI template variable");
        if (accept.equals(MediaType.TEXT_EVENT_STREAM_VALUE)) {
            assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
            assertThat(body).startsWith("event:error\ndata:").endsWith("\n\n");
            body = body.lines().filter(line -> line.startsWith("data:")).findFirst().orElseThrow().substring(5);
        } else {
            assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        }
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        assertThat(payload.path("type").asText()).isEqualTo("internal");
        assertThat(payload.path("error").asText()).isEqualTo("Internal server error");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "text/event-stream"})
    void requiredPathValueConvertedToNullRemains400(String accept) throws Exception {
        DefaultFormattingConversionService conversion = new DefaultFormattingConversionService();
        conversion.addConverter(String.class, UUID.class, value -> null);
        MockMvc customMvc = MockMvcBuilders.standaloneSetup(new BindingController())
            .setConversionService(conversion).setControllerAdvice(new GlobalExceptionHandler()).build();
        MvcResult result = customMvc.perform(get("/binding/null-value").header("Accept", accept))
            .andExpect(status().isBadRequest()).andReturn();
        assertThat(result.getResolvedException()).isInstanceOf(MissingPathVariableException.class);
        assertThat(((MissingPathVariableException) result.getResolvedException()).isMissingAfterConversion()).isTrue();
        assertThat(result.getResponse().getContentAsString())
            .contains("bad_request", "Invalid or missing request parameter").doesNotContain("internal");
    }

    @Test
    void springAccessDenialReturnsForbidden() throws Exception {
        mvc.perform(get("/access-denied"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.type").value("forbidden"))
            .andExpect(jsonPath("$.error").value("Current application access required"));
    }

    @Test
    void springAccessDenialUsesSseErrorFrame() throws Exception {
        MvcResult result = mvc.perform(get("/access-denied").accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isForbidden()).andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(result.getResponse().getContentAsString())
            .contains("event:error", "forbidden", "Current application access required");
    }

    @Test
    void emptyAccessDenialMessageIsSafeForJsonAndSse() throws Exception {
        mvc.perform(get("/access-denied-empty"))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("Access denied"));
        MvcResult result = mvc.perform(get("/access-denied-empty").accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isForbidden()).andReturn();
        assertThat(result.getResponse().getContentAsString()).contains("event:error", "Access denied");
    }

    @Test
    void customHttpStatusIsPreservedForJsonAndSse() throws Exception {
        mvc.perform(get("/custom-status"))
            .andExpect(status().is(499))
            .andExpect(jsonPath("$.error").value("Client closed request"));
        MvcResult result = mvc.perform(get("/custom-status").accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().is(499)).andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(result.getResponse().getContentAsString())
            .contains("event:error", "Client closed request");
    }

    @Test
    void unexpectedExceptionDoesNotExposeDiagnostics() throws Exception {
        mvc.perform(get("/failure"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.type").value("internal"))
            .andExpect(jsonPath("$.error").value("Internal server error"));
    }

    @Test
    void unexpectedStreamingExceptionEmitsSafeTerminalError() throws Exception {
        MvcResult result = mvc.perform(get("/failure").accept(MediaType.TEXT_EVENT_STREAM))
            .andReturn();
        if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andReturn();
        }
        assertThat(result.getResponse().getContentAsString())
            .contains("event:error", "Internal server error")
            .doesNotContain("private-diagnostic", "private-token");
        assertThat(result.getResponse().getStatus()).isEqualTo(500);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
    }

    @Test
    void streamingBindingErrorEmitsSafe400() throws Exception {
        MvcResult result = mvc.perform(get("/binding/not-a-uuid").accept(MediaType.TEXT_EVENT_STREAM))
            .andReturn();
        if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andReturn();
        }
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getContentAsString())
            .contains("event:error", "bad_request", "Invalid or missing request parameter")
            .doesNotContain("java.util.UUID", "not-a-uuid");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "*/*", "application/json, text/event-stream;q=0.2",
        "text/event-stream;q=0, */*;q=0.8", "text/*, application/json"})
    void jsonClientsKeepJsonErrors(String accept) throws Exception {
        mvc.perform(get("/failure").header("Accept", accept))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.type").value("internal"))
            .andExpect(jsonPath("$.error").value("Internal server error"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "application/json;q=0, */*;q=0.8, text/event-stream;q=0.5",
        "application/json;q=0.4, application/*;q=1, text/event-stream;q=0.8"
    })
    void specificJsonQualityOverridesWildcardBeforeChoosingTerminalStream(String accept) throws Exception {
        MvcResult result = mvc.perform(get("/failure").header("Accept", accept)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(500);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(result.getResponse().getContentAsString()).contains("event:error", "Internal server error");
    }

    @Test
    void domainStreamingErrorKeepsItsStatusAndMessage() throws Exception {
        MvcResult result = mvc.perform(get("/agent-failure").accept(MediaType.TEXT_EVENT_STREAM)).andReturn();
        if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andReturn();
        }
        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(result.getResponse().getContentAsString()).contains("event:error", "agent", "Session not found");
    }

    @RestController
    static class BindingController {
        @GetMapping("/missing-route-variable")
        String missingRouteVariable(@PathVariable("id") String id) {
            return id;
        }

        @GetMapping("/unsupported-parameter")
        String unsupportedParameter(@RequestParam("value") Runnable value) {
            return "ok";
        }

        @GetMapping({"/binding/{id}", "/binding/{id}/messages"})
        Map<String, Object> session(@PathVariable("id") UUID id) {
            return Map.of("id", id);
        }

        @GetMapping("/binding")
        Map<String, Object> list(@RequestParam(name = "limit", defaultValue = "10") int limit,
                                 @RequestParam(name = "offset", defaultValue = "0") int offset) {
            return Map.of("limit", limit, "offset", offset);
        }

        @GetMapping("/required")
        Map<String, Object> required(@RequestParam("limit") int limit) {
            return Map.of("limit", limit);
        }

        @GetMapping("/custom-status")
        void customStatus() {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatusCode.valueOf(499), "Client closed request");
        }

        @GetMapping("/access-denied-empty")
        void accessDeniedEmpty() {
            throw new org.springframework.security.access.AccessDeniedException(null);
        }

        @GetMapping("/access-denied")
        void accessDenied() {
            throw new org.springframework.security.access.AccessDeniedException("Current application access required");
        }

        @GetMapping("/failure")
        void failure() {
            throw new RuntimeException("private-diagnostic credential=private-token");
        }

        @GetMapping("/agent-failure")
        void agentFailure() {
            throw new AgentException(org.springframework.http.HttpStatus.NOT_FOUND, "Session not found");
        }
    }
}
