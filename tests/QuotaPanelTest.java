package it.mdovideo.usage;
import java.time.*;
import java.util.*;
public class QuotaPanelTest {
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    static QuotaPanel.Line l(String text,int y){return new QuotaPanel.Line(text,y);}
    public static void main(String[] args){
        long now=Instant.parse("2027-01-01T10:00:00Z").toEpochMilli();
        ZoneId zone=ZoneId.of("Europe/Rome");
        long today=Instant.parse("2027-01-01T19:01:00Z").toEpochMilli();
        long weekly=Instant.parse("2027-01-08T00:16:00Z").toEpochMilli();
        check(QuotaPanel.renewalClock(today,60_000L,now,zone).equals("↻ ≈20:01"),"today renewal clock");
        check(QuotaPanel.renewalClock(weekly,60_000L,now,zone).equals("↻ ≈8 gen 01:16"),"Italian month and weekly renewal clock");
        check(QuotaPanel.renewalClock(weekly,0,now,zone).equals("↻ 8 gen 01:16"),"exact renewal has no approximation");
        check(QuotaPanel.renewalClock(weekly,86400_000L,now,zone).equals("↻ ≈8 gen"),"day precision must not invent hour");
        check(QuotaPanel.renewalClock(now,0,now,zone).equals("—"),"expired reset not displayed");
        List<QuotaPanel.Line> it=Arrays.asList(l("Utilizzo",70),l("Limite di 5 ore",180),l("77% residuo",220),l("Si rinnova tra 2 ore e 10 minuti",260),l("Limite settimanale",410),l("35% utilizzato",450),l("Rinnovo il 4 gen alle 09:00",490));
        List<QuotaPanel.Reading> r=QuotaPanel.parse(it,false,0,800,now,zone);
        check(r.size()==2,"two quotas");
        check(r.get(0).period==QuotaPanel.Period.SHORT&&r.get(0).left==77&&r.get(0).reset==now+7800000,"Italian remaining and duration");
        check(r.get(1).period==QuotaPanel.Period.WEEKLY&&r.get(1).left==65&&r.get(1).reset==Instant.parse("2027-01-04T08:00:00Z").toEpochMilli(),"Italian weekly used and date");
        check(QuotaPanel.parse(it,true,0,800,now,zone).isEmpty(),"never parse composer screen");
        List<QuotaPanel.Line> en=Arrays.asList(l("Usage",70),l("5-hour limit",180),l("12% used",220),l("Resets at 1:30 PM",260),l("Weekly limit",410),l("90% left",450),l("Resets Jan 3 at 3:15 PM",490));
        r=QuotaPanel.parse(en,false,0,800,now,zone);
        check(r.size()==2&&r.get(0).left==88&&r.get(0).reset==now+9000000&&r.get(1).left==90&&r.get(1).reset==Instant.parse("2027-01-03T14:15:00Z").toEpochMilli(),"English periods and AM/PM");
        check(QuotaPanel.parse(en.subList(1,en.size()),false,0,800,now,zone).isEmpty(),"header mandatory");
        check(QuotaPanel.readPercent("weekly limit | 70%")==-1,"unlabeled percentage not guessed");
        check(QuotaPanel.readPercent("10% left, 90% used")==-1,"conflicting labels not guessed");
        check(QuotaPanel.readReset("ripristino tra 4 h e 11 min",QuotaPanel.Period.SHORT,now,zone)==now+251*60_000L,"real web short reset");
        check(QuotaPanel.readReset("ripristino tra 6 giorni e 15 h",QuotaPanel.Period.WEEKLY,now,zone)==now+159*3600_000L,"real web weekly reset");
        check(QuotaPanel.resetPrecision("ripristino tra 4 h e 11 min")==60_000L,"minutes precision");
        check(QuotaPanel.readReset("reset at 13:15",QuotaPanel.Period.WEEKLY,now,zone)==0,"weekly day required");
        check(QuotaPanel.readReset("resets in 9 hours",QuotaPanel.Period.SHORT,now,zone)==0,"outside horizon");
        List<QuotaPanel.Line> phone=Arrays.asList(l("Utilizzo e limiti",142),l("Limiti previsti dal piano",245),
            new QuotaPanel.Line("74% rimanente",510,319),new QuotaPanel.Line("Limite di utilizzo di 5 ore",210,321),
            l("Si reimposta Tra 4 h",388),new QuotaPanel.Line("96% rimanente",510,479),
            new QuotaPanel.Line("Limite di utilizzo settimanale",220,481),l("Si reimposta Tra 7 gg",547),
            l("Reimpostazioni dei limiti di utilizzo",771),l("Crediti residui",1090));
        r=QuotaPanel.parse(phone,false,0,1536,now,zone);
        check(r.size()==2&&r.get(0).left==74&&r.get(1).left==96,"real Italian visible labels");
        check(r.get(0).reset==now+4*3600_000L&&r.get(0).precision==3600_000L,"coarse hours");
        check(r.get(1).reset==now+7*86400_000L&&r.get(1).precision==86400_000L,"coarse days");
        List<QuotaPanel.Line> merged=Arrays.asList(l("Utilizzo e limiti",80),
            l("Limite di utilizzo di 5 ore, 74% rimanente, Si reimposta Tra 4 h",230),
            l("Limite di utilizzo settimanale, 96% rimanente, Si reimposta Tra 7 gg",440));
        r=QuotaPanel.parse(merged,false,0,1000,now,zone);
        check(r.size()==2&&r.get(0).left==74&&r.get(1).left==96,"merged accessibility descriptions");
        System.out.println("QuotaPanelTest: OK");
    }
}
