# MDO Usage
Monitor Android locale dell'utilizzo di ChatGPT, con overlay compatto MDO Fluid. Non è un client di chat, non accede all'account OpenAI né invia richieste.

## Attivazione
1. Installa MDO Usage.
2. Apri **MDO Usage → Attiva monitoraggio** e abilita l'accessibilità nelle impostazioni Android. Su alcuni telefoni Android può richiedere prima di consentire le impostazioni con restrizioni nella schermata informazioni dell'app; scegliere consapevolmente, solo per MDO Usage.
3. Torna in ChatGPT. Il popup mostra le quote rimanenti. Si aggancia al centro dello spazio fra i controlli in alto quando rilevabili; trascinalo lontano dal magnete per posizionarlo dove preferisci e riavvicinalo per riagganciarlo; toccalo per aprire il pannello al centro. Un nuovo tocco sull’intestazione o Riduci ripristina la posizione del popup compatto, conservata anche dopo la riapertura di ChatGPT. Si nasconde quando si apre il menu laterale, le impostazioni o si esce dalla chat; torna nella posizione salvata al rientro, mentre le letture delle quote continuano. Il servizio non esegue azioni per conto dell'utente.
4. Nelle impostazioni dell'app puoi disattivare monitoraggio, popup e avvisi. Puoi correggere un invio mancato o erroneo e cancellare lo storico.

## Precisione e privacy
- Riconoscimento dei controlli accessibili di invio/stop, della transizione di generazione e della correlazione fra tocco vicino al campo di scrittura e svuotamento; del campo viene usata esclusivamente la lunghezza, senza salvare il testo. Il modello è ricavato quando visibile nei controlli superiori. Un tap o transizione può non corrispondere a una richiesta effettivamente elaborata; Android può non esporre alcuni controlli. I modelli non riconoscibili sono classificati come incerti.
- I possibili avvisi di limite sono segnali testuali euristici, non dati ufficiali. Un ripristino viene mostrato solo quando viene riconosciuto un orario futuro esplicito o una durata relativa. I conteggi osservati non costituiscono una quota.
- Tempo in primo piano e invii osservati esclusivamente sul dispositivo. Utilizzo web, computer, altri dispositivi e costi variabili delle richieste non sono rilevabili.
- Permessi Internet e stato rete per la sincronizzazione web facoltativa; nessuna acquisizione dello schermo, nessuna registrazione dei messaggi o delle credenziali. Il servizio può ispezionare i controlli accessibili e possibili avvisi soltanto di ChatGPT; non salva stringhe ricevute, conserva esclusivamente categorie, orari e conteggi nel database privato Android. Backup Android disabilitato.
- Diagnostica locale copiabile con soli contatori e tipi di segnali (nessun testo, schermata o credenziale).
- Notifiche facoltative dei possibili limiti. Nessuna quota inventata né blocco delle richieste.
- Aprendo ChatGPT → Impostazioni → Utilizzo e limiti, se i controlli accessibili lo permettono, MDO Usage legge i valori percentuali rimanenti e i tempi di rinnovo dei limiti da cinque ore e settimanale. Mostra l'ultimo valore letto, non un contatore in tempo reale. Le durate arrotondate come "Tra 4 h" e "Tra 7 gg" sono stime di rinnovo, non timestamp esatti. Non vengono estrapolate percentuali dai messaggi né impostato automaticamente il 100% dopo il rinnovo. I dati restano sul dispositivo.

## Build
Android 8+ (API 26), JDK 17, Android SDK 35, Gradle 8.13. Compila solo il modulo app: `gradle :app:assembleRelease`.
`fixture` è un'app di test sintetica da installare esclusivamente nell'emulatore CI; non distribuire l'APK fixture e non distribuire questo strumento di test.

Test unitari: `javac -d /tmp/usage-test app/src/main/java/it/mdovideo/usage/Signals.java tests/SignalsTest.java && java -cp /tmp/usage-test it.mdovideo.usage.SignalsTest`.
Lo smoke test CI verifica installazione e monitoraggio su controlli sintetici (non dimostra la compatibilità con ogni release reale di ChatGPT). È necessario un test reale sul telefono.

## Firma
Prima pubblicazione: chiave dedicata e backup PKCS12 cifrato, password protetta con la chiave pubblica di recupero MDO già presente nell'ecosistema. Nessuna chiave privata in repository.
Aggiornamenti: firma centrale nello Store MDO tramite recupero isolato della chiave dedicata, verifica firma precedente, nessun cambio di chiave. Nessuna credenziale aggiuntiva viene copiata in questo repository. Il workflow non rilascia APK con una nuova firma se esiste già una release.

### Diagnostica del servizio
La schermata Utilizzo distingue il permesso Android concesso dal servizio effettivamente collegato e responsivo. In caso di servizio non attivo, Riattiva servizio apre le impostazioni di Accessibilità; Android richiede che sia l’utente a disattivare e riattivare il servizio. La diagnostica include cicli di controllo, stato del popup ed errori tecnici senza contenuti.

### Interfaccia quota-first
La scheda Quota e il popup mostrano prima le percentuali rimanenti da 5 ore e settimanale, le barre di disponibilità e il rinnovo. La scheda Attività contiene invece i soli invii osservati su questo dispositivo. Il popup non sostituisce percentuali sconosciute con invii. Collega account apre una WebView separata con la pagina ufficiale ChatGPT. Solo dopo lettura di entrambe le quote e conferma esplicita, MDO tenta una lettura invisibile ogni 10 secondi durante una risposta rilevata, e circa 3 secondi dopo la fine della risposta a un invio potenzialmente a consumo (12 secondi di attesa se il controllo Stop non è osservabile), raggruppando gli invii ravvicinati e rispettando almeno 10 secondi fra le richieste automatiche dopo la risposta. Il popup a due righe mostra l’orario di ritorno operativo locale (≈ se la fonte indica un intervallo relativo), e aggiorna direttamente le percentuali rimanenti senza mostrare cali separati. Sono mantenute le letture periodiche ogni cinque minuti mentre il servizio è attivo (job Android ogni 15 minuti, soggetto a rinvii) per le attività su altri dispositivi e Codex. Gli invii non vengono mai convertiti in percentuali stimate. Nessun clic o navigazione automatica nell’app ChatGPT. La WebView conserva la propria sessione privata; non sono letti token, cookie o password, né vengono usati endpoint privati. Se il sito non supporta l’accesso WebView o cambia struttura, segnala l’errore senza inventare dati. Disconnessione cancella la sessione WebView. Quota sotto il 20%/10% e rinnovo vicino possono generare notifiche, se permesse; tempi approssimativi dove la fonte è approssimata. I valori sono istantanee: dopo 15 minuti o dopo un nuovo invio potenzialmente a consumo vengono evidenziati come da aggiornare (senza cambiare arbitrariamente i numeri).

### Leggibilità popup
Il popup compatto mostra due righe a larghezza adattiva con testo allineato alla stessa linea di base, quote e orari di rinnovo; i margini interni e gli angoli ridotti tengono i caratteri lontani dal bordo. Sfondo opaco, contrasto più elevato e caratteri ingranditi anche nella vista estesa; il pannello espanso è scorrevole nelle configurazioni con poco spazio.

Il magnete viene calcolato una sola volta per configurazione fisica dello schermo e conservato come punto fisso. Il popup compatto ha due righe a dimensione costante: né scorrimento, tastiera, orari e percentuali variabili, né lo stato della sincronizzazione ne modificano la posizione. Gli avvisi dettagliati sono accessibili nel pannello esteso e nelle notifiche; il colore degli orari segnala la necessità di attenzione. La posizione cambia soltanto su trascinamento volontario, ripristino o cambio fisico dello schermo.

Prima di mostrare il popup, la posizione effettiva sullo schermo viene calibrata rispetto al centro della barra. Eventuali margini di sistema applicati dalla ROM vengono compensati solo durante il layout invisibile iniziale, senza spostare il popup mentre è visibile.

Le notifiche a comparsa e le finestre di sistema sovrapposte hanno precedenza: il popup viene temporaneamente reso invisibile e non intercetta tocchi, quindi riappare nel punto salvato senza interrompere la sincronizzazione. Il controllo usa esclusivamente la geometria delle finestre di sistema, non il testo o il contenuto delle notifiche; non richiede accesso alle notifiche.
