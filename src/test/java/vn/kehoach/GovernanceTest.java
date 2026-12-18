package vn.kehoach;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:governance;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("demo")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@Transactional
class GovernanceTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;
    private static final String URL="/api/governance";
    private ObjectNode form;
    private long project,other;

    @BeforeEach void sample() {
        project=db.queryForObject("SELECT min(id) FROM projects",Long.class);
        other=db.queryForObject("SELECT max(id) FROM projects",Long.class);
        form=mapper.createObjectNode().put("title","Kiểm tra phân loại").put("projectId",project)
            .put("owner","Tổ kiểm thử").put("tool","Bộ phân loại").put("risk","HIGH")
            .put("purpose","Phân loại phiếu").put("dataClass","INTERNAL").put("criteria","Đúng trên 95%")
            .put("evidence","Báo cáo đánh giá").put("reference","HS-007");
    }

    private ObjectNode decision(long version,String status) {
        return mapper.createObjectNode().put("version",version).put("decision",status)
            .put("note","Đã đối chiếu hồ sơ").put("evidence","Biên bản đối chiếu")
            .put("criteriaMet",true).put("dataChecked",true).put("humanChecked",true);
    }

    private JsonNode write(String actor,String url,ObjectNode body,int expected) throws Exception {
        var result=mvc.perform(post(url).with(user(actor).roles("ADMIN")).with(csrf())
            .contentType("application/json").content(body.toString()))
            .andExpect(status().is(expected)).andReturn();
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private String reviewPath() throws Exception {
        var created=write("admin",URL,form,201);
        assertEquals("admin",created.path("createdBy").asText());
        assertEquals("PENDING",created.path("status").asText());
        assertEquals(0,created.required("version").asInt());
        assertTrue(created.required("history").isEmpty());
        Instant.parse(created.path("createdAt").asText());
        return URL+"/"+created.required("id").asLong()+"/review";
    }

    @Test void approvalSuspensionAndScopedHistory() throws Exception {
        String url=reviewPath();
        var approved=write("reviewer",url,decision(0,"APPROVED"),200);
        assertEquals("APPROVED",approved.path("status").asText());
        assertEquals(1,approved.path("version").asInt());
        var suspended=write("admin",url,decision(1,"SUSPENDED").put("humanChecked",false),200);
        assertEquals("SUSPENDED",suspended.path("status").asText());
        assertEquals(2,suspended.path("version").asInt());
        var history=suspended.required("history");
        assertEquals(2,history.size());
        assertEquals("reviewer",history.get(0).required("actor").asText());
        assertEquals("APPROVED",history.get(0).required("decision").asText());
        assertFalse(history.get(1).required("humanChecked").asBoolean());
        assertEquals("admin",history.get(1).required("actor").asText());
        Instant.parse(history.get(0).required("createdAt").asText());
        mvc.perform(get(URL+"?projectId="+project).with(user("admin").roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].history[1].decision").value("SUSPENDED"));
        mvc.perform(get(URL+"?projectId="+other).with(user("admin").roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        assertEquals(3,db.queryForObject("SELECT COUNT(*) FROM events WHERE entity_type='governance'",Integer.class));
        write("reviewer",url,decision(2,"APPROVED"),409);
    }

    @ParameterizedTest @ValueSource(strings={"APPROVED","REJECTED"})
    void cannotReviewOwn(String state) throws Exception {
        write("admin",reviewPath(),decision(0,state),403);
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM governance_reviews",Integer.class));
    }

    @Test void rejectAndResubmit() throws Exception {
        String url=reviewPath();
        var rejected=write("reviewer",url,decision(0,"REJECTED").put("dataChecked",false),200);
        assertEquals("REJECTED",rejected.path("status").asText());
        assertNotEquals(url,reviewPath());
        write("admin",url,decision(1,"SUSPENDED"),409);
    }

    @Test void staleReviewCannotOverwrite() throws Exception {
        String url=reviewPath();
        write("reviewer",url,decision(0,"APPROVED"),200);
        write("admin",url,decision(0,"SUSPENDED"),409);
        assertEquals("APPROVED",db.queryForObject("SELECT status FROM governance_submissions",String.class));
    }

    @Test void noSuspensionOfPending() throws Exception {
        write("admin",reviewPath(),decision(0,"SUSPENDED"),409);
    }

    @Test void restrictedDataDenied() throws Exception {
        write("admin",URL,form.put("dataClass","RESTRICTED"),400);
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM governance_submissions",Integer.class));
    }

    @ParameterizedTest @ValueSource(strings={"criteriaMet","dataChecked","humanChecked"})
    void requiresThreeConfirmations(String key) throws Exception {
        String url=reviewPath();
        write("reviewer",url,decision(0,"APPROVED").put(key,false),400);
        write("reviewer",url,decision(0,"APPROVED").put(key,"true"),400);
    }

    @ParameterizedTest @ValueSource(strings={"owner","tool","reference","criteria","evidence","purpose","title","dataClass","risk"})
    void requiredEvidence(String key) throws Exception {
        write("admin",URL,form.put(key," "),400);
    }

    @ParameterizedTest @ValueSource(strings={"evidence","note"})
    void reviewerJustification(String key) throws Exception {
        write("reviewer",reviewPath(),decision(0,"REJECTED").put(key," "),400);
    }

    @ParameterizedTest @ValueSource(strings={"VIEWER","MEMBER"})
    void adminOnly(String role) throws Exception {
        var actor=user(role.toLowerCase(Locale.ROOT)).roles(role);
        mvc.perform(get(URL+"?projectId="+project).with(actor)).andExpect(status().isForbidden());
        mvc.perform(post(URL).with(actor).with(csrf()).contentType("application/json").content(form.toString()))
            .andExpect(status().isForbidden());
        mvc.perform(post(reviewPath()).with(actor).with(csrf()).contentType("application/json")
            .content(decision(0,"APPROVED").toString())).andExpect(status().isForbidden());
    }

    @Test void authenticatedAndCsrfRequired() throws Exception {
        mvc.perform(get(URL+"?projectId="+project)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).with(user("admin").roles("ADMIN")).contentType("application/json").content(form.toString()))
            .andExpect(status().isForbidden());
    }

    private JsonNode page(String extra) throws Exception {
        var result=mvc.perform(get(URL+"?projectId="+project+extra).with(user("admin").roles("ADMIN")))
            .andExpect(status().isOk()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }

    @Test void cursorSurvivesNewerInsertsAndIsolatesHistory() throws Exception {
        var oldest=write("reviewer",reviewPath(),decision(0,"APPROVED"),200);
        for(int i=0;i<50;i++) db.update("""
            INSERT INTO governance_submissions(project_id,title,purpose,tool_name,risk_level,
                    data_class,owner_name,criteria,evidence,reference_text,created_by)
            VALUES (?,?,'test','tool','LOW','PUBLIC','owner','pass','example','ref','admin')
            """,project,"Test "+i);
        assertEquals(50,page("").size());
        var first=page("&paged=true");
        assertEquals(51,first.at("/summary/total").asInt());
        assertEquals(50,first.at("/summary/pending").asInt());
        assertTrue(first.required("hasMore").asBoolean());
        assertEquals(50,first.required("items").size());
        for(var row:first.required("items")) assertTrue(row.required("history").isEmpty());
        long cursor=first.at("/items/49/id").asLong();
        write("admin",URL,form,201);
        write("admin",URL,form.put("projectId",other),201);
        var next=page("&paged=true&beforeId="+cursor);
        assertEquals(52,next.required("matches").asInt());
        assertFalse(next.required("hasMore").asBoolean());
        assertEquals(1,next.required("items").size());
        assertEquals(oldest.required("id"),next.at("/items/0/id"));
        assertEquals("APPROVED",next.at("/items/0/history/0/decision").asText());
        assertEquals(1,page("&paged=true&risk=HIGH&status=APPROVED").required("matches").asInt());
        assertEquals(50,page("&paged=true&q=TOOL").required("matches").asInt());
        assertTrue(page("&q=_").isEmpty());
    }

    @ParameterizedTest @ValueSource(strings={"beforeId=0","beforeId=-1","status=UNKNOWN","risk=NONE"})
    void rejectsInvalidCursorOrFilters(String invalid) throws Exception {
        mvc.perform(get(URL+"?projectId="+project+"&"+invalid).with(user("admin").roles("ADMIN")))
            .andExpect(status().isBadRequest());
    }
}
