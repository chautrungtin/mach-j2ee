package vn.kehoach;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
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

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:charter;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("demo")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@Transactional
class CharterTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;
    private long project,other;
    private String path;
    private ObjectNode form,first,second;

    @BeforeEach void fixture() throws Exception {
        project=db.queryForObject("SELECT id FROM projects WHERE code='CS'",Long.class);
        other=db.queryForObject("SELECT min(id) FROM projects WHERE id<>?",Long.class,project);
        path="/api/charter/"+project;
        var page=mvc.perform(get(path).with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn();
        var model=mapper.readTree(page.getResponse().getContentAsByteArray());
        assertEquals(8,model.get("tasks").size());
        assertEquals(8,model.get("total").asInt());
        form=(ObjectNode)model.get("charter");
        first=(ObjectNode)form.get("packages").get(0);
        second=(ObjectNode)form.get("packages").get(1);
    }

    private JsonNode write(String url,ObjectNode body,String role,int code) throws Exception {
        var result=mvc.perform(put(url).with(user(role.toLowerCase(Locale.ROOT)).roles(role)).with(csrf())
            .contentType("application/json").content(body.toString())).andExpect(status().is(code)).andReturn();
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }

    @ParameterizedTest @ValueSource(strings={"VIEWER","MEMBER"})
    void membersReadOnlyAssignedProjects(String role) throws Exception {
        var requester=user(role.toLowerCase(Locale.ROOT)).roles(role);
        mvc.perform(get(path).with(requester)).andExpect(status().isOk()).andExpect(jsonPath("$.charter.version").value(1));
        mvc.perform(get("/api/charter/"+other).with(requester)).andExpect(status().isForbidden());
        write(path,form,role,403);
    }

    @Test void requiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(put(path).with(user("admin").roles("ADMIN")).contentType("application/json").content(form.toString()))
            .andExpect(status().isForbidden());
    }

    @Test void firstSaveStartsAtOne() throws Exception {
        String endpoint="/api/charter/"+other;
        mvc.perform(get(endpoint).with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$.charter.version").value(0));
        form.put("version",0).putArray("packages");
        assertEquals(1,write(endpoint,form,"ADMIN",200).path("charter").get("version").asLong());
        write(endpoint,form,"ADMIN",409);
    }

    @Test void updateMovesTaskWithoutDuplicatingResponsibilities() throws Exception {
        long id=((ArrayNode)first.get("taskIds")).remove(0).asLong();
        ((ArrayNode)second.get("taskIds")).add(id);
        first.put("title","Phiên bản tiếp theo");
        var saved=write(path,form,"ADMIN",200);
        assertEquals(2,saved.at("/charter/version").asLong());
        assertEquals("Phiên bản tiếp theo",saved.at("/charter/packages/0/title").asText());
        assertEquals(5,saved.at("/charter/packages/1/taskIds").size());
        assertEquals(8,saved.get("tasks").size());
        assertEquals(8,db.queryForObject("SELECT COUNT(*) FROM package_roles WHERE project_id=?",Integer.class,project));
        assertEquals(2,db.queryForObject("SELECT package_no FROM package_tasks WHERE task_id=?",Integer.class,id));
        assertEquals(2,db.queryForObject("SELECT count(*) FROM events WHERE entity_type='charters' AND entity_id=?",Integer.class,project));
        write(path,form,"ADMIN",409);
    }

    @Test void cannotLinkAnotherProjectsTask() throws Exception {
        first.putArray("taskIds").add(db.queryForObject("SELECT min(id) FROM tasks WHERE project_id=?",Long.class,other));
        write(path,form,"ADMIN",400);
    }

    @Test void cannotSplitOneTaskAcrossTwoPackages() throws Exception {
        first.putArray("taskIds").add(second.get("taskIds").get(0));
        write(path,form,"ADMIN",400);
    }

    @Test void cannotDuplicatePackageNames() throws Exception {
        first.put("title","  "+second.get("title").asText().toUpperCase(Locale.ROOT)+"  ");
        write(path,form,"ADMIN",400);
    }

    @Test void unknownStaffLeavesVersionAndLinksIntact() throws Exception {
        second.put("responsible",999999);
        write(path,form,"ADMIN",400);
        assertEquals(1,db.queryForObject("SELECT version FROM charters WHERE project_id=?",Integer.class,project));
        assertEquals(8,db.queryForObject("SELECT COUNT(*) FROM package_tasks WHERE project_id=?",Integer.class,project));
    }

    @ParameterizedTest @ValueSource(strings={"purpose","inScope","outScope","successCriteria","sponsor"})
    void mandatoryText(String field) throws Exception { write(path,form.put(field,"  "),"ADMIN",400); }

    @ParameterizedTest @ValueSource(strings={"taskIds","responsible","accountable","title","consulted","informed"})
    void mandatoryPackageData(String field) throws Exception {
        first.remove(field);
        write(path,form,"ADMIN",400);
    }

    @ParameterizedTest @ValueSource(strings={"accountable","consulted","informed"})
    void disjointRoles(String field) throws Exception {
        long owner=first.get("responsible").asLong();
        if(field.equals("accountable")) first.put(field,owner);
        else first.putArray(field).add(owner);
        write(path,form,"ADMIN",400);
    }
}
