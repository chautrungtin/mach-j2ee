package vn.kehoach;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles({"demo","showcase"})
@AutoConfigureMockMvc
class ShowcaseTest {
    @Autowired MockMvc mvc;

    @Test void publicDemoProtectsSharedDataEvenForAdmin() throws Exception {
        mvc.perform(get("/api/session")).andExpect(jsonPath("$.showcase").value(true));
        mvc.perform(get("/api/data")).andExpect(status().isUnauthorized());
        var session = (MockHttpSession)mvc.perform(post("/login").param("username","admin")
            .param("password","DuAn@2026").with(csrf())).andExpect(status().isNoContent())
            .andReturn().getRequest().getSession(false);
        mvc.perform(get("/api/data").session(session)).andExpect(status().isOk());
        for (var request : java.util.List.of(put("/api/password"), post("/api/accounts"),
                delete("/api/accounts/member"), put("/api/tasks/1"), post("/api/pm"))) {
            mvc.perform(request.session(session).with(csrf())).andExpect(status().isForbidden());
        }
        mvc.perform(post("/logout").session(session).with(csrf())).andExpect(status().isNoContent());
    }
}
