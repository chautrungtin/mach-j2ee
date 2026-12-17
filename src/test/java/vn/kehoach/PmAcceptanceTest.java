package vn.kehoach;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.*;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:pmchecks;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("demo")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class PmAcceptanceTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager manager;

    private final List<DynamicTest> tests=new ArrayList<>();
    private final List<Map<String,String>> evidence=new ArrayList<>();
    private long project,other,person,task,foreign,another;
    private LocalDate start,end;
    private static final String URL="/api/pm";
    private static final String SETUP="Dữ liệu thực hành, dự án CS, kỳ ghi giờ đang mở. Mỗi ca có giao dịch riêng.";
    private static final String[] TYPES={"MILESTONE","SPRINT","ISSUE","CHANGE","STAKEHOLDER","MEETING","DECISION",
        "QUALITY","LESSON","DELIVERABLE","UPDATE","TIME","COMMENT"};
    private static final String[] LABELS={"Mốc dự án","Đợt phát triển","Vướng mắc","Yêu cầu thay đổi","Bên liên quan",
        "Cuộc họp","Quyết định","Kiểm soát chất lượng","Bài học kinh nghiệm","Sản phẩm bàn giao","Báo cáo tiến độ",
        "Phiếu ghi giờ","Bình luận"};
    private static final Set<String> DEADLINE=Set.of("MILESTONE","SPRINT","ISSUE","CHANGE","QUALITY","DELIVERABLE");
    private static final Set<String> MEMBER=Set.of("ISSUE","TIME","COMMENT");

    private static String initial(String type) {
        return switch(type) {
            case "TIME","CHANGE","QUALITY","DELIVERABLE" -> "PENDING";
            case "UPDATE","COMMENT","DECISION" -> "LOGGED";
            default -> "OPEN";
        };
    }

    @BeforeAll void fixture() {
        project=db.queryForObject("SELECT id FROM projects WHERE code='CS'",Long.class);
        other=db.queryForObject("SELECT min(id) FROM projects WHERE id<>?",Long.class,project);
        person=db.queryForObject("SELECT person_id FROM accounts WHERE username='member'",Long.class);
        task=db.queryForObject("SELECT min(id) FROM tasks WHERE project_id=? AND person_id=?",Long.class,project,person);
        foreign=db.queryForObject("SELECT min(id) FROM tasks WHERE project_id=?",Long.class,other);
        another=db.queryForObject("SELECT min(id) FROM tasks WHERE project_id=? AND person_id<>?",Long.class,project,person);
        start=db.queryForObject("SELECT start_date FROM projects WHERE id=?",LocalDate.class,project);
        end=db.queryForObject("SELECT end_date FROM projects WHERE id=?",LocalDate.class,project);
    }

    private ObjectNode form(String type) {
        var item=json.createObjectNode().put("type",type).put("title","Đối chiếu dữ liệu "+type)
            .put("personId",person).put("projectId",project).put("status",initial(type)).put("start",start.toString());
        if(DEADLINE.contains(type)) item.put("end",end.toString());
        if(type.equals("TIME")) item.put("hours",3.75);
        if(type.equals("TIME")||type.equals("COMMENT")) item.put("taskId",task);
        if(type.equals("SPRINT")) item.putArray("taskIds").add(task).add(another);
        return item;
    }

    @FunctionalInterface interface Run { String check() throws Exception; }
    private void scenario(int ac,String feature,String step,String input,String expected,Run run) {
        String id="PM-%04d".formatted(tests.size()+1);
        tests.add(DynamicTest.dynamicTest(id+" · "+feature+" · "+step,()->{
            TransactionStatus tx=manager.getTransaction(new DefaultTransactionDefinition());
            String actual="";
            boolean pass=false;
            try {
                actual=run.check();
                assertEquals(expected,actual);
                pass=true;
            } catch(Throwable e) {
                if(actual.isEmpty()) actual=e.getClass().getSimpleName()+" "+Objects.toString(e.getMessage(),"");
                throw e;
            } finally {
                manager.rollback(tx);
                evidence.add(Map.of("id",id,"ac","AC-PM-%02d".formatted(ac),"feature",feature,"precondition",SETUP,
                    "steps",step,"input",input,"expected",expected,"actual",actual,"result",pass?"PASS":"FAIL"));
            }
        }));
    }

    @AfterAll void publish() throws Exception {
        Files.createDirectories(Path.of("target"));
        json.writerWithDefaultPrettyPrinter().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .writeValue(Path.of("target/acceptance-pm.json").toFile(),evidence);
        assertEquals(tests.size(),evidence.size());
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req,String role,ObjectNode body) throws Exception {
        if(role!=null) req.with(user(role.toLowerCase(Locale.ROOT)).roles(role));
        if(body!=null) req.contentType("application/json").content(body.toString());
        return mvc.perform(req.with(csrf())).andReturn().getResponse();
    }
    private String code(MockHttpServletRequestBuilder req,String role,ObjectNode body) throws Exception {
        return "HTTP "+send(req,role,body).getStatus();
    }
    private ObjectNode read(MockHttpServletRequestBuilder req,String role,ObjectNode body,int status) throws Exception {
        var response=send(req,role,body);
        assertEquals(status,response.getStatus(),new String(response.getContentAsByteArray(),java.nio.charset.StandardCharsets.UTF_8));
        return (ObjectNode)json.readTree(response.getContentAsByteArray());
    }
    private ObjectNode create(String type) throws Exception { return read(post(URL),"ADMIN",form(type),201); }
    private String path(ObjectNode row) { return URL+"/"+row.required("id").asLong(); }
    private ObjectNode finish(ObjectNode row,String state) throws Exception {
        return read(put(path(row)),"ADMIN",row.put("status",state).put("resolution","Đã đối chiếu bằng biên bản."),200);
    }
    private void invalid(String type,String label,String step,Consumer<ObjectNode> change) {
        ObjectNode body=form(type);
        change.accept(body);
        scenario(2,label,step,body.toString(),"HTTP 400",()->code(post(URL),"ADMIN",body));
    }

    @TestFactory List<DynamicTest> workflow() {
        for(int i=0;i<TYPES.length;i++) matrix(TYPES[i],LABELS[i]);
        links();
        time();
        search();
        integrity();
        return tests;
    }

    private void matrix(String type,String label) {
        String initial=initial(type);
        String data=form(type).toString();
        scenario(1,label,"Quản trị viên tạo hồ sơ, kiểm tra trạng thái và tác giả.",data,
            type+" · "+initial+" · admin · phiên bản 0",()->{
                var row=create(type);
                assertEquals(project,row.get("projectId").asLong());
                assertEquals(person,row.get("personId").asLong());
                assertEquals(start.toString(),row.get("start").asText());
                assertEquals("Đối chiếu dữ liệu "+type,row.get("title").asText());
                return row.get("type").asText()+" · "+row.get("status").asText()+" · "+row.get("author").asText()
                    +" · phiên bản "+row.get("version").asInt();
            });
        invalid(type,label,"Bỏ trống tiêu đề.",f->f.put("title","   "));
        invalid(type,label,"Không chỉ định người phụ trách.",f->f.remove("personId"));
        invalid(type,label,"Bỏ ngày bắt đầu.",f->f.remove("start"));
        if(DEADLINE.contains(type)) invalid(type,label,"Thiếu ngày kết thúc.",f->f.remove("end"));
        invalid(type,label,"Nhập ngày kết thúc trước ngày bắt đầu.",f->f.put("end",start.minusDays(1).toString()));
        invalid(type,label,"Ghi sẵn kết quả khi tạo.",f->f.put("resolution","Chưa xem xét"));
        invalid(type,label,"Khai tác giả khác người đang đăng nhập.",f->f.put("author","viewer"));
        invalid(type,label,"Bỏ qua trạng thái khởi tạo.",f->f.put("status",initial.equals("PENDING")?"APPROVED":"CLOSED"));
        if(!type.equals("TIME")) invalid(type,label,"Gắn số giờ vào hồ sơ ngoài bảng công.",f->f.put("hours",4));
        scenario(3,label,"Người chỉ xem thử tạo hồ sơ.",data,"HTTP 403",()->code(post(URL),"VIEWER",form(type)));
        scenario(3,label,"Thành viên tạo hồ sơ đứng tên mình.",data,MEMBER.contains(type)?"HTTP 201":"HTTP 403",
            ()->code(post(URL),"MEMBER",form(type)));
        scenario(3,label,"Thành viên truy vấn dự án ngoài phạm vi.","projectId="+other+"; type="+type,"HTTP 403",
            ()->code(get(URL).param("projectId",""+other).param("type",type),"MEMBER",null));
        scenario(3,label,"Người chỉ xem mở hồ sơ được phân quyền.","projectId="+project+"; type="+type, type,()->{
            create(type);
            var page=read(get(URL).param("projectId",""+project).param("type",type),"VIEWER",null,200);
            assertTrue(page.path("total").asInt()>0);
            return page.required("items").required(0).required("type").asText();
        });
        scenario(3,label,"Thành viên thử thay đổi nội dung đã ghi.",data,"HTTP 403",()->{
            var row=create(type);
            return code(put(path(row)),"MEMBER",row.put("title","Thay đổi"));
        });
        scenario(3,label,"Thành viên thử xóa hồ sơ.",data,"HTTP 403",()->{
            var row=create(type);
            return code(delete(path(row)+"?version=0"),"MEMBER",null);
        });
        scenario(4,label,"Đối chiếu nhật ký sau khi tạo.",data,"admin · "+initial,()->{
            var row=create(type);
            var log=db.queryForMap("SELECT actor,new_values FROM events WHERE entity_type='pm_records' AND entity_id=?",row.get("id").asLong());
            var after=json.readTree(log.get("new_values").toString());
            assertEquals(project,after.get("projectId").asLong());
            assertFalse(after.has("description"));
            return log.get("actor")+" · "+after.get("status").asText();
        });
        if(initial.equals("LOGGED")) {
            scenario(5,label,"Thử sửa bản ghi đã vào sổ.",data,"HTTP 409",()->{
                var row=create(type);
                return code(put(path(row)),"ADMIN",row.put("title","Viết lại nội dung"));
            });
            scenario(5,label,"Thử xóa bản ghi đã vào sổ.",data,"HTTP 409",()->{
                var row=create(type);
                return code(delete(path(row)+"?version=0"),"ADMIN",null);
            });
            return;
        }
        scenario(6,label,"Sửa nội dung bằng phiên bản mới nhất.",data,"Đã chỉnh sửa · 1",()->{
            var row=create(type);
            var saved=read(put(path(row)),"ADMIN",row.put("title","Đã chỉnh sửa"),200);
            return saved.get("title").asText()+" · "+saved.get("version").asLong();
        });
        scenario(6,label,"Gửi hai chỉnh sửa cùng phiên bản, kiểm tra lỗi xung đột.",data,"HTTP 409",()->{
            var row=create(type);
            read(put(path(row)),"ADMIN",row.put("title","Đã chỉnh sửa"),200);
            return code(put(path(row)),"ADMIN",row.put("title","Ghi đè"));
        });
        scenario(6,label,"Xóa với phiên bản không khớp.","version=7","HTTP 409",()->{
            var row=create(type);
            return code(delete(path(row)+"?version=7"),"ADMIN",null);
        });
        scenario(6,label,"Xóa hồ sơ đang xử lý và đếm bản ghi còn lại.","version=0","HTTP 204 · 0",()->{
            var row=create(type);
            return code(delete(path(row)+"?version=0"),"ADMIN",null)+" · "+
                db.queryForObject("SELECT COUNT(*) FROM pm_records WHERE id=?",Integer.class,row.get("id").asLong());
        });
        scenario(7,label,"Chặn trạng thái không thuộc quy trình.",initial+" → LOGGED","HTTP 400",()->{
            var row=create(type);
            return code(put(path(row)),"ADMIN",row.put("status","LOGGED").put("resolution","Đã xong"));
        });
        for(String next: initial.equals("OPEN")?List.of("CLOSED"):List.of("APPROVED","REJECTED")) {
            String flow=initial+" → "+next;
            scenario(7,label,"Kết thúc hồ sơ có biên bản.",flow,next+" · 1",()->{
                var saved=finish(create(type),next);
                assertEquals("Đã đối chiếu bằng biên bản.",saved.get("resolution").asText());
                return saved.get("status").asText()+" · "+saved.get("version").asLong();
            });
            scenario(7,label,"Không ghi lý do hoặc kết quả.",flow,"HTTP 400",()->{
                var row=create(type);
                return code(put(path(row)),"ADMIN",row.put("status",next).put("resolution","  "));
            });
            scenario(7,label,"Trộn sửa nội dung với xác nhận kết quả.",flow,"HTTP 400",()->{
                var row=create(type);
                return code(put(path(row)),"ADMIN",row.put("status",next).put("resolution","Đã xem").put("title","Tên mới"));
            });
            scenario(5,label,"Thử mở lại sau khi kết thúc.",next+" → "+initial,"HTTP 409",()->{
                var row=finish(create(type),next);
                return code(put(path(row)),"ADMIN",row.put("status",initial).put("resolution",""));
            });
            scenario(5,label,"Thử xóa sau khi kết thúc.",next+"; version=1","HTTP 409",()->{
                var row=finish(create(type),next);
                return code(delete(path(row)+"?version=1"),"ADMIN",null);
            });
        }
    }

    private void links() {
        for(String type:List.of("MILESTONE","SPRINT")) {
            String label=type.equals("MILESTONE")?"Mốc dự án":"Đợt phát triển";
            invalid(type,label,"Bắt đầu sớm hơn dự án một ngày.",f->f.put("start",start.minusDays(1).toString()));
            invalid(type,label,"Kết thúc sau dự án một ngày.",f->f.put("end",end.plusDays(1).toString()));
            scenario(8,label,"Thu hẹp lịch dự án sau khi đã đặt hồ sơ sát hạn.",type+"; giảm một ngày","HTTP 400",()->{
                create(type);
                var projects=read(get("/api/data"),"ADMIN",null,200).required("projects");
                for(var projectRow:projects) if(projectRow.get("id").asLong()==project)
                    return code(put("/api/projects/"+project),"ADMIN",((ObjectNode)projectRow).put("end",end.minusDays(1).toString()));
                throw new AssertionError("Thiếu dự án CS");
            });
        }
        invalid("SPRINT","Đợt phát triển","Chọn hai lần cùng một việc.",f->f.putArray("taskIds").add(task).add(task));
        invalid("SPRINT","Đợt phát triển","Gắn công việc của dự án khác.",f->f.putArray("taskIds").add(foreign));
        invalid("ISSUE","Vướng mắc","Gán cả danh sách công việc vào vướng mắc.",f->f.putArray("taskIds").add(task));
        scenario(8,"Đợt phát triển","Đưa một việc vào hai đợt đang mở.","taskId="+task,"HTTP 400",()->{
            create("SPRINT");
            return code(post(URL),"ADMIN",form("SPRINT"));
        });
        scenario(8,"Đợt phát triển","Đưa việc còn lại sang đợt tiếp theo sau khi đóng đợt trước.","taskId="+task,"HTTP 201",()->{
            finish(create("SPRINT"),"CLOSED");
            return code(post(URL),"ADMIN",form("SPRINT"));
        });
        scenario(8,"Đợt phát triển","Đổi kế hoạch khi mã hồ sơ chỉ có trên đường dẫn.","taskId="+task,"HTTP 200",()->{
            var row=create("SPRINT");
            String url=path(row);
            row.remove("id");
            return code(put(url),"ADMIN",row.put("title","Đợt đã điều chỉnh"));
        });
        scenario(8,"Đợt phát triển","Lọc đợt theo công việc và đối chiếu tên liên kết.","taskId="+task,"2 việc · 2 tên",()->{
            create("SPRINT");
            var page=read(get(URL).param("projectId",""+project).param("taskId",""+task).param("type","SPRINT"),"MEMBER",null,200);
            return page.required("items").required(0).required("taskIds").size()+" việc · "+page.required("taskTitles").size()+" tên";
        });
        for(String type:MEMBER.stream().sorted().toList()) {
            String label=LABELS[Arrays.asList(TYPES).indexOf(type)];
            scenario(3,label,"Thành viên tạo thay nhân sự khác.","personId=999","HTTP 403",
                ()->code(post(URL),"MEMBER",form(type).put("personId",999)));
            scenario(3,label,"Thành viên ghi vào dự án không được phân công.","projectId="+other,"HTTP 403",
                ()->code(post(URL),"MEMBER",form(type).put("projectId",other)));
            invalid(type,label,"Liên kết việc thuộc dự án khác.",f->f.put("taskId",foreign));
            if(!type.equals("ISSUE")) invalid(type,label,"Thiếu liên kết công việc.",f->f.remove("taskId"));
        }
    }

    private void time() {
        for(double n:new double[]{0,-1,24.01,1.234})
            invalid("TIME","Phiếu ghi giờ","Nhập số giờ ngoài giới hạn cho phép.",f->f.put("hours",n));
        invalid("TIME","Phiếu ghi giờ","Cố ghi giờ cho nhiều ngày.",f->f.put("end",start.plusDays(1).toString()));
        invalid("TIME","Phiếu ghi giờ","Không ghi số giờ.",f->f.remove("hours"));
        scenario(9,"Phiếu ghi giờ","Thành viên ghi giờ cho việc được giao cho người khác.","taskId="+another,"HTTP 403",
            ()->code(post(URL),"MEMBER",form("TIME").put("taskId",another)));
        scenario(9,"Phiếu ghi giờ","Duyệt đủ 24 giờ cùng ngày, thử duyệt thêm.","20,25 + 3,75 + 0,01 giờ","HTTP 400",()->{
            var first=read(post(URL),"ADMIN",form("TIME").put("hours",20.25),201);
            finish(first,"APPROVED");
            finish(create("TIME"),"APPROVED");
            var extra=read(post(URL),"ADMIN",form("TIME").put("hours",0.01),201);
            return code(put(path(extra)),"ADMIN",extra.put("status","APPROVED").put("resolution","Kiểm tra"));
        });
        scenario(9,"Phiếu ghi giờ","Từ chối phiếu cũ rồi duyệt đủ một ngày.","24 giờ bị từ chối, 24 giờ hợp lệ","APPROVED",()->{
            finish(read(post(URL),"ADMIN",form("TIME").put("hours",24),201),"REJECTED");
            return finish(read(post(URL),"ADMIN",form("TIME").put("hours",24),201),"APPROVED").get("status").asText();
        });
        scenario(9,"Phiếu ghi giờ","Ghi giờ đúng ngày chốt sổ.","Ngày chốt bằng ngày ghi giờ","HTTP 409",()->{
            db.update("UPDATE ledger SET closed_on=? WHERE id=1",start);
            return code(post(URL),"ADMIN",form("TIME"));
        });
        scenario(9,"Phiếu ghi giờ","Ghi giờ ngày đầu tiên sau khi chốt sổ.","Ngày chốt trước ngày ghi giờ một ngày","HTTP 201",()->{
            db.update("UPDATE ledger SET closed_on=? WHERE id=1",start.minusDays(1));
            return code(post(URL),"ADMIN",form("TIME"));
        });
    }

    private void search() {
        for(String[] args:new String[][]{{"size","0"},{"size","101"},{"page","-1"},{"taskId","-1"},
                {"q","x".repeat(161)},{"type","INVALID"},{"status","ARCHIVED"}}) {
            scenario(10,"Tra cứu","Từ chối bộ lọc không hợp lệ.",args[0]+"="+args[1],"HTTP 400",
                ()->code(get(URL).param("projectId",""+project).param(args[0],args[1]),"ADMIN",null));
        }
        scenario(10,"Tra cứu","Tìm ký tự đặc biệt theo nghĩa đen, bỏ qua hoa thường.","q=KIỂM_100%!","1",()->{
            read(post(URL),"ADMIN",form("ISSUE").put("description","kiểm_100%!"),201);
            read(post(URL),"ADMIN",form("ISSUE").put("description","kiểm x 1000!"),201);
            return read(get(URL).param("projectId",""+project).param("q","KIỂM_100%!"),"VIEWER",null,200).get("total").asText();
        });
        scenario(10,"Tra cứu","Đọc trang thứ hai theo thứ tự mới nhất trước.","size=1; page=1; q=Kiểm thử trang","Kiểm thử trang 2 · 3",()->{
            for(int i=1;i<=3;i++) read(post(URL),"ADMIN",form("ISSUE").put("title","Kiểm thử trang "+i),201);
            var page=read(get(URL).param("projectId",""+project).param("size","1").param("page","1")
                .param("q","Kiểm thử trang"),"VIEWER",null,200);
            return page.get("items").required(0).get("title").asText()+" · "+page.get("total").asInt();
        });
        scenario(10,"Tra cứu","Kết hợp dự án, trạng thái, loại và kết quả xử lý.","ISSUE, CLOSED, q=biên bản","1",()->{
            finish(create("ISSUE"),"CLOSED");
            create("ISSUE");
            finish(create("MEETING"),"CLOSED");
            return read(get(URL).param("projectId",""+project).param("type","ISSUE").param("status","CLOSED")
                .param("q","biên bản"),"VIEWER",null,200).get("total").asText();
        });
        scenario(3,"Phiên truy cập","Đọc hồ sơ khi chưa đăng nhập.","projectId="+project,"HTTP 401",
            ()->code(get(URL).param("projectId",""+project),null,null));
        scenario(3,"Phiên truy cập","Gửi yêu cầu tạo thiếu mã chống giả mạo.","POST /api/pm","HTTP 403",()->
            "HTTP "+mvc.perform(post(URL).with(user("admin").roles("ADMIN")).contentType("application/json")
                .content(form("ISSUE").toString())).andReturn().getResponse().getStatus());
    }

    private void integrity() {
        scenario(9,"Phiếu ghi giờ","Dời một phiếu cũ từ kỳ đã khóa sang kỳ mở.","Ngày cũ bằng ngày chốt, ngày mới sau ngày chốt","HTTP 409",()->{
            var row=create("TIME");
            db.update("UPDATE ledger SET closed_on=? WHERE id=1",start);
            return code(put(path(row)),"ADMIN",row.put("start",start.plusDays(1).toString()));
        });
        scenario(9,"Phiếu ghi giờ","Cấm xóa phiếu thuộc kỳ đã khóa.","Ngày ghi giờ bằng ngày chốt","HTTP 409",()->{
            var row=create("TIME");
            db.update("UPDATE ledger SET closed_on=? WHERE id=1",start);
            return code(delete(path(row)+"?version=0"),"ADMIN",null);
        });
        scenario(9,"Phiếu ghi giờ","Duyệt phiếu cũ của kỳ đã khóa.","Ngày ghi giờ bằng ngày chốt","HTTP 409",()->{
            var row=create("TIME");
            db.update("UPDATE ledger SET closed_on=? WHERE id=1",start);
            return code(put(path(row)),"ADMIN",row.put("status","APPROVED").put("resolution","Đã duyệt"));
        });
        scenario(9,"Phiếu ghi giờ","Kiểm tra trần giờ làm trên hai dự án trong một ngày.","24 giờ ở CS và 1 giờ dự án thứ hai","HTTP 400",()->{
            finish(read(post(URL),"ADMIN",form("TIME").put("hours",24),201),"APPROVED");
            var row=read(post(URL),"ADMIN",form("TIME").put("hours",1).put("projectId",other).put("taskId",foreign),201);
            return code(put(path(row)),"ADMIN",row.put("status","APPROVED").put("resolution","Đã xem"));
        });
        scenario(9,"Phiếu ghi giờ","Đối chiếu giờ trên công việc trước và sau duyệt để tránh cộng trùng.","3,75 giờ","Không đổi",()->{
            String sql="SELECT spent FROM tasks WHERE id=?";
            var before=db.queryForObject(sql,java.math.BigDecimal.class,task);
            finish(create("TIME"),"APPROVED");
            return before.equals(db.queryForObject(sql,java.math.BigDecimal.class,task))?"Không đổi":"Đã thay đổi";
        });
        scenario(4,"Yêu cầu thay đổi","So sánh trạng thái trước và sau phê duyệt trong nhật ký.","APPROVED","PENDING → APPROVED",()->{
            var row=finish(create("CHANGE"),"APPROVED");
            var log=db.queryForMap("SELECT old_values,new_values FROM events WHERE entity_type='pm_records' AND entity_id=? ORDER BY id DESC LIMIT 1",row.get("id").asLong());
            return json.readTree(log.get("old_values").toString()).get("status").asText()+" → "+
                json.readTree(log.get("new_values").toString()).get("status").asText();
        });
        scenario(4,"Vướng mắc","Kiểm tra thao tác thất bại không ghi sự kiện mới.","version=19","1 sự kiện",()->{
            var row=create("ISSUE");
            assertEquals("HTTP 409",code(put(path(row)),"ADMIN",row.put("version",19)));
            return db.queryForObject("SELECT COUNT(*) FROM events WHERE entity_type='pm_records' AND entity_id=?",Long.class,row.get("id").asLong())+" sự kiện";
        });
        scenario(6,"Vướng mắc","Thử chuyển hồ sơ sang dự án khác.","projectId="+other,"HTTP 400",()->{
            var row=create("ISSUE");
            return code(put(path(row)),"ADMIN",row.put("projectId",other));
        });
        scenario(6,"Vướng mắc","Thử thay loại hồ sơ.","ISSUE → MEETING","HTTP 400",()->{
            var row=create("ISSUE");
            return code(put(path(row)),"ADMIN",row.put("type","MEETING"));
        });
        scenario(6,"Vướng mắc","Thay mã trong nội dung khác mã trên đường dẫn.","id=999999","HTTP 400",()->{
            var row=create("ISSUE");
            return code(put(path(row)),"ADMIN",row.put("id",999999));
        });
        scenario(6,"Vướng mắc","Sửa tên tác giả khi cập nhật.","author=viewer","HTTP 400",()->{
            var row=create("ISSUE");
            return code(put(path(row)),"ADMIN",row.put("author","viewer"));
        });
        scenario(8,"Đợt phát triển","Xóa đợt đang mở và kiểm tra bảng liên kết.","Hai công việc","0 liên kết",()->{
            var row=create("SPRINT");
            assertEquals("HTTP 204",code(delete(path(row)+"?version=0"),"ADMIN",null));
            return db.queryForObject("SELECT COUNT(*) FROM pm_sprint_tasks WHERE record_id=?",Long.class,row.get("id").asLong())+" liên kết";
        });
        scenario(10,"Tra cứu","Đọc trang nằm ngoài danh sách.","page=99999","0 hồ sơ",()->
            read(get(URL).param("projectId",""+project).param("page","99999"),"VIEWER",null,200).get("items").size()+" hồ sơ");
        scenario(10,"Tra cứu","Tìm trang thuộc dự án không tồn tại với quyền quản trị.","projectId=999999","HTTP 404",()->
            code(get(URL).param("projectId","999999"),"ADMIN",null));
    }
}
