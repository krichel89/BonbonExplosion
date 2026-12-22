# Bonbon Explosion

Match-3-Spiel für Android (Kotlin, ohne Fremdbibliotheken). Bonbons tauschen, drei oder mehr gleiche in einer Reihe sammeln, Spezial-Bonbons bauen.

## Spielregeln

| Treffer | Entsteht |
|---|---|
| 3 in einer Reihe | verschwinden |
| 4 in einer Reihe | **Streifen-Bonbon** (räumt Reihe bzw. Spalte ab; Streifen zeigt die Richtung) |
| 2×2-Block gleicher Farbe | **Fisch-Bonbon** (räumt die 4 Nachbarfelder und 3 weitere zufällige Bonbons) |
| L- oder T-Form | **Bonbon-Bombe** (goldener Funkelstern, sprengt ein 5×5-Feld ohne Ecken) |
| 5 in einer Reihe | **Torte** (getauscht mit einem Bonbon: räumt alle dieser Farbe ab) |

Kombinationen durch Tauschen zweier Spezial-Bonbons:

- Streifen + Streifen: Kreuz über das ganze Feld
- Streifen + Bombe: dreifach breites Kreuz
- Bombe + Bombe: 7×7-Explosion
- Torte + Streifen/Bombe: alle Bonbons der Farbe werden zu Streifen/Bomben und lösen aus
- Torte + Torte: das ganze Feld

## Level

Das Level ist **sofort geschafft, sobald das Ziel erreicht ist** (Rest-Züge zählen für die Sterne: 1 Stern = geschafft, 2 Sterne = mindestens 15 % der Züge übrig, 3 Sterne = mindestens 40 % übrig).

- **Punkte-Level** (Level 1 und jedes 4.): Zielpunkte erreichen. Kaskaden (Nachrutscher) zählen mehrfach.
- **Eis-Level** (alle anderen): Das Feld ist vereist. Jedes Bonbon, das über einem Eisfeld verschwindet, trägt eine Eisschicht ab. Ab Level 7 gibt es Eis mit 2, ab Level 13 mit 3 Schichten.
- **Käfig-Bonbons** (ab Level 5): Sie lassen sich nicht tauschen. Ein Treffer (oder eine Explosion) öffnet den Käfig, das Bonbon bleibt liegen.

Gibt es keinen Zug mehr, wird neu gemischt (Käfig-Bonbons bleiben stehen). Nach 6 Sekunden Leerlauf zeigt ein Tipp einen möglichen Zug.

**Balance:** Zugzahlen und Eis-Mengen sind mit einem Greedy-Bot kalibriert (`LevelConfig` in `Game.kt`): Der Bot schafft die Level mit den eingestellten Zügen zu 83–100 %. Ein Mensch spielt meist schlechter als der Bot, die Level sind also fordernd, aber fair. Eis liegt nie am äußersten Rand, weil es dort kaum zu räumen ist.

Jede Farbe hat eine eigene Form (Herz, Kugel, Stern, Würfel, Tropfen, Wickelbonbon), damit man sie auch ohne Farbsehen unterscheiden kann.

## Bauen

Jeder Push auf `main` baut per GitHub Actions eine APK (Artefakt `BonbonExplosion-1.0.<Nr>`). Die Version zählt automatisch (`versionCode` = Build-Nummer) und steht im Hauptmenü unten.

Die APK ist mit dem festen Debug-Schlüssel `app/debug.keystore` signiert, damit jede neue Version einfach über die alte installiert werden kann. Der Schlüssel ist öffentlich und nur für private Testversionen gedacht.

Lokal: Ordner in Android Studio öffnen (benötigt Gradle ≥ 8.9) oder `gradle assembleDebug`. Wer einen Wrapper möchte: einmal `gradle wrapper --gradle-version 8.10.2`.

## Aufbau

- `Board.kt`, `Game.kt`: reine Spiellogik ohne Android-Abhängigkeit (Tests in `app/src/test`)
- `Sprites.kt`: Bonbon-, Torten- und Glow-Grafiken, einmalig vorgerendert
- `GameView.kt`: Zeichnen, Animationen, Eingabe, Menü und Overlays in einer View
- `MainActivity.kt`: Vollbild, Pause beim Verlassen, Zurück-Taste

Balance anpassen: `LevelConfig` in `Game.kt` (Zugtabelle `MOVES`, Eisgröße `iceBudget`, Käfige, Punkteziel).

## Finale
Ist das Ziel erreicht, fallen Joker (Streifen, Bomben, Fische) herein und lösen nacheinander aus; danach platzt der Rest Reihe für Reihe (+40 je Bonbon), übrige Züge geben +150 je Zug, und die Punkte zählen hoch.

## Abwechslung
Jedes Level hat ein Thema aus Bausteinen: **S** Punkte-Ziel, **I** Eis, **C** Käfig-Bonbons, **B** Blöcke. Die ersten 12 Level sind fest eingeteilt, danach wiederholt sich ein 10er-Rhythmus.
- **Blöcke** (grau, starke mit Goldrahmen = 2 Treffer): fallen mit, sind nicht tauschbar; sie gehen kaputt, wenn daneben Bonbons geräumt werden, oder durch Spezial-Bonbons.
- **Spielfeld-Formen**: Pyramide, Burg, Tal, abgerundete Ecken, zwei Türme (ab Level 4); die Spalten sind unterschiedlich hoch.
- Züge je Level sind per Greedy-Bot kalibriert (Bot schafft 80–100 %).

## Joker
Unter dem Feld: **Mischen** (2×), **Hammer** (2×, zerschlägt ein Feld) und **Bumm** (1×, 3×3-Explosion). Joker kosten keinen Zug und gelten pro Level. Hammer und Bumm: Knopf antippen, dann das Ziel-Bonbon.

## Freies Spiel

Im Menü unter „Spielen“: **endlos**, ohne Zugbegrenzung, ohne Ziel und ohne Finale, auf einem größeren Feld (9×10). Es zählt nur der Rekord (wird im Menü angezeigt). Bleibt man stecken, mischt das Spiel selbst neu; zusätzlich ist „Mischen“ unbegrenzt verfügbar, und im Pausemenü gibt es „Neustart“. Hammer und Bumm bleiben begrenzt.

## Größere Felder und Feuerwerk

- Jedes 5. Level (5, 10, 15 …) hat ein größeres Feld (9×10), etwas mehr Züge und ein paar Hindernisse mehr.
- Statt Lob-Texten („Lecker!“, „Süß!“ …) gibt es ein Feuerwerk: ganz klein bei Streifen-Bonbon, größer bei Bombe/Fisch/Torte und bei längeren Ketten (bis zu drei Ringe mit mehr Funken).

## Juwelen-Look

Im Menü oben rechts lässt sich zwischen „Bonbons“ und „Juwelen“ umschalten (wird gespeichert). Jede Farbe hat einen eigenen Schliff, die Torte wird zum bunten Diamanten. Die Spielregeln bleiben gleich.

Zugvorschläge gibt es nicht. Nur die Torte bzw. der bunte Diamant funkelt; die Bombe hat einen ruhigen Schein.

## Eis (neu)

- Höchstens **2 Schichten**, durchsichtiger gezeichnet.
- Bonbons unter Eis sind **festgefroren**: nicht tauschbar, sie fallen nicht und werden nicht gemischt. Jede Reihe oder Explosion, die sie erfasst, trägt eine Schicht ab; mit der letzten Schicht wird auch das Bonbon geräumt.
- Ein Level hat entweder Eis **oder** Käfige. Die Züge je Level wurden neu mit dem Bot kalibriert.

## Feldgröße

Alle Level haben **9×9** Felder, jedes 5. Level **9×10**. Züge neu kalibriert.

## Belohnung aus Daheim

Freiwillig: Im Menü oben links „Mit Daheim“ verbindet das Spiel mit der Familien-Taskverwaltung „Daheim“ auf dem eigenen Server. Danach sind die ersten 10 Level und alles schon Erspielte frei; weitere Level gibt es im Paket gegen Punkte aus erledigten Aufgaben. Preis und Paketgröße legt der Server fest. Offline gilt der zuletzt bekannte Stand. Ohne Verbindung läuft das Spiel wie bisher, das freie Spiel ist nie gesperrt. Code: `Daheim.kt`.
