package com.azhukov.agent.config;

import com.azhukov.agent.api.GlobalExceptionHandler;
import com.azhukov.agent.core.security.ProfileDatabaseScope;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProfileRequestScopeTest {
    @Test
    void rejectsInvalidProfileInsteadOfSelectingDefault() throws Exception {
        class Registry extends InterceptorRegistry {
            List<Object> registered() { return getInterceptors(); }
        }
        var registry = new Registry();
        new ProfileRequestScope(new AgentProperties()).addInterceptors(registry);
        var mvc = MockMvcBuilders.standaloneSetup(new Probe())
            .setControllerAdvice(new GlobalExceptionHandler())
            .addInterceptors(registry.registered().stream().filter(HandlerInterceptor.class::isInstance)
                .map(HandlerInterceptor.class::cast).toArray(HandlerInterceptor[]::new))
            .build();
        mvc.perform(get("/scope-probe").param("profile", "bad!"))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/scope-probe").param("profile", "bad!").accept("text/event-stream"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("text/event-stream"))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:error")));
        mvc.perform(get("/scope-probe").param("profile", "Research"))
            .andExpect(status().isOk()).andExpect(content().string("research"));
        mvc.perform(get("/scope-probe"))
            .andExpect(status().isOk()).andExpect(content().string("default"));
        assertThat(ProfileDatabaseScope.current()).isNull();
    }

    @RestController
    static class Probe {
        @GetMapping("/scope-probe")
        String scope(@RequestParam(name = "profile", required = false) String profile) {
            return ProfileDatabaseScope.current();
        }
    }
}
