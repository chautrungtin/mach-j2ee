package vn.kehoach;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:review;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username="admin",roles="ADMIN")
class SecurityReviewTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    long project, hidden, person, owned, colleague, other;
    String start;

    private long number(String sql,Object... args) {
        return db.queryForObject(sql,Long.class,args);
    }

    @BeforeEach void locateDemoRows() {
        project=number("SELECT project_id FROM project_members WHERE username='member'");
        hidden=number("SELECT MIN(id) FROM projects WHERE id<>?",project);
        person=number("SELECT person_id FROM accounts WHERE username='member'");
        owned=number("SELECT MIN(id) FROM tasks WHERE project_id=? AND person_id=?",project,person);
        colleague=number("SELECT MIN(id) FROM tasks WHERE project_id=? AND person_id<>?",project,person);
        other=number("SELECT MIN(id) FROM tasks WHERE project_id=?",hidden);
        start=db.queryForObject("SELECT start_date FROM tasks WHERE id=?",LocalDate.class,owned).toString();
    }

    private MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,JsonNode payload) {
        return request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload.toString());
    }

    private ObjectNode entry(String type,String state) {
        return json.createObjectNode().put("projectId",project).put("personId",person).put("start",start)
                .put("title","Rà soát bàn giao").put("type",type).put("status",state).put("taskId",owned);
    }

    private ObjectNode create(ObjectNode data) throws Exception {
        return (ObjectNode)json.readTree(mvc.perform(body(post("/api/pm"),data))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
    }

    @Test void planAndPmSearchNeverReturnAnotherProjectsRecords() throws Exception {
        for(long id:new long[]{project,hidden}) {
            mvc.perform(body(post("/api/plans/"+id+"/baseline"),json.createObjectNode().put("label","Mốc "+id)))
                    .andExpect(status().isCreated());
        }
        long alien=number("SELECT MAX(id) FROM baselines WHERE project_id=?",hidden);
        create(entry("COMMENT","LOGGED").put("projectId",hidden).put("taskId",other).put("title","Ghi chú riêng"));
        for(String login:new String[]{"member","viewer"}) {
            var account=user(login).roles(login.equals("viewer")?"VIEWER":"MEMBER");
            mvc.perform(get("/api/pm?projectId="+hidden).with(account)).andExpect(status().isForbidden());
            mvc.perform(get("/api/pm?projectId="+project+"&taskId="+other).with(account))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
                    .andExpect(jsonPath("$.taskTitles").isEmpty()).andExpect(jsonPath("$.total").value(0));
            mvc.perform(get("/api/plans/"+hidden).with(account)).andExpect(status().isForbidden());
            mvc.perform(get("/api/plans/"+project+"?baseline="+alien).with(account)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/plans/"+project).with(account)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.budget").doesNotExist())
                    .andExpect(jsonPath("$.versions[0].budget").doesNotExist());
        }
    }

    @Test void pmRequiresRealMembershipAndAccountIdentity() throws Exception {
        var member=user("member").roles("MEMBER");
        var comment=entry("COMMENT","LOGGED");
        long oldCount=number("SELECT COUNT(*) FROM pm_records");
        mvc.perform(body(post("/api/pm"),comment.deepCopy().put("personId",
                        number("SELECT person_id FROM tasks WHERE id=?",colleague))).with(member))
                .andExpect(status().isForbidden());
        mvc.perform(body(post("/api/pm"),comment.deepCopy().put("author","admin")).with(member))
                .andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/pm"),comment.deepCopy().put("projectId",hidden).put("taskId",other)).with(member))
                .andExpect(status().isForbidden());
        mvc.perform(body(post("/api/pm"),comment.deepCopy().put("taskId",other)).with(member))
                .andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/pm"),comment).with(user("viewer").roles("VIEWER")))
                .andExpect(status().isForbidden());
        assertThat(number("SELECT COUNT(*) FROM pm_records")).isEqualTo(oldCount);
        mvc.perform(body(post("/api/pm"),comment).with(member))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.author").value("member"));
        db.update("DELETE FROM project_members WHERE username='member'");
        mvc.perform(body(post("/api/pm"),comment).with(member)).andExpect(status().isForbidden());
        mvc.perform(get("/api/pm?projectId="+project).with(member)).andExpect(status().isForbidden());
        mvc.perform(get("/api/plans/"+project).with(member)).andExpect(status().isForbidden());
    }

    @Test void timeSheetMustBelongToMemberAndCannotBeSelfApproved() throws Exception {
        var member=user("member").roles("MEMBER");
        var sheet=entry("TIME","PENDING").put("hours",3);
        mvc.perform(body(post("/api/pm"),sheet.deepCopy().put("taskId",colleague)).with(member))
                .andExpect(status().isForbidden());
        var result=mvc.perform(body(post("/api/pm"),sheet).with(member))
                .andExpect(status().isCreated()).andReturn();
        var stored=(ObjectNode)json.readTree(result.getResponse().getContentAsByteArray());
        String path="/api/pm/"+stored.get("id").asLong();
        mvc.perform(body(put(path),stored.put("status","APPROVED").put("resolution","Duyệt")).with(member))
                .andExpect(status().isForbidden());
        mvc.perform(delete(path+"?version=0").with(member).with(csrf())).andExpect(status().isForbidden());
        assertThat(number("SELECT COUNT(*) FROM pm_records WHERE id=? AND status='PENDING'",
                stored.get("id").asLong())).isOne();
    }

    @Test void pendingHoursPreventClosingUntilResolved() throws Exception {
        create(entry("TIME","PENDING").put("hours",1.25));
        String month=start.substring(0,7);
        mvc.perform(body(post("/api/lock"),json.createObjectNode().put("month",month)))
                .andExpect(status().isConflict());
        assertThat(number("SELECT count(*) FROM ledger WHERE closed_on IS NOT NULL")).isZero();
        assertThat(number("SELECT count(*) FROM rate_periods")).isZero();
    }

    @Test void projectsCannotShrinkPastExistingMilestonesAndSprints() throws Exception {
        for(String kind:new String[]{"MILESTONE","SPRINT"}) {
            var form=json.createObjectNode().put("code","QA_"+kind).put("name","Kiểm tra lịch")
                    .put("start","2026-01-01").put("end","2026-01-31").put("budget",1000).put("status","ACTIVE");
            var response=mvc.perform(body(post("/api/projects"),form)).andExpect(status().isCreated()).andReturn();
            var saved=(ObjectNode)json.readTree(response.getResponse().getContentAsByteArray());
            long id=saved.get("id").asLong();
            var milestone=entry(kind,"OPEN").put("projectId",id).put("start","2026-01-03").put("end","2026-01-28");
            milestone.remove("taskId");
            create(milestone);
            mvc.perform(body(put("/api/projects/"+id),saved.deepCopy().put("end","2026-01-27")))
                    .andExpect(status().isBadRequest());
            mvc.perform(body(put("/api/projects/"+id),saved.deepCopy().put("start","2026-01-04")))
                    .andExpect(status().isBadRequest());
            mvc.perform(body(put("/api/projects/"+id),saved.put("start","2026-01-03").put("end","2026-01-28")))
                    .andExpect(status().isOk());
        }
    }
}
