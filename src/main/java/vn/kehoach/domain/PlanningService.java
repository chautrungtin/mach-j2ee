package vn.kehoach.domain;

import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import vn.kehoach.AccessScope;
import static vn.kehoach.domain.PortfolioService.*;

@Service
@Transactional
class PlanningService {
    private final JdbcTemplate db;
    private final PortfolioRepository repo;
    private final PortfolioQueries queries;
    private final AccessScope access;

    PlanningService(JdbcTemplate db,PortfolioRepository repo,PortfolioQueries queries,AccessScope access) {
        this.db=db;
        this.repo=repo;
        this.queries=queries;
        this.access=access;
    }

    public void close(YearMonth month) {
        if(!access.admin()) deny();
        if(month==null || month.getYear()<1900 || month.isAfter(YearMonth.now(PortfolioQueries.ZONE))) throw new IllegalArgumentException();
        LocalDate old=repo.ledger(true);
        LocalDate end=month.atEndOfMonth();
        checkDate(end,old);
        if(db.queryForObject("SELECT count(*) FROM costs WHERE status='PENDING' AND incurred_on<=?",Long.class,end)>0)
            throw new Rule("Còn khoản chi chờ duyệt trong kỳ. Hãy xử lý trước khi khóa.");
        if(db.queryForObject("SELECT count(*) FROM pm_records WHERE entry_type='TIME' AND status='PENDING' AND start_date<=?",Long.class,end)>0)
            throw new Rule("Còn phiếu ghi giờ chờ duyệt trong kỳ.");
        db.update("INSERT INTO rate_periods(person_id,through_date,rate) SELECT id,?,rate FROM people",end);
        db.update("UPDATE ledger SET closed_on=? WHERE id=1",end);
        repo.audit(access.username(),"Khóa sổ đến "+month,"ledger",1,
            old==null?Map.of():Map.of("closedOn",old),Map.of("closedOn",end));
    }

    public void addHoliday(Long personId,LocalDate date,String title) {
        if(!access.admin()) deny();
        if(date==null || title==null || title.isBlank() || title.length()>150) throw new IllegalArgumentException();
        checkDate(date,repo.ledger(true));
        if(personId==null && db.queryForObject("SELECT count(*) FROM holidays WHERE off_date=? AND person_id IS NULL",
                Long.class,date)>0) throw new Rule("Đã có ngày nghỉ chung vào ngày này.");
        var key=new GeneratedKeyHolder();
        db.update(c -> {
            var ps=c.prepareStatement("INSERT INTO holidays(person_id,off_date,title) VALUES (?,?,?)",new String[]{"id"});
            ps.setObject(1,personId,java.sql.Types.BIGINT);
            ps.setObject(2,date);
            ps.setString(3,title.strip());
            return ps;
        },key);
        var fields=new HashMap<String,Object>();
        fields.put("personId",personId);
        fields.put("date",date);
        repo.audit(access.username(),"Thêm ngày nghỉ "+date,"holidays",key.getKey().longValue(),Map.of(),fields);
    }

    public void removeHoliday(long id) {
        if(!access.admin()) deny();
        var closed=repo.ledger(true);
        var row=db.queryForMap("SELECT off_date AS \"date\",person_id AS \"personId\" FROM holidays WHERE id=?",id);
        checkDate(day(row,"date"),closed);
        db.update("DELETE FROM holidays WHERE id=?",id);
        repo.audit(access.username(),"Xóa ngày nghỉ "+row.get("date"),"holidays",id,row,Map.of());
    }

    private static class Allocation {
        final Set<LocalDate> off=new HashSet<>();
        final NavigableMap<LocalDate,BigDecimal> rates=new TreeMap<>();
        BigDecimal current=BigDecimal.ZERO, estimate=BigDecimal.ZERO;
        double total,allocated,capacity;
        int count;
        BigDecimal rateOn(LocalDate date) {
            var period=rates.ceilingEntry(date);
            return period==null?current:period.getValue();
        }
        boolean working(LocalDate date) {
            return date.getDayOfWeek().getValue()<=5 && !off.contains(date);
        }
        long days(LocalDate a,LocalDate b) {
            long span=ChronoUnit.DAYS.between(a,b)+1;
            long weekdays=5*(span/7);
            for(int i=0;i<span%7;i++) if(a.plusDays(i).getDayOfWeek().getValue()<=5) weekdays++;
            return weekdays-off.stream().filter(d -> !d.isBefore(a) && !d.isAfter(b) &&
                    d.getDayOfWeek().getValue()<=5).count();
        }
        void assign(Map<String,Object> task,LocalDate monday,Long filter) {
            LocalDate first=day(task,"start"),last=day(task,"end");
            long n=days(first,last);
            BigDecimal hours=(BigDecimal)task.get("hours");
            boolean selected=filter==null || filter==0 || filter==number(task,"projectId");
            int share=0;
            for(int i=0;i<7;i++) {
                LocalDate d=monday.plusDays(i);
                // Tasks without a working day still signal overload on their first day.
                if(d.isBefore(first) || d.isAfter(last) || (n>0?!working(d):!d.equals(first))) continue;
                share++;
                if(selected) estimate=estimate.add(hours.multiply(rateOn(d)).divide(
                    BigDecimal.valueOf(Math.max(n,1)),MathContext.DECIMAL128));
            }
            double h=hours.doubleValue()*share/Math.max(n,1);
            total+=h;
            if(selected && share>0) { allocated+=h; count++; }
        }
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public List<Map<String,Object>> workload(LocalDate monday,Long projectId) {
        if(monday.getDayOfWeek()!=DayOfWeek.MONDAY || monday.getYear()<1900 || monday.getYear()>9998)
            throw new IllegalArgumentException();
        boolean admin=access.admin();
        if(projectId!=null && projectId!=0 && !access.canSee(projectId)) deny();
        Map<Long,Allocation> staff=new LinkedHashMap<>();
        for(var person:queries.staff()) {
            var a=new Allocation();
            if(admin) a.current=BigDecimal.valueOf(number(person,"rate"));
            a.capacity=((Number)person.get("capacity")).doubleValue();
            staff.put(number(person,"id"),a);
        }
        for(var h:queries.holidays()) {
            var date=day(h,"date");
            if(h.get("personId")==null) staff.values().forEach(a -> a.off.add(date));
            else staff.get(number(h,"personId")).off.add(date);
        }
        if(admin) db.query("SELECT person_id,through_date,rate FROM rate_periods WHERE through_date>=?",rs -> {
            staff.get(rs.getLong(1)).rates.put(rs.getObject(2,LocalDate.class),rs.getBigDecimal(3));
        },monday);
        for(var task:queries.weekTasks(monday)) staff.get(number(task,"personId")).assign(task,monday,projectId);
        var result=new ArrayList<Map<String,Object>>();
        staff.forEach((id,a)->{
            var row=new LinkedHashMap<String,Object>();
            row.put("personId",id);
            row.put("allocated",a.allocated);
            row.put("total",a.total);
            row.put("capacity",a.capacity*a.days(monday,monday.plusDays(6))/5);
            row.put("count",a.count);
            if(admin) {
                row.put("rate",a.rateOn(monday));
                row.put("estimate",a.estimate.setScale(0,RoundingMode.HALF_UP).toPlainString());
            }
            result.add(row);
        });
        return result;
    }
}
