package it.mdovideo.usage;

import java.text.Normalizer;
import java.time.*;
import java.util.Locale;
import java.util.regex.*;

final class Signals {
    enum Model {
        INSTANT("Instant"), THINKING("Thinking"), PRO("Pro"), AUTO("Auto"), UNKNOWN("Non identificato");
        final String label;
        Model(String label) { this.label = label; }
        boolean advanced() { return this == THINKING || this == PRO; }
    }

    static String normalized(CharSequence raw) {
        if (raw == null || raw.length() > 350) return "";
        return Normalizer.normalize(raw.toString(), Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
    static Model model(CharSequence raw) {
        String s = normalized(raw);
        if (s.length() > 100) return Model.UNKNOWN;
        if (!s.matches("(?i).*(gpt|chatgpt|instant|thinking|ragionamento|sol|\\bpro\\b|\\bauto\\b|automatico).*"))
            return Model.UNKNOWN;
        if (s.matches(".*\\binstant\\b.*")) return Model.INSTANT;
        if (s.matches(".*\\b(thinking|ragionamento)\\b.*")) return Model.THINKING;
        if (s.matches(".*\\bpro\\b.*")) return Model.PRO;
        if (s.matches(".*\\b(auto|automatico)\\b.*")) return Model.AUTO;
        return Model.UNKNOWN;
    }
    static boolean send(CharSequence raw, String id) {
        String s = normalized(raw), i = normalized(id);
        return s.matches("(send|send message|send prompt|submit prompt|submit message|send request|invia|invia messaggio|invia il messaggio|invia richiesta|invia la richiesta|invia prompt|invia domanda)([.!])?")
            || i.matches(".*(id/|:id/)(send_button|send_message_button|composer_send_button|send_prompt|send|send_message|composer_send)$");
    }
    static boolean stop(CharSequence raw, String id) {
        String s = normalized(raw), i = normalized(id);
        return s.matches("(stop generating|stop generation|stop response|stop responding|stop generating response|stop answer|cancel generation|interrompi|arresta|interrompi generazione|interrompi la generazione|interrompi risposta|interrompi la risposta|interrompi la risposta in corso|arresta generazione|stop)([.!])?")
            || i.matches(".*(id/|:id/)(stop_button|stop_generation_button|composer_stop_button|stop_generation|stop_response|composer_stop)$");
    }
    private static final Pattern LIMIT = Pattern.compile("^(?:you(?:'|’)?ve (?:reached|hit) (?:your|the)|you (?:have reached|reached|hit) (?:your|the)|your (?:usage |message |rate )?limit (?:has been reached|is reached)|(?:you are|you're) out of (?:messages|requests)|hai (?:raggiunto|esaurito) (?:il|i|la|le)|(?:il )?limite (?:di utilizzo |di messaggi )?(?:e stato )?raggiunto|(?:le )?richieste (?:sono )?esaurite).*(?:limit|limite|messag|request|richiest|utilizzo).*");
    static boolean limit(CharSequence raw) {
        String s = normalized(raw);
        return s.length() >= 15 && LIMIT.matcher(s).matches();
    }
    private static final Pattern RELATIVE = Pattern.compile("(?:resets? in|reset in|try again in|available again in|si ripristina tra|si resetta tra|riprova tra|disponibile tra|ripristino tra)\\s*(?:(\\d{1,3})\\s*(?:h|hours?|ore|ora)(?![a-z]))?(?:\\s*(?:and|e)?\\s*)?(?:(\\d{1,3})\\s*(?:m|minutes?|minuti|minuto|min)(?![a-z]))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOCK = Pattern.compile("(?:resets? at|reset at|try again at|available again at|si ripristina alle|si resetta alle|riprova alle|ripristino alle|disponibile alle)\\s*(\\d{1,2})[:.](\\d{2})(?:\\s*(am|pm))?", Pattern.CASE_INSENSITIVE);
    static boolean exhausted(CharSequence raw){
        String s=normalized(raw);
        return s.startsWith("hai esaurito la quota di utilizzo")||s.startsWith("you have exhausted your usage limit")||s.startsWith("you've reached your usage limit");
    }
    static boolean explicitResetLabel(CharSequence raw){
        String s=normalized(raw);return s.startsWith("ripristino:")||s.startsWith("reset:")||s.startsWith("resets:");
    }
    static long resetAt(CharSequence raw, long now, ZoneId zone) {
        String s = normalized(raw);
        // The native exhausted-quota dialog can supply an exact dated timestamp.
        if(exhausted(raw)||explicitResetLabel(raw)){
            long absolute=QuotaPanel.readReset(s,QuotaPanel.Period.WEEKLY,now,zone);
            if(absolute>0)return absolute;
        }
        Matcher rel = RELATIVE.matcher(s);
        if (rel.find() && (rel.group(1) != null || rel.group(2) != null)) {
            long minutes = (rel.group(1) == null ? 0 : Integer.parseInt(rel.group(1))*60L)
                    + (rel.group(2) == null ? 0 : Integer.parseInt(rel.group(2)));
            if (minutes > 0 && minutes <= 10080) return now + minutes*60_000L;
        }
        Matcher clock = CLOCK.matcher(s);
        if (clock.find()) {
            int h = Integer.parseInt(clock.group(1)), m = Integer.parseInt(clock.group(2));
            if (clock.group(3) != null) {
                if (h < 1 || h > 12) return 0;
                h = h%12 + ("pm".equals(clock.group(3)) ? 12 : 0);
            }
            if (h > 23 || m > 59) return 0;
            ZonedDateTime n = Instant.ofEpochMilli(now).atZone(zone);
            ZonedDateTime t = n.toLocalDate().atTime(h,m).atZone(zone);
            // Without a date only accept an explicit clock time later today.
            if (t.isAfter(n)) return t.toInstant().toEpochMilli();
        }
        return 0;
    }

    /** Correlate UI signals; an empty editor or a generic tap alone never counts. */
    static final class Detector {
        private static final long NEVER=-1_000_000L;
        private long lastTap=NEVER,lastSend=NEVER,lastCount=NEVER;
        private long candidateAt=NEVER,clearAt=NEVER,nonemptyAt=NEVER,idleAt=NEVER;
        private int inputSize=-1;
        private boolean wasStop;
        private boolean cycleCounted;
        private boolean acceptFallback(long t){
            if(cycleCounted || t-lastCount<1800)return false;
            lastCount=t;cycleCounted=true;return true;
        }
        boolean tap(long t) {
            if(t-lastTap<700 || (cycleCounted && t-lastCount<3000))return false;
            lastTap=t;lastCount=t;cycleCounted=true;return true;
        }
        boolean candidate(long t){
            // A geometry-only click must be paired with an editor clear, either order.
            candidateAt=t;
            if(t-clearAt<=2500)return acceptFallback(t);
            return false;
        }
        boolean input(int size,long t){
            if(size<0)return false;
            boolean cleared=inputSize>0 && size==0;
            if(size>0){
                if(inputSize<=0){cycleCounted=false;candidateAt=NEVER;clearAt=NEVER;}
                nonemptyAt=t;
            }
            inputSize=size;
            if(cleared){
                clearAt=t;
                if(t-candidateAt<=4500)return acceptFallback(t);
            }
            return false;
        }
        boolean scan(boolean send, boolean stop, long t) {
            boolean result=false;
            if(!stop){
                if(wasStop){cycleCounted=false;candidateAt=NEVER;clearAt=NEVER;}
                if(idleAt==NEVER)idleAt=t;
                if(send)lastSend=t;
            }else if(!wasStop){
                // Recognized stop after stable foreground idle, a send control, or
                // a recent cleared editor is a generation transition. Not on app entry.
                boolean evidence=t-lastSend<=6000 || t-clearAt<=4500 || (idleAt!=NEVER && t-idleAt>=900);
                if(evidence)result=acceptFallback(t);
                idleAt=NEVER;
            }
            wasStop=stop;
            return result;
        }
        boolean recentInput(long t){return inputSize>0||t-nonemptyAt<=4500||t-clearAt<=2500;}
        boolean hasInput(){return inputSize>0;}
        void resetWindow(){
            wasStop=false;lastSend=NEVER;candidateAt=NEVER;clearAt=NEVER;
            nonemptyAt=NEVER;idleAt=NEVER;inputSize=-1;cycleCounted=false;
        }
    }
}
