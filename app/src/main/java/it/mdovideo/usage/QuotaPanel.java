package it.mdovideo.usage;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;

/** Parse only allowlisted labels in the visible Usage settings screen.
 * No raw UI text is persisted. An ambiguous bare percentage is never assumed
 * to mean used or remaining. The account's quota is not inferred from sends. */
final class QuotaPanel {
    /** Local renewal date, with an explicit approximation marker for relative data. */
    static String operationalTime(long reset,long precision,long now,ZoneId zone){
        if(reset<=now)return "—";
        ZonedDateTime t=Instant.ofEpochMilli(reset).atZone(zone), n=Instant.ofEpochMilli(now).atZone(zone);
        String pattern=precision>=86400_000L?"d MMM":t.toLocalDate().equals(n.toLocalDate())?"HH:mm":"d MMM HH:mm";
        return (precision>0?"≈":"")+t.format(DateTimeFormatter.ofPattern(pattern,Locale.ITALIAN));
    }
    static String renewalClock(long reset,long precision,long now,ZoneId zone){
        String time=operationalTime(reset,precision,now,zone);
        return "—".equals(time)?time:"↻ "+time;
    }
    enum Period {
        SHORT("5 ore",5*3600_000L), WEEKLY("Settimanale",7*86400_000L);
        final String label; final long duration;
        Period(String label,long duration){this.label=label;this.duration=duration;}
    }
    static final class Line {
        final String text; final int x,y;
        Line(String text,int y){this(text,0,y);}
        Line(String text,int x,int y){this.text=Signals.normalized(text);this.x=x;this.y=y;}
    }
    static final class Reading {
        final Period period; final int left; final long reset,precision;
        Reading(Period period,int left,long reset,long precision){this.period=period;this.left=left;this.reset=reset;this.precision=precision;}
    }
    private static final Pattern PERCENT = Pattern.compile("(?<![\\d.])(?:100|[1-9]?[0-9])(?:[.,]\\d+)?\\s*%");
    private static final Pattern LEFT = Pattern.compile("\\b(?:left|remaining|available|rimanent[ei]|residu[oaie]|disponibil[ei]|rimast[oaie]|restant[ei])\\b");
    private static final Pattern USED = Pattern.compile("\\b(?:used|consumed|utilizzat[oaie]|consumat[oaie]|usat[oaie])\\b");
    private static final Pattern SHORT = Pattern.compile("^(?:(?:limite|quota|utilizzo|usage|limit|allowance)(?: (?:di utilizzo|di|a|su|nelle|ogni|in|of|for|over))* )?(?:5|five|cinque)[ -]?(?:h(?:ours?)?|ore)(?:[ -](?:usage limit|usage|limit|allowance|limit[ei]|di utilizzo|rimanenti|residuo|residua))?(?:$|[ ,:;·—–-])");
    private static final Pattern WEEK = Pattern.compile("^(?:(?:limite|quota|utilizzo|usage|limit|allowance)(?: di utilizzo)? )?(?:weekly|settimanale|7 giorni|7[ -]days?)(?:[ -](?:usage limit|usage|limit|allowance|limit[ei]|di utilizzo))?(?:$|[ ,:;·—–-])");
    private static final Pattern RESET_LABEL = Pattern.compile("\\b(?:reset(?:s|ting)?|reimpost[ao]|reimpostazione|renew(?:s|al)?|ripristin[oa]|rinnovo|rinnova|rinnovi|azzera|azzeramento|si sblocca|disponibile da)\\b");
    private static final Pattern CLOCK = Pattern.compile("(?<!\\d)(\\d{1,2})[:.](\\d{2})(?:\\s*([ap])\\.?m\\.?)?(?!\\d)");
    private static final Pattern RELATIVE = Pattern.compile("(\\d{1,3})\\s*(days?|d|giorn[oi]|gg|g|hours?|hrs?|h|or[ae]|minutes?|mins?|m|minuti|minuto)(?![a-z])");
    private static final Pattern DATE_FIRST = Pattern.compile("\\b(\\d{1,2})[ .]+([a-z]{3,10})\\.?(?:[, ]+(20\\d{2}))?\\b");
    private static final Pattern MONTH_FIRST = Pattern.compile("\\b([a-z]{3,10})[ .]+(\\d{1,2})(?:st|nd|rd|th)?(?:[, ]+(20\\d{2}))?\\b");
    private static final Pattern NUM_DATE = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(20\\d{2}))?\\b");
    static boolean header(String s){
        return s.equals("utilizzo e limiti")||s.equals("usage and limits")||s.equals("usage & limits")||s.equals("usage")||s.equals("utilizzo")||s.equals("usage limits")||s.equals("limiti di utilizzo")||s.equals("utilizzo del piano")||s.equals("plan usage")||s.equals("quota di utilizzo")||s.equals("usage allowance");
    }
    private static Period period(String s){
        if(SHORT.matcher(s).find())return Period.SHORT;
        if(WEEK.matcher(s).find())return Period.WEEKLY;
        return null;
    }
    static boolean candidate(String s){
        return !s.isEmpty()&&s.length()<=250&&(header(s)||period(s)!=null||PERCENT.matcher(s).find()
            ||LEFT.matcher(s).find()||USED.matcher(s).find()||RESET_LABEL.matcher(s).find()
            ||CLOCK.matcher(s).find()||RELATIVE.matcher(s).find()||s.equals("oggi")||s.equals("domani")||s.equals("today")||s.equals("tomorrow"));
    }
    static List<Reading> parse(List<Line> lines,boolean composer,int top,int height,long now,ZoneId zone){
        List<Reading> out=new ArrayList<>();
        if(composer||height<=0)return out;
        ArrayList<Line> sorted=new ArrayList<>(lines);
        sorted.sort(Comparator.comparingInt((Line l)->l.y).thenComparingInt(l->l.x));
        int titleY=-1;
        for(Line l:sorted){
            if(header(l.text)&&l.y>=top&&l.y<=top+height*.30f){titleY=l.y;break;}
        }
        if(titleY<0)return out;
        // The labels and percent are side by side in the native Italian page.
        // Match by vertical row, allowing differing accessibility bounds.
        int tolerance=Math.max(8,height/45);
        ArrayList<Line> anchors=new ArrayList<>();
        for(Line l:sorted){
            Period p=period(l.text);
            if(l.y<=titleY||p==null)continue;
            boolean duplicate=false;
            for(Line a:anchors)if(period(a.text)==p&&Math.abs(a.y-l.y)<=tolerance){duplicate=true;break;}
            if(!duplicate)anchors.add(l);
        }
        for(int i=0;i<anchors.size();i++){
            Line anchor=anchors.get(i);Period p=period(anchor.text);
            int start=anchor.y-tolerance;
            int end=i+1<anchors.size()?anchors.get(i+1).y-tolerance:anchor.y+(int)(height*.34f);
            StringBuilder sb=new StringBuilder();Set<String> unique=new HashSet<>();
            for(Line l:sorted){
                if(l.y<start||l.y>=end||l.y<=titleY)continue;
                if(l.text.startsWith("reimpostazioni dei limiti")||l.text.equals("crediti")||l.text.equals("credits"))break;
                if(unique.add(l.text)&&sb.length()<650)sb.append(l.text).append(" | ");
            }
            String part=sb.toString();
            int left=readPercent(part);
            long reset=readReset(part,p,now,zone);
            if(left>=0||reset>0)out.add(new Reading(p,left,reset,reset>0?resetPrecision(part):0));
        }
        return out;
    }
    // A coarse native label such as "Tra 4 h" or "Tra 7 gg" is not
    // an exact reset timestamp; keep its actual displayed granularity.
    static long resetPrecision(String part){
        Matcher reset=RESET_LABEL.matcher(part);
        if(!reset.find())return 0;
        String s=part.substring(reset.start()).replace(" | "," ");
        if(CLOCK.matcher(s).find())return 0;
        long precision=Long.MAX_VALUE;
        Matcher rel=RELATIVE.matcher(s);
        while(rel.find()){
            String u=rel.group(2);
            long step=u.startsWith("d")||u.startsWith("g")?86400_000L:u.startsWith("h")||u.startsWith("or")?3600_000L:60_000L;
            precision=Math.min(precision,step);
        }
        return precision==Long.MAX_VALUE?0:precision;
    }
    static int readPercent(String part){
        // Identify an unambiguous single numerical percentage and its direction.
        Matcher m=PERCENT.matcher(part);
        if(!m.find())return -1;
        String token=m.group();
        int at=m.start(),end=m.end();
        while(m.find())if(!m.group().replace(" ","").equals(token.replace(" ","")))return -1;
        String nearby=part.substring(Math.max(0,at-45),Math.min(part.length(),end+45));
        boolean left=LEFT.matcher(nearby).find(),used=USED.matcher(nearby).find();
        if(left==used)return -1;
        try{
            double value=Double.parseDouble(token.replace("%","").trim().replace(',','.'));
            if(value<0||value>100)return -1;
            int rounded=(int)Math.round(value);
            return left?rounded:100-rounded;
        }catch(NumberFormatException e){return -1;}
    }
    private static Integer month(String m){
        String[] names={"gen january jan gennaio","feb february febbraio","mar march marzo","apr april aprile","may mag maggio","jun june giu giugno","jul july lug luglio","aug august ago agosto","sep sept september set sett settembre","oct october ott ottobre","nov november novembre","dec december dic dicembre"};
        for(int i=0;i<names.length;i++)if(Arrays.asList(names[i].split(" ")).contains(m))return i+1;
        return null;
    }
    static long readReset(String part,Period period,long now,ZoneId zone){
        Matcher reset=RESET_LABEL.matcher(part);
        if(!reset.find())return 0;
        String s=part.substring(reset.start()).replace(" | "," ");
        ZonedDateTime n=Instant.ofEpochMilli(now).atZone(zone);
        long max=period.duration+60_000L;
        Matcher clock=CLOCK.matcher(s);
        if(clock.find()){
            int h=Integer.parseInt(clock.group(1)),min=Integer.parseInt(clock.group(2));
            if(clock.group(3)!=null){
                if(h<1||h>12)return 0;
                h=h%12+("p".equals(clock.group(3))?12:0);
            }
            if(h>23||min>59)return 0;
            try{
                LocalDate date=n.toLocalDate();
                boolean explicit=false;
                if(s.matches(".*\\b(tomorrow|domani)\\b.*")){date=date.plusDays(1);explicit=true;}
                else if(s.matches(".*\\b(today|oggi)\\b.*"))explicit=true;
                Matcher d=DATE_FIRST.matcher(s);
                while(d.find()){
                    Integer mo=month(d.group(2));if(mo==null)continue;
                    int year=d.group(3)==null?n.getYear():Integer.parseInt(d.group(3));
                    date=LocalDate.of(year,mo,Integer.parseInt(d.group(1)));
                    if(d.group(3)==null&&date.isBefore(n.toLocalDate()))date=date.plusYears(1);
                    explicit=true;break;
                }
                if(!explicit){
                    d=MONTH_FIRST.matcher(s);
                    while(d.find()){
                        Integer mo=month(d.group(1));if(mo==null)continue;
                        int year=d.group(3)==null?n.getYear():Integer.parseInt(d.group(3));
                        date=LocalDate.of(year,mo,Integer.parseInt(d.group(2)));
                        if(d.group(3)==null&&date.isBefore(n.toLocalDate()))date=date.plusYears(1);
                        explicit=true;break;
                    }
                }
                if(!explicit){
                    // Numeric dates are accepted only in the Italian locale-style reset text.
                    d=NUM_DATE.matcher(s);
                    if(d.find()&&(s.contains("rinn")||s.contains("ripristin")||s.contains("azzera"))){
                        date=LocalDate.of(d.group(3)==null?n.getYear():Integer.parseInt(d.group(3)),Integer.parseInt(d.group(2)),Integer.parseInt(d.group(1)));
                        if(d.group(3)==null&&date.isBefore(n.toLocalDate()))date=date.plusYears(1);
                        explicit=true;
                    }
                }
                long t=date.atTime(h,min).atZone(zone).toInstant().toEpochMilli();
                if(!explicit&&t<=now&&period==Period.SHORT)t=date.plusDays(1).atTime(h,min).atZone(zone).toInstant().toEpochMilli();
                if(!explicit&&period==Period.WEEKLY)return 0;
                return t>now&&t-now<=max?t:0;
            }catch(DateTimeException e){return 0;}
        }
        // A duration after a reset label is usable only with explicit relative wording.
        if(!s.matches(".*\\b(in|tra|fra|after)\\b.*"))return 0;
        long ms=0;Matcher rel=RELATIVE.matcher(s);
        while(rel.find()){
            long v=Long.parseLong(rel.group(1));String unit=rel.group(2);
            long step=unit.startsWith("d")||unit.startsWith("g")?86400_000L:unit.startsWith("h")||unit.startsWith("or")?3600_000L:60_000L;
            ms+=v*step;
        }
        return ms>0&&ms<=max?now+ms:0;
    }
}
