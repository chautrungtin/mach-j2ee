package vn.kehoach;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:orgaccess;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("demo")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@Transactional
class OrganizationAccessTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccountService accounts;
    long project, hidden;

    @BeforeEach void setup() {
        project=db.queryForObject("SELECT project_id FROM project_members WHERE username='member'",Long.class);
        hidden=db.queryForObject("SELECT min(id) FROM projects WHERE id<>?",Long.class,project);
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession)mvc.perform(post("/login").param("username",username)
            .param("password","DuAn@2026").with(csrf())).andExpect(status().isNoContent())
            .andReturn().getRequest().getSession(false);
    }

    @Test void adminUsesPasswordFormForOwnPassword() throws Exception {
        var session=login("admin");
        String before=db.queryForObject("SELECT password_hash FROM accounts WHERE username='admin'",String.class);
        mvc.perform(put("/api/accounts/admin").session(session).with(csrf()).contentType("application/json").content("""
            {"username":"admin","enabled":true,"role":"ADMIN","version":0,"projectIds":[],"password":"Temporary-9876"}
            """)).andExpect(status().isBadRequest());
        assertEquals(before,db.queryForObject("SELECT password_hash FROM accounts WHERE username='admin'",String.class));
        mvc.perform(get("/api/accounts").session(session)).andExpect(status().isOk());
    }

    @Test void staleAdministratorRoleInvalidatesSessionEvenWithoutVersionBump() throws Exception {
        var session=login("admin");
        db.update("""
            UPDATE accounts SET user_role='VIEWER',person_id=(SELECT MAX(id) FROM people) WHERE username='admin'
            """);
        mvc.perform(get("/api/accounts").session(session)).andExpect(status().isUnauthorized());
        assertTrue(session.isInvalid());
    }

    @Test void changedIdentityCannotReusePreviousSession() throws Exception {
        var session=login("member");
        db.update("UPDATE accounts SET person_id=(SELECT MAX(id) FROM people) WHERE username='member'");
        mvc.perform(get("/api/data").session(session)).andExpect(status().isUnauthorized());
        assertTrue(session.isInvalid());
    }

    @Test void removingProjectFromDirectoryRevokesExistingSession() throws Exception {
        var member=login("member");
        var admin=login("admin");
        long person=db.queryForObject("SELECT person_id FROM accounts WHERE username='member'",Long.class);
        String change=json.writeValueAsString(Map.of("username","member","role","MEMBER",
            "enabled",true,"version",0,"personId",person,"projectIds",List.of()));
        mvc.perform(put("/api/accounts/member").session(admin).with(csrf()).contentType("application/json")
            .content(change)).andExpect(status().isNoContent());
        mvc.perform(get("/api/data").session(member)).andExpect(status().isUnauthorized());
        assertTrue(member.isInvalid());
        var fresh=login("member");
        mvc.perform(get("/api/data").session(fresh)).andExpect(status().isOk())
            .andExpect(jsonPath("$.projects").isEmpty()).andExpect(jsonPath("$.tasks").isEmpty());
        mvc.perform(get("/api/charter/"+project).session(fresh)).andExpect(status().isForbidden());
    }

    @ParameterizedTest @ValueSource(strings={"MEMBER","VIEWER"})
    void projectScopeAppliesAcrossReadModels(String role) throws Exception {
        var user=user(role.toLowerCase(Locale.ROOT)).roles(role);
        for(String path:List.of("/api/charter/","/api/report/","/api/plans/","/api/pm?projectId=",
                "/api/workload?start=2026-12-14&projectId=")) {
            mvc.perform(get(path+project).with(user)).andExpect(status().isOk());
            mvc.perform(get(path+hidden).with(user)).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/tasks-page?projectId="+hidden).with(user))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/accounts").with(user)).andExpect(status().isForbidden());
    }

    @ParameterizedTest @ValueSource(strings={"MEMBER","VIEWER"})
    void readModelsDoNotExposeFinancialDetails(String role) throws Exception {
        var actor=user(role.toLowerCase(Locale.ROOT)).roles(role);
        for(String url:List.of("/api/data","/api/report/"+project,"/api/plans/"+project,
                "/api/workload?start=2026-12-14&projectId="+project,"/api/charter/"+project)) {
            var result=mvc.perform(get(url).with(actor)).andExpect(status().isOk()).andReturn();
            JsonNode fields=json.readTree(result.getResponse().getContentAsByteArray());
            for(String key:List.of("budget","rate","estimate","amount","totals","password_hash","passwordHash"))
                assertTrue(fields.findValues(key).isEmpty(),url+" "+key);
            if(url.equals("/api/data")) {
                assertTrue(fields.required("events").isEmpty());
                assertTrue(fields.required("costs").isEmpty());
            }
        }
    }

    @ParameterizedTest @ValueSource(strings={"/api/data","/api/workload","/api/tasks-page","/api/pm",
        "/api/charter/1","/api/plans/1","/api/report/1","/api/accounts"})
    void authenticatedButUnrecognizedRoleGetsNoAppData(String path) throws Exception {
        mvc.perform(get(path).with(user("unknown").roles("UNASSIGNED"))).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(username="member",roles="MEMBER")
    void serviceAuthorizationIsIndependentOfController() {
        assertThrows(AccessDeniedException.class,accounts::accounts);
        assertThrows(AccessDeniedException.class,()->accounts.disable("admin",0));
        var input=new AccountService.Input("member","ADMIN",null,true,Set.of(),0L,null);
        assertThrows(AccessDeniedException.class,()->accounts.save("member",input));
        assertEquals("MEMBER",db.queryForObject("SELECT user_role FROM accounts WHERE username='member'",String.class));
    }
}
