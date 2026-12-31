package com.prem.taskforge;

import com.prem.taskforge.job.JobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@PostgresTest
class AccessTest {
    @Autowired WebApplicationContext context;
    @Autowired JobRepository jobs;

    @Test
    void privateQueue() throws Exception {
        MockMvc api = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        api.perform(get("/jobs")).andExpect(status().isUnauthorized());
        api.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP")).andExpect(jsonPath("$.components").doesNotExist());
        api.perform(get("/session")).andExpect(jsonPath("$.csrf").isNotEmpty());
        String pass = "only-for-tests-123";
        api.perform(post("/register").with(csrf()).param("username","alice").param("password",pass))
                .andExpect(status().isCreated());
        MockHttpSession session = (MockHttpSession) api.perform(post("/login").with(csrf())
                .param("username","alice").param("password",pass)).andExpect(status().isNoContent())
                .andReturn().getRequest().getSession();
        api.perform(post("/jobs").session(session)).andExpect(status().isForbidden());
        api.perform(get("/api/jobs").session(session)).andExpect(status().isUnauthorized());
        var issued = api.perform(post("/account/key").session(session).with(csrf()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + new tools.jackson.databind.ObjectMapper().readTree(issued).get("key").asString();
        api.perform(get("/api/jobs").header("Authorization", bearer)).andExpect(status().isOk());
        api.perform(post("/jobs").session(session).with(csrf()).contentType("application/json")
                .content("{\"name\":\"private\"}")).andExpect(status().isCreated());
        Long id = jobs.findTop50ByOwnerNameOrderByIdDesc("alice").get(0).getId();
        api.perform(get("/api/jobs/"+id).header("Authorization", bearer)).andExpect(status().isOk());
        api.perform(delete("/account/key").session(session).with(csrf())).andExpect(status().isOk());
        api.perform(get("/api/jobs").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        api.perform(get("/jobs").with(user("bob"))).andExpect(content().json("[]"));
        api.perform(get("/jobs/"+id).with(user("bob"))).andExpect(status().isNotFound());
        api.perform(post("/jobs/"+id+"/cancel").with(user("bob")).with(csrf())).andExpect(status().isNotFound());
        api.perform(post("/jobs").with(user("bob")).with(csrf()).contentType("application/json")
                .content("{\"name\":\"test\",\"dependsOnId\":"+id+"}")).andExpect(status().isBadRequest());
        api.perform(post("/jobs/"+id+"/cancel").session(session).with(csrf())).andExpect(status().isOk());
        api.perform(post("/logout").session(session).with(csrf())).andExpect(status().isNoContent());
    }

    @Test
    void rateWindowsAreIndependent() {
        var limit = new RequestLimits.Window(1);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        org.junit.jupiter.api.Assertions.assertTrue(limit.allow("a", 61, response));
        org.junit.jupiter.api.Assertions.assertFalse(limit.allow("a", 62, response));
        org.junit.jupiter.api.Assertions.assertEquals(429, response.getStatus());
        org.junit.jupiter.api.Assertions.assertTrue(limit.allow("b", 62, response));
        org.junit.jupiter.api.Assertions.assertTrue(limit.allow("a", 120, response));
    }
}
