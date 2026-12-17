package vn.kehoach.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@org.springframework.core.annotation.Order(1)
@Profile("demo & !prod")
class DemoPortfolio implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PortfolioService service;
    private final ObjectMapper mapper;

    DemoPortfolio(JdbcTemplate db, PortfolioService service, ObjectMapper mapper) {
        this.db = db;
        this.service = service;
        this.mapper = mapper;
    }

    private long add(Register register, Object fields) {
        return ((Number)service.seed(register,mapper.valueToTree(fields)).get("id")).longValue();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (String table : List.of("events","projects","people")) {
            if (Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM "+table+")",Boolean.class))) return;
        }
        String[] names = {"Trần Minh Anh","Nguyễn Hoàng Nam","Phạm Hải Yến","Đỗ Anh Tuấn",
                "Lê Thu Hà","Võ Quốc Bảo","Trương Gia Hân","Mai Đức Long"};
        String[] roles = {"Phân tích nghiệp vụ","Kỹ sư hệ thống","Thiết kế sản phẩm","Lập trình giao diện",
                "Kiểm thử","Vận hành hạ tầng","Phát triển di động","Kỹ sư dữ liệu"};
        long[] owners = new long[names.length];
        for (int i=0;i<owners.length;i++) {
            owners[i] = add(Register.people,Map.of("name",names[i],"role",roles[i],
                    "capacity",i==4 ? 24 : 40,"rate",180000+25000*i));
        }
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        String[] projects = {"Cổng dịch vụ khách hàng","Ứng dụng giao hàng","Kho dữ liệu bán lẻ",
                "Thanh toán trực tuyến","Quản lý kho hàng","Chấm công di động"};
        String[] codes = {"CS","SHIP","DWH","PAY","WMS","HR"};
        String[] scopes = {"Tra cứu hợp đồng và tiếp nhận yêu cầu hỗ trợ trên cùng một cổng.",
                "Điều phối tuyến đường và xác nhận giao hàng bằng điện thoại.",
                "Tổng hợp doanh thu theo cửa hàng và nhóm sản phẩm mỗi ngày.",
                "Kết nối ngân hàng và đối soát giao dịch tự động.",
                "Kiểm kê theo mã vạch. Tạm dừng để chờ thiết bị đọc mã mới.",
                "Ghi nhận ca làm tại chi nhánh và xuất bảng công hàng tháng."};
        String[][] tasks = {
            {"Khảo sát bộ phận chăm sóc khách hàng","Chuẩn hóa dữ liệu hợp đồng","Thiết kế trang tra cứu","Dựng biểu mẫu hỗ trợ","Phân quyền theo hợp đồng","Kiểm thử quy trình tiếp nhận","Đo tốc độ tải trang","Hướng dẫn nhân viên trực tổng đài"},
            {"Thống nhất trạng thái đơn","Thiết kế bản đồ tuyến giao","Đồng bộ danh sách điểm dừng","Lưu chữ ký người nhận","Đồng bộ ảnh khi có mạng","Kiểm thử định vị trong hầm","Chạy thử tại hai bưu cục","Phát hành bản di động"},
            {"Lập danh mục nguồn dữ liệu","Đối chiếu mã cửa hàng","Chuyển dữ liệu lịch sử","Gộp bản ghi trùng","Tạo báo cáo doanh thu","Đối chiếu sổ bán hàng","Cấu hình cảnh báo sai lệch","Bàn giao kho dữ liệu"},
            {"Chốt quy tắc hoàn tiền","Kết nối môi trường thử nghiệm","Xác minh chữ ký giao dịch","Thiết kế màn hình thanh toán","Xử lý thông báo trùng","Đối soát cuối ngày","Chạy thử với ngân hàng","Theo dõi giao dịch đầu tiên"},
            {"Đánh số vị trí kệ","Thiết kế phiếu nhập kho","Nhập danh mục vật tư","Ghép nối máy quét","Cập nhật số tồn","Đối chiếu phiếu xuất","Kiểm kê thử tại kho Bắc","Tập huấn thủ kho"},
            {"Khảo sát quy định tính ca","Thiết kế lịch ca","Xác nhận vị trí chi nhánh","Ghi nhận giờ vào ca","Tính ca qua đêm","Xuất bảng công","Kiểm tra chênh lệch","Bàn giao cho phòng nhân sự"}
        };
        int[][] assigned = {{0,7,2,3,1,4,5,0},{0,2,1,6,6,4,0,6},{7,0,7,7,3,4,5,7},
                {0,5,1,3,1,7,4,5},{0,2,7,6,1,4,0,0},{0,2,6,6,1,3,4,0}};
        int[] complete = {5,3,6,2,3,8};
        int[] budgets = {320,450,280,390,195,180};
        String[] risks = {"Dữ liệu hợp đồng thiếu mã khách hàng","Thiết bị cũ mất tín hiệu định vị",
                "Báo cáo doanh thu lệch do hàng hoàn","Ngân hàng đổi lịch kiểm thử","Chậm bàn giao máy quét","Ca đêm sai ngày công"};
        String[] responses = {"Đối chiếu với danh mục kế toán trước khi nhập.","Lưu tọa độ cuối cùng và cho phép xác nhận thủ công.",
                "Tách bút toán hàng hoàn theo ngày phát sinh.","Giữ lịch kiểm thử dự phòng vào thứ Sáu.",
                "Mượn thiết bị cùng chuẩn để thử kết nối.","Đã đối chiếu với bảng công của ba chi nhánh."};
        for (int i=0;i<projects.length;i++) {
            int done = complete[i];
            LocalDate start = today.minusDays(done*7+4+i%3);
            long project = add(Register.projects, Map.of("name",projects[i],"code",codes[i],"start",start,
                    "end",start.plusDays(62),"budget",budgets[i]*1000000,
                    "status",i==5 ? "DONE" : i==4 ? "PAUSED" : "ACTIVE","description",scopes[i]));
            for (int j=0;j<8;j++) {
                LocalDate from = start.plusDays(j*7);
                int hours = 16+8*((i+j)%4);
                add(Register.tasks,Map.of("projectId",project,"personId",owners[assigned[i][j]],"title",tasks[i][j],
                    "start",from,"end",from.plusDays(j==done && i%2==0 ? 3 : 6),
                    "status",j<done ? "DONE" : j==done ? (i%2==0 ? "REVIEW" : "DOING") : "TODO",
                    "priority",List.of("MEDIUM","HIGH","LOW").get((i+j)%3),
                    "hours",hours,"spent",j<done ? hours-2 : j==done ? hours/2 : 0));
            }
            add(Register.risks,Map.of("projectId",project,"title",risks[i],"personId",owners[assigned[i][done%8]],
                    "probability",2+i%3,"impact",i==4 ? 5 : 3+i%3,"response",responses[i],
                    "status",i==5 ? "CLOSED" : i%2==0 ? "MITIGATING" : "OPEN"));
            add(Register.costs,Map.of("projectId",project,"title","Máy chủ thử nghiệm","date",start.plusDays(2),
                    "amount",(8+i)*1000000,"category","Hạ tầng"));
            add(Register.costs,Map.of("projectId",project,"title","Bản quyền công cụ triển khai","date",start.plusDays(10),
                    "amount",(10+i*3)*1000000,"category","Phần mềm"));
        }
    }
}
