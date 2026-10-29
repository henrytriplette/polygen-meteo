# Meteo Udine — progetto Android

App Android nativa (Kotlin) con widget ridimensionabile per schermata Home. Design scuro/turchese ispirato agli esempi allegati.

## Funzioni incluse

- Località iniziale **Udine**; città e coordinate modificabili, con ricerca delle coordinate per nome.
- Previsioni orarie (temperatura, icona, probabilità di pioggia e vento) e giornaliere (min/max, icona e vento).
- Temperatura percepita, pioggia, nuvole, umidità, pressione, direzione/velocità del vento, AQI europeo con pallino colorato, onde, neve al suolo, quota neve modellistica ed elevazione.
- Freccia del vento rivolta verso la direzione in cui soffia: vento proveniente da nord → freccia verso sud.
- Cache locale dell'ultima risposta valida. Il widget e l'app continuano a mostrare quei dati offline, con orario dell'ultimo aggiornamento.
- Aggiornamento manuale dal tasto ↻ e aggiornamento automatico pianificato con WorkManager (una volta all'ora di default; Android può differirlo per risparmio energetico).
- Widget ridimensionabile verticalmente e orizzontalmente, con modalità compatta in un'altezza e modalità più completa aumentando lo spazio. Sono presenti i pulsanti aggiorna e impostazioni.
- Impostazioni: dati visibili tramite spunte, località, punto marino, tema, icone emoji/minimaliste, unità °C/°F, m/s/km/h, hPa/mmHg e dimensione dei caratteri.

## Servizi dati

L'app usa Open-Meteo senza una chiave API personale: Forecast API, Air Quality API, Marine API e Geocoding API. Le onde sono stimate per il punto marino impostato (default: costa di Grado); se si cambia città lontano dall'Adriatico, conviene cambiare anche latitudine/longitudine del punto marino nelle impostazioni. Le previsioni marine sono modellistiche e la precisione vicino alla costa è limitata; non usare il dato per navigazione. L'altezza neve e la quota neve sono stime modellistiche, non misure locali garantite.

Open-Meteo richiede attribuzione e usa licenza CC BY 4.0; l'accesso gratuito è destinato a usi non commerciali. Riferimenti: https://open-meteo.com/en/docs ; https://open-meteo.com/en/docs/air-quality-api ; https://open-meteo.com/en/docs/marine-weather-api ; licenza: https://creativecommons.org/licenses/by/4.0/ .

## Come ottenere l'APK

**In questa sessione non è stato possibile generare un APK installabile**: l'ambiente di lavoro non contiene Android SDK/Build Tools né Gradle e la rete del container non consente di scaricarli. Per evitare di consegnare un file APK fittizio o non installabile, il pacchetto fornito contiene il progetto sorgente Android completo.

Per creare l'APK con Android Studio:

1. Installa Android Studio e un JDK 17 o successivo, poi apri la cartella `MeteoUdine` come progetto.
2. Consenti a Gradle di sincronizzare/scaricare il plugin Android e le dipendenze. Installa Android SDK Platform 35 e Android Build-Tools suggeriti dall'IDE.
3. Seleziona **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. L'APK debug sarà in `app/build/outputs/apk/debug/app-debug.apk`. Copialo sul telefono Android e aprilo per installarlo; se richiesto, autorizza l'installazione dalla sorgente usata.

In alternativa, da un ambiente configurato con Gradle e Android SDK: esegui `gradle assembleDebug` nella cartella principale del progetto. Il progetto include anche `.github/workflows/android-apk.yml`: dopo averlo caricato in un repository GitHub, avvia il workflow **Build Android APK** nella scheda Actions e scarica l’artefatto `MeteoUdine-debug-apk`.

## Note sul widget

Aggiungi “Meteo Udine” dalla schermata dei widget Android. I lanciatori gestiscono in modo diverso le altezze delle celle: per una riga abilita “Forza widget compatto” nelle impostazioni, oppure ridimensiona il widget direttamente dalla Home. La modalità più alta mostra più dettagli; alcune informazioni vengono ridotte automaticamente per adattarsi alle dimensioni disponibili.
