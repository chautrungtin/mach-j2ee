package vn.kehoach.domain;

import java.time.LocalDate;
import java.util.*;
import static java.time.temporal.ChronoUnit.DAYS;

/** Finish-to-start precedence, inclusive calendar days. Planned starts are release dates. */
final class CriticalPath {
    record Activity(long id, LocalDate start, LocalDate end) {
        long span() { return DAYS.between(start,end); }
    }
    record Link(long predecessor,long successor,int lag) {}
    record Window(LocalDate start, LocalDate end, long slack) {}
    record Result(Map<Long,Window> windows,LocalDate finish) {}

    static Result schedule(List<Activity> jobs,List<Link> links) {
        Map<Long,Activity> byId=new LinkedHashMap<>();
        Map<Long,List<Link>> out=new HashMap<>();
        Map<Long,Integer> degree=new HashMap<>();
        Map<Long,LocalDate> first=new HashMap<>();
        for(var job:jobs) {
            if(job.span()<0 || byId.put(job.id,job)!=null) throw new IllegalArgumentException();
            degree.put(job.id,0);
            first.put(job.id,job.start);
        }
        for(var edge:links) {
            if(!byId.containsKey(edge.predecessor) || !byId.containsKey(edge.successor)
                    || edge.lag<0 || edge.lag>365) throw new IllegalArgumentException();
            out.computeIfAbsent(edge.predecessor, k -> new ArrayList<>()).add(edge);
            degree.merge(edge.successor,1,Integer::sum);
        }
        var roots=new ArrayDeque<Long>();
        var order=new ArrayList<Long>();
        for(long id:byId.keySet()) if(degree.get(id)==0) roots.add(id);
        LocalDate finish=null;
        while(!roots.isEmpty()) {
            long id=roots.remove();
            order.add(id);
            var end=first.get(id).plusDays(byId.get(id).span());
            if(finish==null || end.isAfter(finish)) finish=end;
            for(var edge:out.getOrDefault(id,List.of())) {
                long next=edge.successor;
                LocalDate possible=end.plusDays(1L+edge.lag);
                if(first.get(next).isBefore(possible)) first.put(next,possible);
                if(degree.merge(next,-1,Integer::sum)==0) roots.add(next);
            }
        }
        if(order.size()!=jobs.size()) throw new PortfolioService.Rule("Liên kết tạo vòng phụ thuộc.");
        Map<Long,Window> windows=new HashMap<>();
        for(long id:order.reversed()) {
            var last=finish;
            for(var edge:out.getOrDefault(id,List.of())) {
                var next=windows.get(edge.successor);
                var bound=next.start.plusDays(next.slack-1L-edge.lag);
                if(bound.isBefore(last)) last=bound;
            }
            var end=first.get(id).plusDays(byId.get(id).span());
            windows.put(id,new Window(first.get(id),end,DAYS.between(end,last)));
        }
        return new Result(windows,finish);
    }
}
