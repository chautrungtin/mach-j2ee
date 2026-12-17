package vn.kehoach;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigInteger;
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
    @WithMockUser(username="admin",roles = "ADMIN")
    void adminStillNeedsCsrf() throws Exception {
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON)
                .content(project("NO_TOKEN").toString())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/projects/1?version=0").with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username="viewer", roles = "VIEWER")
    void viewerCanReadButCannotChangeRecords() throws Exception {
        JsonNode data = portfolio();
        assertThat(data.required("projects").size()).isOne();
        assertThat(data.required("projects").get(0).hasNonNull("budget")).isFalse();
        assertThat(data.path("costs").size()).isZero();
        assertThat(data.path("events").size()).isZero();
        for (JsonNode person : data.required("people")) assertThat(person.hasNonNull("rate")).isFalse();
        mvc.perform(write(post("/api/costs"), json.createObjectNode())).andExpect(status().isForbidden());
        for (String kind : new String[]{"projects", "people", "tasks", "risks"}) {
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
    @WithMockUser(username = "member", roles = "MEMBER")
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
        mvc.perform(write(put(url), task.deepCopy().put("title","Đổi phạm vi")))
                .andExpect(status().isForbidden());
        ObjectNode colleague = (ObjectNode) data.required("tasks").required(1);
        assertThat(colleague.required("personId")).isNotEqualTo(task.required("personId"));
        mvc.perform(write(put("/api/tasks/" + colleague.required("id").asLong()), colleague.put("spent",2)))
                .andExpect(status().isForbidden());
        task.put("spent", 6.25);
        mvc.perform(write(put(url), task)).andExpect(status().isOk())
                .andExpect(jsonPath("$.spent").value(6.25));
        JsonNode adminData = json.readTree(mvc.perform(get("/api/data").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        JsonNode event = adminData.required("events").required(0);
        assertThat(event.required("actor").asText()).isEqualTo("member");
        assertThat(event.required("after").required("spent").asDouble()).isEqualTo(6.25);
        assertThat(event.required("before").required("spent").asDouble()).isNotEqualTo(6.25);
    }

    @Test
    @WithMockUser(username="admin",roles = "ADMIN")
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
    @WithMockUser(username="admin",roles = "ADMIN")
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
    @WithMockUser(username="admin",roles = "ADMIN")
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

    private JsonNode read(String path) throws Exception {
        return json.readTree(mvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
    }

    @Test
    @WithMockUser(username="member",roles="MEMBER")
    void projectScopeAppliesToSummarySearchAndWorkload() throws Exception {
        JsonNode data = portfolio();
        assertThat(data.required("projects").size()).isOne();
        assertThat(data.has("totals")).isFalse();
        long visible = data.required("projects").required(0).required("id").asLong();
        for (String key : new String[]{"tasks","risks","focusTasks","taskCounts"}) {
            for (JsonNode row : data.required(key)) {
                assertThat(row.required("projectId").asLong()).isEqualTo(visible);
            }
        }
        JsonNode admin = json.readTree(mvc.perform(get("/api/data").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        long hidden = admin.required("projects").required(1).required("id").asLong();
        assertThat(read("/api/tasks-page?projectId=" + hidden).required("items").size()).isZero();
        for (JsonNode task : admin.required("tasks")) {
            if (task.required("projectId").asLong() == hidden) {
                mvc.perform(write(put("/api/tasks/" + task.required("id").asLong()), task))
                        .andExpect(status().isForbidden());
                break;
            }
        }
        for (JsonNode item : read("/api/workload?start=2027-02-01")) {
            assertThat(item.has("rate")).isFalse();
            assertThat(item.has("estimate")).isFalse();
        }
        mvc.perform(get("/api/accounts")).andExpect(status().isForbidden());
        mvc.perform(write(post("/api/lock"),json.createObjectNode().put("month","2025-12")))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username="admin",roles="ADMIN")
    void cursorPagesDoNotSkipOrRepeatAndFiltersIncludeBothEndDates() throws Exception {
        JsonNode rows = portfolio().required("tasks");
        long projectId = rows.get(0).required("projectId").asLong();
        String url = "/api/tasks-page?projectId=" + projectId;
        JsonNode first = read(url + "&limit=3");
        assertThat(first.required("items").size()).isEqualTo(3);
        assertThat(first.required("next")).isEqualTo(first.get("items").get(2).get("id"));
        JsonNode second = read(url + "&limit=5&after=" + first.get("next").asLong());
        assertThat(second.required("items").size()).isEqualTo(5);
        assertThat(second.required("next").isNull()).isTrue();
        for (int i=0;i<8;i++) {
            JsonNode task = (i<3 ? first : second).get("items").get(i<3 ? i : i-3);
            assertThat(task).isEqualTo(rows.get(i));
        }
        JsonNode row = rows.get(0);
        for (String field : new String[]{"start","end"}) {
            String date = row.get(field).asText();
            JsonNode overlap = read(url + "&from=" + date + "&to=" + date);
            assertThat(overlap.required("items").get(0)).isEqualTo(row);
        }
        mvc.perform(get("/api/tasks-page?limit=201")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/tasks-page?after=-1")).andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    @WithMockUser(username="admin",roles="ADMIN")
    void totalsStayExactBeyondJavascriptSafeIntegers() throws Exception {
        BigInteger initial = new BigInteger(portfolio().required("totals").required("budget").asText());
        long max = 999999999999999L;
        for (int i=0;i<11;i++) create("projects",project("BIG_"+i).put("budget",max));
        JsonNode budget = portfolio().required("totals").required("budget");
        assertThat(budget.isTextual()).isTrue();
        assertThat(budget.asText()).isEqualTo(initial.add(BigInteger.valueOf(max*11)).toString());
    }

    @Test
    @Transactional
    @WithMockUser(username="admin",roles="ADMIN")
    void approvalAndClosureProtectTheLedger() throws Exception {
        long projectId = create("projects", project("QA_COST")
                .put("start","2025-01-01").put("end","2025-12-31")).get("id").asLong();
        ObjectNode consultant = (ObjectNode)create("people", json.createObjectNode().put("name","An")
                .put("role","Tư vấn").put("capacity",40).put("rate",200000));
        long consultantId = consultant.required("id").asLong();
        create("tasks",json.createObjectNode().put("title","Xác nhận kế hoạch").put("projectId",projectId)
                .put("personId",consultantId).put("status","TODO").put("priority","MEDIUM")
                .put("hours",40).put("spent",0).put("start","2025-06-30").put("end","2025-07-04"));
        var amount = 4294967297L;
        var initial = portfolio().required("totals").required("spent").asLong();
        ObjectNode cost = (ObjectNode)create("costs", json.createObjectNode().put("projectId",projectId)
                .put("title","Giấy phép").put("date","2025-06-30").put("category","Phần mềm")
                .put("amount",amount).put("status","PENDING"));
        assertThat(cost.get("status").asText()).isEqualTo("PENDING");
        assertThat(portfolio().get("totals").get("spent").asLong()).isEqualTo(initial);
        String url = "/api/costs/" + cost.get("id").asLong();
        mvc.perform(write(post("/api/lock"), json.createObjectNode().put("month","2025-06")))
                .andExpect(status().isConflict());
        var approved = mvc.perform(write(put(url),cost.put("status","APPROVED")))
                .andExpect(status().isOk()).andReturn();
        ObjectNode saved = (ObjectNode)json.readTree(approved.getResponse().getContentAsByteArray());
        JsonNode data = portfolio();
        assertThat(data.get("totals").get("spent").asText()).isEqualTo(Long.toString(initial+amount));
        JsonNode event = data.get("events").get(0);
        assertThat(event.required("before").required("status").asText()).isEqualTo("PENDING");
        assertThat(event.required("after").required("status").asText()).isEqualTo("APPROVED");
        ObjectNode rejected = (ObjectNode)create("costs",cost.deepCopy().put("title","Chi trùng"));
        assertThat(rejected.get("status").asText()).isEqualTo("PENDING");
        mvc.perform(write(put("/api/costs/"+rejected.get("id").asLong()),rejected.put("status","REJECTED")))
                .andExpect(status().isOk());
        mvc.perform(write(post("/api/lock"),json.createObjectNode().put("month","2025-06")))
                .andExpect(status().is2xxSuccessful());
        assertThat(portfolio().get("lockedThrough").asText()).isEqualTo("2025-06");
        mvc.perform(write(put("/api/people/"+consultantId), consultant.put("rate",250000)))
                .andExpect(status().isOk());
        JsonNode boundaryWeek = workload(consultantId,"2025-06-30");
        assertThat(boundaryWeek.get("rate").asLong()).isEqualTo(200000);
        // One closed day at the old rate plus four open days at the new rate.
        assertThat(boundaryWeek.get("estimate").asText()).isEqualTo("9600000");
        assertThat(workload(consultantId,"2025-07-07").get("rate").asLong()).isEqualTo(250000);
        mvc.perform(write(put(url),saved.put("amount",100))).andExpect(status().isConflict());
        mvc.perform(delete(url+"?version="+saved.get("version").asLong()).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(write(post("/api/costs"),cost.put("status","PENDING"))).andExpect(status().isConflict());
        assertThat(portfolio().get("totals").get("spent").asText()).isEqualTo(Long.toString(initial+amount));
    }

    private JsonNode workload(long personId,String monday) throws Exception {
        for (JsonNode row : read("/api/workload?start="+monday)) {
            if (row.required("personId").asLong()==personId) return row;
        }
        throw new AssertionError("Missing staff member");
    }

    @Test
    @Transactional
    @WithMockUser(username="admin",roles="ADMIN")
    void holidaysReduceWorkingCapacityAndCanBeRemoved() throws Exception {
        long personId = create("people",json.createObjectNode().put("name","Quỳnh")
                .put("role","Kiểm thử").put("capacity",40).put("rate",230000)).get("id").asLong();
        long projectId = create("projects",project("QA_WEEK")).get("id").asLong();
        create("tasks",json.createObjectNode().put("title","Kiểm tra giao diện").put("projectId",projectId)
                .put("personId",personId).put("status","TODO").put("priority","HIGH")
                .put("hours",16).put("spent",0).put("start","2027-02-01").put("end","2027-02-05"));
        assertThat(workload(personId,"2027-02-01").get("capacity").asDouble()).isEqualTo(40);
        ObjectNode holiday = json.createObjectNode().put("title","Nghỉ phép").put("date","2027-02-03")
                .put("personId",personId);
        mvc.perform(write(post("/api/holidays"),holiday)).andExpect(status().is2xxSuccessful());
        JsonNode week = workload(personId,"2027-02-01");
        assertThat(week.get("capacity").asDouble()).isEqualTo(32);
        assertThat(week.get("allocated").asDouble()).isEqualTo(16);
        assertThat(week.get("estimate").asLong()).isEqualTo(3680000);
        long id = 0;
        for (JsonNode day : portfolio().required("holidays")) {
            if (day.get("personId").asLong()==personId) id=day.get("id").asLong();
        }
        assertThat(id).isPositive();
        mvc.perform(delete("/api/holidays/"+id).with(csrf())).andExpect(status().is2xxSuccessful());
        assertThat(workload(personId,"2027-02-01").get("capacity").asDouble()).isEqualTo(40);
    }
}
