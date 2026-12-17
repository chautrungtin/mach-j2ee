package vn.kehoach;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:kiem_dinh;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class PortfolioTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private JsonNode portfolio() throws Exception {
        byte[] body = mvc.perform(get("/api/data"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return json.readTree(body);
    }

    private MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, JsonNode data) {
        return request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(data.toString());
    }

    private ObjectNode project(String code) {
        return json.createObjectNode().put("code", code).put("name", "Cổng dịch vụ đối tác")
                .put("budget", 4500000000L).put("status", "ACTIVE").put("description", "Đợt 1")
                .put("start", "2027-02-01").put("end", "2027-04-30");
    }

    @Test
    void anonymousCannotReadPortfolio() throws Exception {
        mvc.perform(get("/api/data").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void browserLoginRenewsTokenAndLogoutInvalidatesSession() throws Exception {
        var before = mvc.perform(get("/api/session")).andExpect(status().isOk())
                .andExpect(jsonPath("$.user").value("")).andReturn();
        var session = (MockHttpSession) before.getRequest().getSession(false);
        String token = json.readTree(before.getResponse().getContentAsByteArray()).required("csrf").asText();
        mvc.perform(post("/login").session(session).header("X-CSRF-TOKEN", token)
                        .param("username", "admin").param("password", "DuAn@2026"))
                .andExpect(status().isNoContent());
        var after = mvc.perform(get("/api/session").session(session))
                .andExpect(jsonPath("$.role").value("ADMIN")).andReturn();
        String renewed = json.readTree(after.getResponse().getContentAsByteArray()).required("csrf").asText();
        mvc.perform(post("/logout").session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session).header("X-CSRF-TOKEN", renewed))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminStillNeedsCsrf() throws Exception {
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON)
                .content(project("NO_TOKEN").toString())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/projects/1?version=0").with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "VIEWER")
    void viewerCanReadButCannotChangeRecords() throws Exception {
        JsonNode data = portfolio();
        for (String kind : new String[]{"projects", "people", "tasks", "costs", "risks"}) {
            JsonNode row = data.required(kind).required(0);
            String url = "/api/" + kind;
            String path = url + "/" + row.required("id").asLong();
            mvc.perform(write(post(url), row)).andExpect(status().isForbidden());
            mvc.perform(write(put(path), row)).andExpect(status().isForbidden());
            mvc.perform(delete(path).param("version", row.required("version").asText()).with(csrf()))
                    .andExpect(status().isForbidden());
        }
    }

    private JsonNode create(String kind, JsonNode data) throws Exception {
        byte[] body = mvc.perform(write(post("/api/" + kind), data)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray();
        JsonNode saved = json.readTree(body);
        assertThat(saved.required("id").asLong()).isPositive();
        assertThat(saved.required("version").asLong()).isZero();
        return saved;
    }

    @Test
    @WithMockUser(username = "huy", roles = "MEMBER")
    void memberCanUpdateTaskButCannotCreateDeleteOrEditBudget() throws Exception {
        JsonNode data = portfolio();
        ObjectNode task = (ObjectNode) data.required("tasks").required(0);
        String url = "/api/tasks/" + task.required("id").asLong();
        JsonNode project = data.required("projects").required(0);
        mvc.perform(write(put("/api/projects/" + project.required("id").asLong()), project))
                .andExpect(status().isForbidden());
        mvc.perform(write(post("/api/tasks"), task)).andExpect(status().isForbidden());
        mvc.perform(delete(url).param("version", task.required("version").asText()).with(csrf()))
                .andExpect(status().isForbidden());
        task.put("spent", 6.25);
        mvc.perform(write(put(url), task)).andExpect(status().isOk())
                .andExpect(jsonPath("$.spent").value(6.25));
        assertThat(portfolio().required("events").required(0).required("actor").asText()).isEqualTo("huy");
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void optimisticLockProtectsUpdatesAndDeletes() throws Exception {
        ObjectNode original = project("QA_LOCK");
        JsonNode saved = create("projects", original);
        assertThat(saved.required("budget").asLong()).isEqualTo(4500000000L);
        String url = "/api/projects/" + saved.required("id").asLong();
        ObjectNode update = original.put("version", 0).put("name", "Cổng nội bộ");
        mvc.perform(write(put(url), update)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        JsonNode events = portfolio().required("events");
        mvc.perform(write(put(url), update.put("name", "Bản cũ"))).andExpect(status().isConflict());
        mvc.perform(delete(url + "?version=0").with(csrf())).andExpect(status().isConflict());
        assertThat(portfolio().required("events")).isEqualTo(events);
        mvc.perform(delete(url + "?version=1").with(csrf())).andExpect(status().isNoContent());
        for (JsonNode row : portfolio().required("projects")) {
            assertThat(row.required("code").asText()).isNotEqualTo("QA_LOCK");
        }
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsInvalidPortfolioRecords() throws Exception {
        for (JsonNode bad : new JsonNode[] {
                project("QA_LATE").put("start", "2027-05-01"),
                project("QA_NEG").put("budget", -1),
                project("QA_DEC").put("budget", 2.75),
                project("QA_STATUS").put("status", "RUNNING"),
                project("QA SPACE"),
                project("QA_EMPTY").put("name", "  ")
        }) {
            mvc.perform(write(post("/api/projects"), bad)).andExpect(status().isBadRequest());
        }
        ObjectNode person = json.createObjectNode().put("name", "Hà").put("role", "Kiểm thử")
                .put("capacity", 169).put("rate", 200000);
        mvc.perform(write(post("/api/people"), person)).andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void protectsLinkedRecordsAndScheduleBoundaries() throws Exception {
        ObjectNode project = project("QA_DATES");
        long projectId = create("projects", project).required("id").asLong();
        long personId = create("people", json.createObjectNode().put("name", "Lan")
                .put("role", "Kiểm thử").put("capacity", 32).put("rate", 250000)).required("id").asLong();
        ObjectNode task = json.createObjectNode().put("title", "Đối soát giao dịch")
                .put("projectId", projectId).put("personId", personId)
                .put("start", "2027-04-06").put("end", "2027-05-01")
                .put("priority", "HIGH").put("status", "DOING").put("hours", 14.5).put("spent", 0);
        mvc.perform(write(post("/api/tasks"), task)).andExpect(status().isBadRequest());
        create("tasks", task.put("end", "2027-04-30"));
        mvc.perform(write(put("/api/projects/" + projectId), project.put("version", 0).put("end", "2027-04-15")))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/projects/" + projectId + "?version=0").with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/people/" + personId + "?version=0").with(csrf()))
                .andExpect(status().isConflict());
        ObjectNode risk = json.createObjectNode().put("projectId", projectId).put("personId", personId)
                .put("title", "Chậm bàn giao").put("status", "OPEN").put("impact", 5).put("probability", 6);
        mvc.perform(write(post("/api/risks"), risk)).andExpect(status().isBadRequest());
        create("risks", risk.put("probability", 5));
        ObjectNode cost = json.createObjectNode().put("projectId", projectId).put("title", "Máy chủ")
                .put("date", "2027-04-12").put("amount", 0).put("category", "Hạ tầng");
        mvc.perform(write(post("/api/costs"), cost)).andExpect(status().isBadRequest());
        create("costs", cost.put("amount", 9500000));
    }
}
