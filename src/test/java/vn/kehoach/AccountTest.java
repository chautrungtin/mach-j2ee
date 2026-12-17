package vn.kehoach;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:accounts;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("demo")
@AutoConfigureMockMvc
class AccountTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;

    private MockHttpSession login(String name,String password) throws Exception {
        return (MockHttpSession)mvc.perform(post("/login").param("username",name).param("password",password)
            .with(csrf())).andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    }

    @Test void sharedCounterLimitsFailedLogins() throws Exception {
        for (int i=0;i<6;i++) mvc.perform(post("/login").param("username","absent").param("password","bad").with(csrf()))
            .andExpect(status().is(i==5?429:401));
    }

    @Test void personalPasswordResetMembershipAndDisableRevokeOtherSessions() throws Exception {
        db.update("INSERT INTO people(name,job_role,capacity,rate) VALUES ('Test','QA',40,0)");
        db.update("INSERT INTO projects(name,code,start_date,end_date,budget,status,description) VALUES ('Test','ACCT',CURRENT_DATE,CURRENT_DATE,0,'ACTIVE','')");
        long person=db.queryForObject("SELECT max(id) FROM people",Long.class);
        long project=db.queryForObject("SELECT id FROM projects WHERE code='ACCT'",Long.class);
        var form=mapper.createObjectNode().put("username","test_user").put("role","MEMBER").put("enabled",true)
            .put("personId",person).put("password","NewAccount-1234");
        form.putArray("projectIds").add(project);
        var admin=login("admin","DuAn@2026");
        mvc.perform(post("/api/accounts").session(admin).with(csrf()).contentType("application/json").content(form.toString()))
            .andExpect(status().isNoContent());
        var response=mvc.perform(get("/api/accounts").session(admin)).andExpect(status().isOk()).andReturn();
        assertThat(response.getResponse().getContentAsString()).doesNotContain("password","NewAccount","$2");
        var a=login("test_user","NewAccount-1234");
        var b=login("test_user","NewAccount-1234");
        mvc.perform(get("/api/session").session(a)).andExpect(jsonPath("$.personId").value(person));
        mvc.perform(get("/api/accounts").session(a)).andExpect(status().isForbidden());
        mvc.perform(put("/api/password").session(a).with(csrf()).contentType("application/json")
            .content("""
                {"currentPassword":"NewAccount-1234","newPassword":"Personal-5678"}
                """)).andExpect(status().isNoContent());
        mvc.perform(get("/api/session").session(b)).andExpect(status().isUnauthorized());
        var c=login("test_user","Personal-5678");
        form.put("password","Reset-123456789").putArray("projectIds");
        for (int version: new int[]{0,1}) {
            form.put("version",version);
            mvc.perform(put("/api/accounts/test_user").session(admin).with(csrf())
                .contentType("application/json").content(form.toString())).andExpect(status().is(version==0?409:204));
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM project_members WHERE username='test_user'",Long.class)).isZero();
        mvc.perform(get("/api/session").session(c)).andExpect(status().isUnauthorized());
        var d=login("test_user","Reset-123456789");
        mvc.perform(delete("/api/accounts/test_user?version=2").session(admin).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/session").session(d)).andExpect(status().isUnauthorized());
        mvc.perform(post("/login").with(csrf()).param("username","test_user").param("password","Reset-123456789"))
            .andExpect(status().isUnauthorized());
        assertThat(db.queryForList("SELECT new_values FROM events WHERE entity_type='accounts'",String.class))
            .hasSize(4).allMatch(s -> !s.contains("password") && !s.contains("Reset-") && !s.contains("$2"));
    }

    @Test void adminCannotDisableOwnAccount() throws Exception {
        mvc.perform(delete("/api/accounts/admin?version=0").with(csrf()).with(user("admin").roles("ADMIN")))
            .andExpect(status().isBadRequest());
    }
}
