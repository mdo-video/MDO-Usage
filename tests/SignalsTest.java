package it.mdovideo.usage;
import java.time.*;
public class SignalsTest {
    private static void check(boolean value,String name){if(!value)throw new AssertionError(name);}
    public static void main(String[] args){
        check(Signals.send("Invia messaggio",null),"Italian send");
        check(Signals.send("Send message",null),"English send");
        check(!Signals.send("Send me this text",null),"avoid body text");
        check(Signals.stop("Interrompi la generazione",null),"stop");
        check(Signals.model("GPT-6.2 Sol Instant")==Signals.Model.INSTANT,"instant");
        check(Signals.model("GPT-6.2 Thinking")==Signals.Model.THINKING,"thinking");
        check(Signals.model("ChatGPT")==Signals.Model.UNKNOWN,"unknown");
        check(Signals.limit("Hai raggiunto il limite di utilizzo. Riprova tra 2 ore e 10 minuti."),"IT limit");
        check(Signals.limit("You've reached your usage limit. Try again in 30 minutes."),"EN limit");
        check(!Signals.limit("Perché hai raggiunto il limite?"),"not status");
        long now=Instant.parse("2026-12-31T12:00:00Z").toEpochMilli();
        check(Signals.resetAt("Riprova tra 2 ore e 10 minuti",now,ZoneId.of("Europe/Rome"))==now+7800000,"Italian relative");
        check(Signals.resetAt("Try again in 30 minutes",now,ZoneId.of("Europe/Rome"))==now+1800000,"English relative");
        check(Signals.resetAt("Resets at 14:30",now,ZoneId.of("Europe/Rome"))==now+5400000,"explicit clock");
        check(Signals.resetAt("Resets at 11:00",now,ZoneId.of("Europe/Rome"))==0,"ambiguous day");
        check(Signals.resetAt("Limite raggiunto",now,ZoneId.of("Europe/Rome"))==0,"unknown");
        Signals.Detector d=new Signals.Detector();
        check(!d.scan(true,false,1000),"send visible is not request");
        check(d.tap(2000),"tap");
        check(!d.tap(2200),"duplicate tap");
        check(!d.scan(false,true,2500),"tap/transition dedup");
        check(!d.scan(false,true,4500),"persistent stop");
        check(!d.scan(true,false,17000),"send next");
        check(d.scan(false,true,18000),"fallback transition");
        check(!d.scan(false,true,18100),"fallback once");
        d.resetWindow();
        check(!d.scan(false,true,40000),"opening existing generation");
        Signals.Detector c=new Signals.Detector();
        check(!c.input(5,1000),"typing is not sending");
        check(!c.candidate(1100),"unlabelled tap alone");
        check(c.input(0,1200),"unlabelled send and cleared editor");
        check(!c.scan(false,true,1600),"generation dedup after editor clear");
        c.scan(false,false,4000);
        check(!c.input(8,6000),"another draft");
        check(!c.input(0,6100),"deletion alone is not sending");
        check(c.candidate(6200),"click callback after editor cleared");
        check(!c.candidate(6300),"duplicate click");
        Signals.Detector z=new Signals.Detector();
        check(!z.scan(false,true,1000),"already generating on first scan");
        z.resetWindow();
        check(!z.scan(false,false,2000),"initial idle");
        check(!z.scan(false,false,2700),"stable idle");
        check(z.scan(false,true,3200),"start without labelled send");
        check(!z.scan(false,true,4000),"persistent stop no repeat");
        Signals.Detector m=new Signals.Detector();
        check(!m.input(3,1000),"draft");
        check(!m.input(0,2000),"keyboard deletion not counted");
        check(!m.scan(false,false,2100),"idle still not sending");
        System.out.println("SignalsTest: OK");
    }
}
