import com.fasterxml.uuid.Generators;
import java.util.*;
public class SameMillisecondCheck { public static void main(String[] a){
 var g=Generators.timeBasedEpochGenerator();
 UUID[] u=new UUID[2000]; for(int i=0;i<u.length;i++)u[i]=g.generate();
 Map<Long,List<UUID>> by=new LinkedHashMap<>();
 for(UUID x:u) by.computeIfAbsent(x.getMostSignificantBits()>>>16,k->new ArrayList<>()).add(x);
 int shown=0; for(var e:by.entrySet()) if(e.getValue().size()>2&&shown++<2){ for(int i=0;i<4&&i<e.getValue().size();i++)System.out.println(e.getValue().get(i)); System.out.println("--");}
 System.out.println("sorted="+Arrays.equals(u,Arrays.stream(u).sorted().toArray(UUID[]::new))); }}
