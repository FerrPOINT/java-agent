package com.azhukov.agent.config;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Exercises Springdoc generation against a minimal, isolated MVC application. */
@Tag("slow")
@SpringBootTest(classes = OpenApiEndpointTest.Application.class, properties = {
    "springdoc.api-docs.path=/api-docs",
    "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration"
})
@AutoConfigureMockMvc(addFilters = false)
class OpenApiEndpointTest {
    @Autowired MockMvc mvc;

    @Test
    void generatesDocumentWithCanonicalErrorSchema() throws Exception {
        mvc.perform(get("/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paths['/openapi-probe'].get.responses['400']").exists())
            .andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.type").exists())
            .andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.error").exists());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({OpenApiErrorContractConfig.class, Probe.class})
    static class Application { }

    @RestController
    static class Probe {
        @GetMapping("/openapi-probe")
        String probe() { return "ok"; }
    }
}
