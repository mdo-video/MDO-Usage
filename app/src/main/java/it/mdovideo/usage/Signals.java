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
        return s.matches("(send|send message|send prompt|submit prompt|invia|invia messaggio|invia il messaggio|invia richiesta)([.!])?")
            || i.matches(".*(id/|:id/)(send_button|send_message_button|composer_send_button|send_prompt)$");
    }
    static boolean stop(CharSequence raw, String id) {
        String s = normalized(raw), i = normalized(id);
        return s.matches("(stop generating|stop generation|stop response|stop responding|interrompi generazione|interrompi la generazione|interrompi risposta|interrompi la risposta|arresta generazione|stop)([.!])?")
            || i.matches(".*(id/|:id/)(stop_button|stop_generation_button|composer_stop_button)$");
    }
    private static final Pattern LIMIT = Pattern.compile("^(?:you(?:'|’)?ve (?:reached|hit) (?:your|the)|you (?:have reached|reached|hit) (?:your|the)|your (?:usage |message |rate )?limit (?:has been reached|is reached)|(?:you are|you're) out of (?:messages|requests)|hai (?:raggiunto|esaurito) (?:il|i|la|le)|(?:il )?limite (?:di utilizzo |di messaggi )?(?:e stato )?raggiunto|(?:le )?richieste (?:sono )?esaurite).*(?:limit|limite|messag|request|richiest|utilizzo).*");
    static boolean limit(CharSequence raw) {
        String s = normalized(raw);
        return s.length() >= 15 && LIMIT.matcher(s).matches();
    }
    private static final Pattern RELATIVE = Pattern.compile("(?:resets? in|reset in|try again in|available again in|si ripristina tra|si resetta tra|riprova tra|disponibile tra|ripristino tra)\\s*(?:(\\d{1,3})\\s*(?:h|hours?|ore|ora)(?![a-z]))?(?:\\s*(?:and|e)?\\s*)?(?:(\\d{1,3})\\s*(?:m|minutes?|minuti|minuto|min)(?![a-z]))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOCK = Pattern.compile("(?:resets? at|reset at|try again at|available again at|si ripristina alle|si resetta alle|riprova alle|ripristino alle|disponibile alle)\\s*(\\d{1,2})[:.](\\d{2})(?:\\s*(am|pm))?", Pattern.CASE_INSENSITIVE);
    static long resetAt(CharSequence raw, long now, ZoneId zone) {
        String s = normalized(raw);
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

    /** Counts explicit send taps and a conservative send -> stop transition once. */
    static final class Detector {
        private long lastTap = -100_000, lastSend = -100_000, lastCount = -100_000;
        private boolean wasStop;
        boolean tap(long t) {
            if (t-lastTap < 700 || (wasStop && t-lastCount < 2000)) return false;
            lastTap=t; lastCount=t; return true;
        }
        boolean scan(boolean send, boolean stop, long t) {
            boolean result = stop && !wasStop && t-lastSend <= 6000 && t-lastCount > 12000;
            if (send && !stop) lastSend=t;
            if (result) lastCount=t;
            wasStop=stop;
            return result;
        }
        void resetWindow() { wasStop=false; lastSend=-100_000; }
    }
}
