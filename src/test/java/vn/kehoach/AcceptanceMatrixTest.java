package vn.kehoach;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:matrix;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password="
})
@ActiveProfiles("demo")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class AcceptanceMatrixTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager manager;
    private final List<DynamicTest> tests = new ArrayList<>();
    private final List<Map<String,String>> evidence = new ArrayList<>();
    private final Map<String,ObjectNode> valid = new LinkedHashMap<>();
    private ObjectNode demo;
    private final String admin="admin";
    private static final List<String> STATES=List.of("TODO","DOING","REVIEW","DONE");
    private static final List<String> PRIORITIES=List.of("LOW","MEDIUM","HIGH");
    private static final List<String> COSTS=List.of("PENDING","APPROVED","REJECTED");
    private static final Map<String,String> LABEL=Map.of("projects","Dự án","people","Nhân sự",
            "tasks","Công việc","risks","Rủi ro","costs","Khoản chi");

    @FunctionalInterface interface Check { String run() throws Exception; }

    private void scenario(String ac,String feature,String setup,String steps,String input,String expected,Check action) {
        String id=String.format(Locale.ROOT,"CORE-%04d",tests.size()+1);
        tests.add(DynamicTest.dynamicTest(id+" · "+feature+" · "+steps,()->{
            String actual="Chưa chạy";
            TransactionStatus tx=manager.getTransaction(new DefaultTransactionDefinition());
            try {
                actual=action.run();
                assertEquals(expected,actual,id+" "+input);
            } catch(AssertionError err) {
                if (actual.equals("Chưa chạy")) actual="Sai dữ liệu chuẩn bị. "+err.getMessage();
                throw err;
            } catch(Exception e) {
                actual="Lỗi thực thi "+e.getClass().getSimpleName();
                throw e;
            } finally {
                manager.rollback(tx);
                evidence.add(Map.of("id",id,"ac",ac,"feature",feature,"precondition",setup,
                     "steps",steps,"input",input,"expected",expected,"actual",actual,
                     "result",expected.equals(actual)?"PASS":"FAIL"));
            }
        }));
    }

    @AfterAll void publish() throws Exception {
        Files.createDirectories(Path.of("target"));
        json.writerWithDefaultPrettyPrinter().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValue(Path.of("target/acceptance-core.json").toFile(),evidence);
        assertEquals(tests.size(),evidence.size());
    }

    private MockHttpServletResponse send(String role,String method,String path,JsonNode body) throws Exception {
        var req=MockMvcRequestBuilders.request(HttpMethod.valueOf(method),"/api/"+path)
                .with(user(role).roles(role.toUpperCase(Locale.ROOT))).with(csrf());
        if(body!=null) req.contentType(MediaType.APPLICATION_JSON).content(body.toString());
        return mvc.perform(req).andReturn().getResponse();
    }
    private ObjectNode row(String method,String path,JsonNode body) throws Exception {
        var res=send(admin,method,path,body);
        assertEquals(method.equals("POST")?201:200,res.getStatus(),path);
        return (ObjectNode)json.readTree(res.getContentAsByteArray());
    }
    private ObjectNode first(String kind) {return (ObjectNode)demo.required(kind).get(0).deepCopy();}
    private ObjectNode sample(String kind) {return valid.get(kind).deepCopy();}
    private String http(int code) {return "HTTP "+code;}
    private int count(String kind) throws Exception {return row("GET","data",null).required(kind).size();}
    private String compact(JsonNode value) {
        if(value.isTextual() && value.textValue().length()>80)
            return "chuỗi gồm "+value.textValue().length()+" ký tự "+value.textValue().substring(0,1);
        return value.toString();
    }

    @TestFactory Stream<DynamicTest> acceptance() throws Exception {
        demo=row("GET","data",null);
        for(String kind:List.of("projects","people","tasks","risks","costs")) {
            ObjectNode base=first(kind);
            base.remove(List.of("id","version"));
            valid.put(kind,base);
        }
        valid.get("projects").put("code","QA-ABC").put("start","2025-01-01").put("end","2025-12-31");
        valid.get("costs").put("status","PENDING");
        validation();
        permissions();
        lifecycle();
        filters();
        calendar();
        return tests.stream();
    }

    private void field(String kind,String key,Object value,int expected) {
        ObjectNode body=sample(kind);
        if(value==null) body.remove(key);
        else body.set(key,json.valueToTree(value));
        String input=key+" = "+(value==null?"bỏ trường":compact(body.get(key)));
        int original=demo.get(kind).size();
        scenario("AC-C01",LABEL.get(kind)+" · "+key,"Quản trị đăng nhập, các trường còn lại hợp lệ theo mẫu "+kind+".",
                "Gửi POST /api/"+kind+" rồi đọc lại danh mục để đếm bản ghi.",input,
                http(expected)+", "+(original+(expected==201?1:0))+" bản ghi",()->{
                    var response=send(admin,"POST",kind,body);
                    return http(response.getStatus())+", "+count(kind)+" bản ghi";
                });
    }
    private void bad(String kind,String key,Object... values) {
        for(Object v:values) field(kind,key,v,400);
    }
    private void good(String kind,String key,Object... values) {
        for(Object v:values) field(kind,key,v,201);
    }
    private void textField(String kind,String key,int max,boolean optional) {
        if(optional) good(kind,key,null,json.nullNode(),"","  ");
        else bad(kind,key,null,json.nullNode(),"","  ","\t\n");
        bad(kind,key,"Á".repeat(max+1),List.of("sai"),Map.of("x",1));
        good(kind,key,"Á","Á".repeat(max),"  Bàn giao  ","Cập nhật – đợt 2");
    }
    private void number(String kind,String key,int min,long max,boolean hours) {
        bad(kind,key,null,json.nullNode(),"","sai",false,List.of(1),min-1,max+1);
        good(kind,key,min,min+1,max-1,max);
        if(hours) {
            double upper=key.equals("capacity")?168.00:99999.99;
            bad(kind,key,0.001,-0.01,upper+0.01);
            good(kind,key,0.01,7.25,key.equals("capacity")?167.99:upper);
        } else bad(kind,key,min+0.5);
    }
    private void options(String kind,String key,List<String> choices) {
        bad(kind,key,null,json.nullNode(),"",choices.getFirst().toLowerCase(Locale.ROOT),"KHAC",
                choices.getFirst()+" ",List.of(choices.getFirst()));
        for(String choice:choices) good(kind,key,choice);
    }
    private void validation() {
        textField("projects","name",160,false);
        textField("projects","description",4000,true);
        textField("people","name",120,false);
        textField("people","role",100,false);
        textField("tasks","title",240,false);
        textField("tasks","description",4000,true);
        textField("risks","title",240,false);
        textField("risks","response",4000,true);
        textField("costs","title",240,false);
        textField("costs","category",100,false);
        bad("projects","code",null,json.nullNode(),"","   ","A B","a","DỰ_ÁN","C#","A".repeat(25));
        good("projects","code","A","QA_TEST-02","A".repeat(24),"123");
        field("projects","code",first("projects").get("code"),409);
        number("projects","budget",0,999999999999999L,false);
        number("people","rate",0,999999999,false);
        number("people","capacity",0,168,true);
        number("tasks","hours",0,99999,true);
        number("tasks","spent",0,99999,true);
        number("risks","probability",1,5,false);
        number("risks","impact",1,5,false);
        number("costs","amount",1,999999999999999L,false);
        options("projects","status",List.of("ACTIVE","PAUSED","DONE"));
        options("tasks","status",STATES);
        options("tasks","priority",PRIORITIES);
        options("risks","status",List.of("OPEN","MITIGATING","CLOSED"));
        for(String kind:valid.keySet()) {
            bad(kind,"unknownField","không khai báo");
            for(String key:List.of("start","end","date")) if(valid.get(kind).has(key)) {
                bad(kind,key,null,json.nullNode(),"","2025-02-29","2025-13-01","2025-04-31",
                        "2025-00-10","31/12/2025","hôm nay");
                good(kind,key,valid.get(kind).get(key));
            }
            for(String key:List.of("personId","projectId")) if(valid.get(kind).has(key)) {
                bad(kind,key,null,json.nullNode(),0,-1,1.4,"sai",true);
                field(kind,key,999999,kind.equals("tasks")&&key.equals("projectId")?404:409);
            }
        }
        good("projects","start","2024-02-29","2025-12-31");
        good("projects","end","2025-01-01");
        bad("projects","start","2026-01-01");
        bad("projects","end","2024-12-31");
        LocalDate a=LocalDate.parse(first("projects").get("start").asText());
        LocalDate b=LocalDate.parse(first("projects").get("end").asText());
        for(LocalDate from:List.of(a.minusDays(1),a,a.plusDays(1),b.minusDays(1),b,b.plusDays(1)))
            for(LocalDate to:List.of(a.minusDays(1),a,a.plusDays(1),b.minusDays(1),b,b.plusDays(1))) {
                ObjectNode task=sample("tasks").put("start",from.toString()).put("end",to.toString());
                int code=from.isBefore(a)||to.isAfter(b)||to.isBefore(from)?400:201;
                scenario("AC-C02","Lịch dự án","Dự án CS từ "+a+" đến "+b+".",
                    "Tạo việc trong dự án CS, đối chiếu hai đầu mốc kể cả ngày trùng.","Từ "+from+" đến "+to,
                    http(code),()->http(send(admin,"POST","tasks",task).getStatus()));
            }
    }

    private void permissions() {
        for(String role:List.of(admin,"viewer","member")) {
            for(String kind:valid.keySet()) for(String operation:List.of("POST","PUT","DELETE")) {
                // CS tasks belong to demo work packages. Exercise deletion on an independent task instead.
                boolean independent=kind.equals("tasks") && operation.equals("DELETE");
                ObjectNode existing=independent?(ObjectNode)demo.get("tasks").get(8).deepCopy():first(kind);
                if(kind.equals("costs") && operation.equals("DELETE")) continue; // Approved items have a separate rule.
                ObjectNode payload=operation.equals("POST")?sample(kind):existing;
                String path=kind+switch(operation) {
                    case "POST" -> "";
                    case "PUT" -> "/"+existing.get("id");
                    default -> "/"+existing.get("id")+"?version=0";
                };
                boolean granted=role.equals(admin)||role.equals("member")&&kind.equals("tasks")&&operation.equals("PUT");
                int code=granted?switch(operation){case "POST"->201;case "PUT"->200;default->204;}:403;
                if(granted && operation.equals("DELETE") && (kind.equals("projects") || kind.equals("people"))) code=409;
                int delta=code==201?1:code==204?-1:0;
                int original=demo.get(kind).size();
                scenario("AC-C03",LABEL.get(kind)+" · Quyền ghi","Đăng nhập bằng tài khoản "+role+".",
                    operation+" /api/"+path+" rồi đếm bản ghi bằng quyền quản trị.",
                    operation.equals("DELETE")?(independent?"Xóa việc chưa thuộc gói, mã "+existing.get("id")+", phiên bản 0":"Xóa bản ghi đầu tiên, phiên bản 0"):payload.toString(),
                    http(code)+", "+(original+delta)+" bản ghi",()->{
                        int result=send(role,operation,path,operation.equals("DELETE")?null:payload).getStatus();
                        return http(result)+", "+count(kind)+" bản ghi";
                    });
            }
        }
        for(int index:List.of(0,1,8)) {
            ObjectNode original=(ObjectNode)demo.get("tasks").get(index);
            Map<String,Object> fields=new LinkedHashMap<>();
            fields.put("title","Thay đổi tiêu đề");
            fields.put("personId",index==0?2:1);
            fields.put("projectId",index==8?1:2);
            fields.put("start",original.get("end"));
            fields.put("end",original.get("start"));
            fields.put("description","Giao thêm yêu cầu");
            fields.put("priority",original.get("priority").asText().equals("HIGH")?"LOW":"HIGH");
            fields.put("hours",37.5);
            fields.put("spent",2.25);
            fields.put("status","REVIEW");
            String owner=switch(index) {
                case 0 -> "việc mình phụ trách";
                case 1 -> "việc đồng nghiệp cùng dự án";
                default -> "việc ngoài dự án";
            };
            for(var e:fields.entrySet()) {
                ObjectNode body=original.deepCopy();
                body.set(e.getKey(),json.valueToTree(e.getValue()));
                int code=index==0 && List.of("spent","status").contains(e.getKey())?200:403;
                scenario("AC-C04","Phạm vi sửa việc","Thành viên member, "+owner+".",
                    "Sửa riêng trường "+e.getKey()+" bằng PUT /api/tasks/"+original.get("id")+". Đọc lại bằng tài khoản quản trị.",
                    e.getKey()+" từ "+original.get(e.getKey())+" thành "+body.get(e.getKey()),
                    http(code)+", phiên bản "+(code==200?1:0),()->{
                        int response=send("member","PUT","tasks/"+original.get("id"),body).getStatus();
                        var saved=row("GET","data",null).get("tasks").get(index);
                        return http(response)+", phiên bản "+saved.get("version");
                    });
            }
        }
        for(String kind:valid.keySet()) {
            for(Object version:Arrays.asList(null,json.nullNode(),-1,0.5,"0",true,1,Long.MAX_VALUE)) {
                ObjectNode item=first(kind);
                if(version==null) item.remove("version");
                else item.set("version",json.valueToTree(version));
                int code=version instanceof Number n && n.longValue()>=1?409:400;
                scenario("AC-C05",LABEL.get(kind)+" · Phiên bản","Quản trị viên, bản ghi gốc có version = 0.",
                    "PUT /api/"+kind+"/"+item.get("id")+" và kiểm tra nhật ký.",
                    "version = "+(version==null?"bỏ trường":item.get("version")),
                    http(code)+", không có sự kiện mới",()->{
                        int response=send(admin,"PUT",kind+"/"+item.get("id"),item).getStatus();
                        return http(response)+(row("GET","data",null).get("events").equals(demo.get("events"))
                                ?", không có sự kiện mới":", phát sinh sự kiện");
                    });
            }
        }
    }

    private void lifecycle() {
        for(String kind:List.of("tasks","risks","projects","costs")) {
            var states=switch(kind) {
                case "tasks" -> STATES;
                case "risks" -> List.of("OPEN","MITIGATING","CLOSED");
                case "projects" -> List.of("ACTIVE","PAUSED","DONE");
                default -> COSTS;
            };
            for(String from:states) for(String to:states) {
                var edits=kind.equals("costs")?List.of("status","title","date","category","amount","projectId"):List.of("status");
                for(String field:edits) {
                    boolean eitherPending=from.equals("PENDING")||to.equals("PENDING");
                    boolean validEdit=field.equals("status")||from.equals("PENDING")&&to.equals("PENDING");
                    int code=kind.equals("costs")&&(!validEdit || !eitherPending&&!from.equals(to))?409:200;
                    String pair=from+" → "+to;
                    scenario("AC-C06",LABEL.get(kind)+" · Trạng thái","Quản trị tạo bản ghi ở trạng thái "+from+".",
                        "Chuyển trạng thái bằng PUT, so sánh trạng thái và phiên bản sau khi lưu.",
                        pair+(field.equals("status")?", giữ nội dung":", đồng thời đổi "+field),
                        http(code)+", "+(code==200?to:from)+", tăng phiên bản "+(code==200?1:0),()->{
                            var body=sample(kind).put("status",from);
                            var created=row("POST",kind,body);
                            String path=kind+"/"+created.get("id");
                            if(!created.get("status").asText().equals(from)) created=row("PUT",path,created.put("status",from));
                            var update=created.deepCopy().put("status",to);
                            switch(field) {
                                case "title" -> update.put(field,"Đổi tên");
                                case "category" -> update.put(field,"Vận hành");
                                case "amount" -> update.put(field,55000);
                                case "date" -> update.put(field,"2024-01-15");
                                case "projectId" -> update.put(field,demo.get("projects").get(1).get("id").asLong());
                            }
                            var result=send(admin,"PUT",path,update);
                            var rows=row("GET","data",null).get(kind);
                            var saved=rows.get(rows.size()-1);
                            return http(result.getStatus())+", "+saved.get("status").asText()+", tăng phiên bản "+
                                    (saved.get("version").asLong()-created.get("version").asLong());
                        });
                }
            }
        }
        for(int p=1;p<=5;p++) for(int i=1;i<=5;i++) {
            var body=sample("risks").put("probability",p).put("impact",i);
            scenario("AC-C07","Ma trận rủi ro","Quản trị đăng nhập. Người xử lý thuộc danh mục nhân sự.",
                "Tạo rủi ro, lấy hai mức đã lưu và tính lại điểm.","Xác suất "+p+", tác động "+i,
                "Ô "+p+" × "+i+", điểm "+(p*i),()->{
                    var saved=row("POST","risks",body);
                    int prob=saved.get("probability").asInt(), impact=saved.get("impact").asInt();
                    return "Ô "+prob+" × "+impact+", điểm "+(prob*impact);
                });
        }
    }

    private void listCase(String role,String feature,String query,Predicate<JsonNode> filter,long after,int limit) {
        var matches=new ArrayList<Long>();
        long visible=first("projects").get("id").asLong();
        for(JsonNode item:demo.get("tasks")) {
            if(!role.equals(admin) && item.get("projectId").asLong()!=visible) continue;
            if(filter.test(item)&&item.get("id").asLong()>after) matches.add(item.get("id").asLong());
        }
        boolean more=matches.size()>limit;
        String url="tasks-page?after="+after+"&limit="+limit+query;
        var ids=matches.subList(0,Math.min(limit,matches.size()));
        String next=more?String.valueOf(ids.getLast()):"null";
        scenario("AC-C08",feature,"Tài khoản "+role+". Dữ liệu mẫu có 48 việc, 8 việc mỗi dự án.",
            "GET /api/tasks-page rồi đối chiếu danh sách mã tăng dần và con trỏ trang sau.",url,
            "Mã "+ids+", next = "+next,()->{
                var res=send(role,"GET",url,null);
                if(res.getStatus()!=200) return http(res.getStatus());
                JsonNode page=json.readTree(res.getContentAsByteArray());
                var actual=new ArrayList<Long>();
                for(JsonNode task:page.required("items")) actual.add(task.required("id").asLong());
                return "Mã "+actual+", next = "+page.required("next");
            });
    }
    private void filters() {
        for(String role:List.of(admin,"member","viewer")) {
            for(int limit:List.of(1,3,8,9,48,50,200)) {
                for(long cursor:List.of(0L,3L,7L,8L,46L,48L)) {
                    if(!role.equals(admin)&&cursor>8) continue;
                    if(limit>=9 && !role.equals(admin) && cursor>0) continue;
                    if(limit>=48 && cursor>0) continue;
                    listCase(role,"Phân trang tại ranh giới dự án","",t->true,cursor,limit);
                }
            }
            for(String state:STATES) for(String priority:PRIORITIES) {
                listCase(role,"Lọc trạng thái và ưu tiên","&status="+state+"&priority="+priority,
                    t->state.equals(t.get("status").asText())&&priority.equals(t.get("priority").asText()),0,3);
            }
            for(String query:List.of("kiểm","KHO","DỮ LIỆU","đồng","bàn giao","máy","_","!","CHỮ KÝ")) {
                listCase(role,"Tìm kiếm tiếng Việt và ký tự đặc biệt","&q="+query,
                        t->t.get("title").asText().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)),0,5);
            }
            for(JsonNode person:demo.get("people")) {
                long personId=person.get("id").asLong();
                listCase(role,"Lọc công việc theo người phụ trách","&personId="+personId,
                        t->t.get("personId").asLong()==personId,0,3);
            }
            for(JsonNode project:demo.get("projects")) {
                long pid=project.get("id").asLong();
                for(String flag:List.of("overdue","dueWithinWeek","all")) {
                    var today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
                    String query="&projectId="+pid+(flag.equals("all")?"":"&"+flag+"=true");
                    listCase(role,"Phạm vi dự án và hạn xử lý",query,t->{
                        if(t.get("projectId").asLong()!=pid) return false;
                        if(flag.equals("all")) return true;
                        if(t.get("status").asText().equals("DONE")) return false;
                        var d=LocalDate.parse(t.get("end").asText());
                        return flag.equals("overdue")?d.isBefore(today):!d.isBefore(today)&&d.isBefore(today.plusDays(7));
                    },0,6);
                }
            }
        }
        for(String role:List.of(admin,"member")) {
            LocalDate first=LocalDate.parse(first("tasks").get("start").asText());
            for(int offset:List.of(-14,-1,0,1,6,7,13,21,35,42,55,56)) for(int horizon:List.of(1,7,14,31)) {
                var from=first.plusDays(offset);
                var to=from.plusDays(horizon-1);
                listCase(role,"Lịch giao nhau "+horizon+" ngày","&from="+from+"&to="+to,
                    t->!LocalDate.parse(t.get("start").asText()).isAfter(to)&&
                            !LocalDate.parse(t.get("end").asText()).isBefore(from),0,5);
            }
        }
        for(String bad:List.of("limit=0","limit=-1","limit=201","limit=2147483648","limit=1.5","after=-1",
                "after=sai","after=3.1","from=2025-02-29","to=2025-06-31","from=2025-01-02&to=2025-01-01",
                "q="+"a".repeat(201),"projectId=A","personId=B","overdue=khong")) {
            scenario("AC-C09","Tham số truy vấn","Quản trị đã đăng nhập.","GET /api/tasks-page với tham số sai.",
                    bad,http(400),()->http(send(admin,"GET","tasks-page?"+bad,null).getStatus()));
        }
    }

    private void calendar() {
        var monday=LocalDate.of(2025,6,2);
        for(int offset=0;offset<7;offset++) for(int length:List.of(1,2,5,7,8,10,14,21)) {
            var start=monday.plusDays(offset);
            var end=start.plusDays(length-1);
            for(String mode:List.of("Không nghỉ","Nghỉ chung thứ Hai","Nghỉ riêng thứ Sáu","Nghỉ riêng vào hai ngày khác tuần")) {
                var off=switch(mode) {
                    case "Nghỉ chung thứ Hai" -> List.of(monday);
                    case "Nghỉ riêng thứ Sáu" -> List.of(monday.plusDays(4));
                    case "Nghỉ riêng vào hai ngày khác tuần" -> List.of(monday.plusDays(3),monday.plusDays(7));
                    default -> List.<LocalDate>of();
                };
                Predicate<LocalDate> working=d->d.getDayOfWeek().getValue()<=5&&!off.contains(d);
                var days=start.datesUntil(end.plusDays(1)).filter(working).toList();
                long selected=days.stream().filter(d->d.isBefore(monday.plusWeeks(1))).count();
                int capacity=(int)monday.datesUntil(monday.plusWeeks(1)).filter(working).count()*8;
                double hours=days.isEmpty()?30d:30d*selected/days.size();
                int jobs=hours==0?0:1;
                long estimate=Math.round(hours*210000);
                String expected=allocation(capacity,hours,jobs,estimate);
                scenario("AC-C10","Phân bổ giờ qua ngày nghỉ","Quản trị, nhân sự mới có 40 giờ/tuần, đơn giá 210.000 đồng/giờ.",
                    "Tạo việc 30 giờ, nhập lịch nghỉ rồi đọc /api/workload?start="+monday+".",
                    "Từ "+start+" đến "+end+". "+mode+" "+off,expected,()->{
                        long project=row("POST","projects",sample("projects")).get("id").asLong();
                        long person=row("POST","people",sample("people").put("name","Bình").put("capacity",40)
                                .put("rate",210000)).get("id").asLong();
                        row("POST","tasks",sample("tasks").put("projectId",project).put("personId",person)
                                .put("hours",30).put("spent",0).put("status","DOING")
                                .put("start",start.toString()).put("end",end.toString()));
                        for(LocalDate date:off) {
                            var holiday=json.createObjectNode().put("date",date.toString()).put("title",mode);
                            if(!mode.startsWith("Nghỉ chung")) holiday.put("personId",person);
                            assertEquals(201,send(admin,"POST","holidays",holiday).getStatus());
                        }
                        var response=send(admin,"GET","workload?start="+monday,null);
                        if(response.getStatus()!=200) return http(response.getStatus());
                        for(JsonNode entry:json.readTree(response.getContentAsByteArray())) {
                            if(entry.get("personId").asLong()==person)
                                return allocation(entry.get("capacity").asDouble(),entry.get("allocated").asDouble(),
                                        entry.get("count").asInt(),entry.get("estimate").asLong());
                        }
                        return "Thiếu nhân sự";
                    });
            }
        }
    }
    private String allocation(double capacity,double hours,int count,long estimate) {
        return String.format(Locale.ROOT,"Tối đa %.2f giờ, phân bổ %.4f giờ, %d việc, dự toán %d đồng",capacity,hours,count,estimate);
    }
}
