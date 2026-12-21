# Bonbon Explosion

Match-3-Spiel für Android (Kotlin, ohne Fremdbibliotheken). Bonbons tauschen, drei oder mehr gleiche in einer Reihe sammeln, Spezial-Bonbons bauen.

## Spielregeln

| Treffer | Entsteht |
|---|---|
| 3 in einer Reihe | verschwinden |
| 4 in einer Reihe | **Streifen-Bonbon** (räumt Reihe bzw. Spalte ab; Streifen zeigt die Richtung) |
| L- oder T-Form | **Bonbon-Bombe** (goldener Funkelstern, sprengt ein 5×5-Feld ohne Ecken) |
| 5 in einer Reihe | **Torte** (getauscht mit einem Bonbon: räumt alle dieser Farbe ab) |

Kombinationen durch Tauschen zweier Spezial-Bonbons:

- Streifen + Streifen: Kreuz über das ganze Feld
- Streifen + Bombe: dreifach breites Kreuz
- Bombe + Bombe: 7×7-Explosion
- Torte + Streifen/Bombe: alle Bonbons der Farbe werden zu Streifen/Bomben und lösen aus
- Torte + Torte: das ganze Feld

Jedes Level hat Zielpunkte und eine Zugzahl. Sterne: 1× Ziel, 1,5× Ziel, 2× Ziel. Kaskaden (Nachrutscher) zählen mehrfach. Gibt es keinen Zug mehr, wird neu gemischt. Nach 6 Sekunden Leerlauf zeigt ein Tipp einen möglichen Zug.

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

Balance anpassen: `LevelConfig.of()` in `Game.kt` (Ziel, Züge, Farbanzahl).
