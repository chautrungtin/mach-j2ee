package vn.kehoach.domain;

import java.util.*;
import java.time.LocalDate;
import java.nio.file.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import static vn.kehoach.domain.CriticalPath.*;
import static org.junit.jupiter.api.Assertions.*;
import static java.time.temporal.ChronoUnit.DAYS;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CriticalPathTest {
    private static final LocalDate BASE=LocalDate.of(2028,2,28);
    private final List<Map<String,String>> proof=new ArrayList<>();
    private final List<DynamicTest> cases=new ArrayList<>();
    private static final int[][] EDGES={{0,1},{0,2},{0,3},{1,2},{1,3},{2,3}};

    // Independent oracle: enumerate every path starting at each release date,
    // then measure float by delaying one activity until the finish changes.
    private long[] enumerate(List<Activity> jobs,List<Link> links,int delayed,long delay) {
        long[] finish={-1,-1,-1,-1};
        for(var job:jobs)
            walk(jobs,links,finish,job.id(),DAYS.between(BASE,job.start())+(job.id()==delayed?delay:0));
        return finish;
    }
    private void walk(List<Activity> jobs,List<Link> links,long[] finish,long current,long start) {
        var job=jobs.get((int)current);
        long end=start+DAYS.between(job.start(),job.end());
        finish[(int)current]=Math.max(end,finish[(int)current]);
        for(var edge:links) if(edge.predecessor()==current)
            walk(jobs,links,finish,edge.successor(),end+1+edge.lag());
    }
    private static long max(long[] values) { return Arrays.stream(values).max().orElseThrow(); }

    private void scenario(List<Activity> jobs,List<Link> links,String description) {
        String id="PLAN-%03d".formatted(cases.size()+1);
        var expectedEnds=enumerate(jobs,links,-1,0);
        var expectedSlack=new long[4];
        long last=max(expectedEnds);
        for(int j=0;j<4;j++) {
            long release=DAYS.between(BASE,jobs.get(j).start());
            long slack=0;
            while(max(enumerate(jobs,links,j,slack+1))==last) slack++;
            long wait=expectedEnds[j]-jobs.get(j).span()-release;
            expectedSlack[j]=slack-wait;
        }
        String expected=summary(last,expectedEnds,expectedSlack);
        String input=links.stream().map(e->"ABCD".charAt((int)e.predecessor())+"→"+
                "ABCD".charAt((int)e.successor())+" (+"+e.lag()+")").collect(Collectors.joining(", "));
        cases.add(DynamicTest.dynamicTest(id+" · "+description+" · "+input,()->{
            var result=schedule(jobs,links);
            long[] ends=new long[4],slack=new long[4];
            for(int j=0;j<4;j++) {
                var w=result.windows().get((long)j);
                ends[j]=DAYS.between(BASE,w.end());
                slack[j]=w.slack();
                assertEquals(jobs.get(j).span(),DAYS.between(w.start(),w.end()));
            }
            String actual=summary(DAYS.between(BASE,result.finish()),ends,slack);
            proof.add(Map.of("id",id,"ac","AC-L01","feature","Đường găng",
                "precondition",description,"steps","Tính lịch sớm và dự phòng từng việc. So với phép liệt kê mọi đường đi.",
                "input",input.isEmpty()?"Bốn việc độc lập":input,"expected",expected,"actual",actual,
                "result",expected.equals(actual)?"PASS":"FAIL"));
            assertEquals(expected,actual);
        }));
    }
    private String summary(long finish,long[] ends,long[] slack) {
        return BASE.plusDays(finish)+" · kết thúc J+"+Arrays.toString(ends)+" · dự phòng "+Arrays.toString(slack);
    }
    @TestFactory Stream<DynamicTest> dependencies() {
        for(int pattern=0;pattern<2;pattern++) {
            int[] start=pattern==0?new int[]{0,0,0,0}:new int[]{0,3,1,6};
            int[] span={2,1,4,3};
            List<Activity> jobs=new ArrayList<>();
            for(int i=0;i<4;i++)
                jobs.add(new Activity(i,BASE.plusDays(start[i]),BASE.plusDays(start[i]+span[i]-1)));
            for(int mask=0;mask<64;mask++) {
                var links=new ArrayList<Link>();
                for(int i=0;i<6;i++) if((mask&(1<<i))!=0)
                    links.add(new Link(EDGES[i][0],EDGES[i][1],pattern==0?0:1+i%3));
                String desc="J = 28/02/2028. A, B, C, D dài 2, 1, 4, 3 ngày. Khởi đầu J+"+Arrays.toString(start)+".";
                scenario(jobs,links,desc);
            }
        }
        return cases.stream();
    }
    @AfterAll void saveProof() throws Exception {
        assertEquals(128,proof.size());
        new ObjectMapper().writerWithDefaultPrettyPrinter()
            .writeValue(Path.of("target/acceptance-plans.json").toFile(),proof);
    }

    @Test void detectsCycleEvenWithOtherRoots() {
        var jobs=LongStream.rangeClosed(1,4).mapToObj(i->new Activity(i,BASE,BASE)).toList();
        assertThrows(PortfolioService.Rule.class,()->schedule(jobs,List.of(
            new Link(1,2,0),new Link(2,3,0),new Link(3,1,0))));
    }
    @Test void rejectsUnknownAndInvalidDependencies() {
        var jobs=List.of(new Activity(1,BASE,BASE),new Activity(2,BASE,BASE));
        for(var edge:List.of(new Link(1,3,0),new Link(2,1,-1),new Link(1,2,366)))
            assertThrows(IllegalArgumentException.class,()->schedule(jobs,List.of(edge)));
        assertNull(schedule(List.of(),List.of()).finish());
        assertEquals(BASE.plusDays(366),schedule(jobs,List.of(new Link(1,2,365))).finish());
    }
}
