package vn.kehoach;

import java.util.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:steering;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.dual-approval=true"})
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Transactional
class SteeringTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    private JsonNode send(String actor,String method,String path,Object body,int expected) throws Exception {
        String role=actor.equals("viewer")?"VIEWER":"ADMIN";
        var req=request(HttpMethod.valueOf(method),"/api/"+path).with(user(actor).roles(role)).with(csrf());
        if(body!=null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        var result=mvc.perform(req).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(result.getContentAsByteArray());
    }
    private JsonNode data() throws Exception { return send("admin","GET","data",null,200); }

    @Test void cannotDeleteTaskStillInsidePackage() throws Exception {
        var first=data().get("tasks").get(0);
        send("admin","DELETE","tasks/"+first.get("id")+"?version=0",null,409);
        assertEquals(first,data().get("tasks").get(0));
    }

    @Test void approveRequiresIndependentReview() throws Exception {
        var cost=(ObjectNode)data().get("costs").get(0);
        cost.remove(List.of("id","version"));
        var submitted=(ObjectNode)send("admin","POST","costs",cost,201);
        String url="costs/"+submitted.get("id");
        assertEquals("PENDING",submitted.path("status").asText());
        send("admin","PUT",url,submitted.put("status","APPROVED"),409);
        var revised=(ObjectNode)send("editor","PUT",url,submitted.put("status","PENDING").put("amount",200),200);
        send("admin","PUT",url,revised.put("status","APPROVED"),409);
        send("editor","PUT",url,revised,409);
        send("reviewer","PUT",url,revised,200);
    }

    @Test void changesRequireIndependentReview() throws Exception {
        var project=data().get("projects").get(0);
        var entry=json.createObjectNode().put("type","CHANGE").put("projectId",project.get("id").asLong())
            .put("title","Thay đổi thiết kế").put("personId",data().get("people").get(0).get("id").asLong())
            .put("start",project.get("start").asText()).put("end",project.get("end").asText()).put("status","PENDING");
        var submitted=(ObjectNode)send("admin","POST","pm",entry,201);
        String url="pm/"+submitted.get("id");
        submitted.put("resolution","Đã đối chiếu yêu cầu").put("status","APPROVED");
        send("admin","PUT",url,submitted,409);
        send("reviewer","PUT",url,submitted,200);
    }

    @Test void weeklyReportKeepsExpenseScopeAndDateBoundaries() throws Exception {
        var data=data();
        var project=data.get("projects").get(0);
        String path="report/"+project.get("id")+"?on="+project.get("end").asText();
        var report=send("admin","GET",path,null,200);
        assertEquals(8,report.at("/counts/all").asInt());
        assertEquals(3,report.at("/counts/late").asInt());
        assertEquals("18000000",report.get("approved").asText());
        assertEquals(1,report.get("risks").size());
        var publicView=send("viewer","GET",path,null,200);
        for(String key:List.of("pending","approved","budget")) assertFalse(publicView.has(key));
        send("viewer","GET","report/"+data.get("projects").get(1).get("id"),null,403);
    }

    @Test void rejectsCyclesAndTracksOriginalVersion() throws Exception {
        var data=data();
        var a=(ObjectNode)data.get("tasks").get(0);
        var b=data.get("tasks").get(1);
        String plan="plans/"+a.get("projectId");
        String path=plan+"/links";
        var edge=Map.of("predecessor",a.get("id"),"successor",b.get("id"),"lag",2);
        send("viewer","POST",path,edge,403);
        send("admin","POST",path,edge,201);
        send("admin","POST",path,Map.of("predecessor",b.get("id"),"successor",a.get("id"),"lag",0),409);
        send("admin","POST",path,Map.of("predecessor",a.get("id"),"successor",data.get("tasks").get(9).get("id"),"lag",0),400);
        send("admin","POST",plan+"/baseline",Map.of("label","Bản ban đầu"),201);
        send("admin","POST",plan+"/baseline",Map.of("label","Bản ban đầu"),409);
        send("admin","PUT","tasks/"+a.get("id"),a.put("hours",a.get("hours").asInt()+8),200);
        var snapshot=send("admin","GET",plan,null,200);
        assertEquals(1,snapshot.get("links").size());
        assertEquals(8,snapshot.at("/items/0/hoursDelta").asInt());
        assertEquals(1,snapshot.get("versions").size());
        send("admin","DELETE",path+"?predecessor="+a.get("id")+"&successor="+b.get("id")+"&lag=2",null,204);
    }
}
