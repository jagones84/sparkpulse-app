# SparkPulse (Android)

Monitor e client di inferenza per una **NVIDIA DGX Spark** sulla tua rete
(Tailscale o LAN). App Android nativa (Kotlin/Compose), parla con il server
compagno **sparkpulse-server** che gira sulla DGX.

## Tab

- **PULSE** — telemetria in tempo reale: GPU (utilizzo, temperatura,
  potenza), memoria unificata/RAM, modello caricato, grafici ultimi 5 minuti,
  top processi. Elenco modelli locali con stato e **switch modello**
  (con conferma) via `GET /api/models` + `POST /api/commands`.
- **CHAT** — inferenza sui modelli locali: scegli un modello tra quelli del
  router (llama-swap, peer Basalt inclusi) e scrivigli; il server fa da proxy
  (`POST /api/chat`) e il modello viene caricato su richiesta.

## Configurazione

Nessun dato personale è compilato nell'app: niente IP hardcoded, niente
token. Alla prima apertura inserisci nella tab PULSE l'host del server
(es. l'IP Tailscale della DGX) e premi **SALVA HOST**: viene salvato solo
sul dispositivo (SharedPreferences) e riusato a ogni avvio.

Contratto col server: `http://<host>:8787` — vedi il README di
`sparkpulse-server` per endpoint e schema.

## Build

```bash
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Storia (sintesi)

v1.7.0 — rimossi i pannelli FORGE e COMMAND (dipendevano da un harness
personale, SparkForge/longrun, e da un token compilato nell'APK): l'app è
ora generica, dipende solo da sparkpulse-server. Aggiunta la tab CHAT per
l'inferenza locale. In precedenza: pannello FILES, settings e telemetria
storica (v1.5–1.6).
