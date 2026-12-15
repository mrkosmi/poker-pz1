# Zadanie 2 — Sieciowa gra w pokera (5-Card Draw & Texas Hold'em | Fixed-Limit & No-Limit)

- **Autor:** Marcel Kosmala *(pon8)*
- **Środowisko:** Java 25, Maven, JUnit Jupiter, Lombok (`provided`)
- **Zakres:** pełny zakres podstawowy, oba rozszerzenia (P6 `java.nio`, P7 wiele gier naraz), polimorficzna obsługa dwóch wariantów (`FIVE_CARD_DRAW`, `TEXAS_HOLDEM`) oraz dwóch struktur limitów (`FIXED_LIMIT`, `NO_LIMIT` z `all-in` i pulami bocznymi).

---

## 1. Struktura modułów i dokumentacja kontraktu

- `poker-model` — karty (`Rank`, `Suit`, `Card`), talia (`Deck`), ocena układów (`HandCategory`, `HandValue`, `HandEvaluator` z `evaluate` i `evaluateBestFive`), stan gracza i wynik (`Player`, `HandResult`), konfiguracja i polimorficzny silnik rozdania (`PokerVariant`, `BettingLimit`, strategia `BettingRules` -> `FixedLimitRules`/`NoLimitRules`, `SidePotCalculator`, `GameConfig`, `GamePhase`, interfejs `PokerGame`, szablon `AbstractPokerGame`, implementacje `FiveCardDrawGame` i `TexasHoldemGame`, fabryka `PokerGameFactory`) oraz wyjątek domenowy (`PokerException`). Brak zależności od sieci/konsoli.
- `poker-common` — słownik i parser/enkoder protokołu (`MessageType`, `ProtocolMessage`, `ProtocolCodec`, `ProtocolException`) oraz obsługa ramek i zapisu NIO (`LineFrameDecoder`, `ChannelWriteQueue`).
- `poker-server` — konfiguracja (`ServerConfig`), interfejs wyjścia (`OutboundSink`), wielostołowa logika gry (`TableEngine` obsługująca równolegle stoły różnych wariantów przez interfejs `PokerGame`), nieblokujący serwer TCP na `Selector`ze (`NioPokerServer`) i punkt wejścia CLI (`PokerServerMain`).
- `poker-client` — klient TCP `SocketChannel` (`NioPokerClient`), stan sesji (`ClientSession`), formater zdarzeń (`ServerEventFormatter`), wzorzec Command (`ClientCommand`, `ClientContext`, `CommandRegistry`, `PokerCommands`) oraz punkt wejścia CLI (`PokerClientMain`).
- `poker-client-gui` — opcjonalny graficzny klient Swing (Java2D + NIO) obsługujący oba warianty (wybór wariantu w launcherze, renderowanie kart wspólnych na stole i ocenę ręki na żywo).

Powiązane dokumenty:
- **[Reguły gry](rules.md)** — pełny kontrakt wariantów *5-Card Draw Fixed-Limit* oraz *Texas Hold'em Fixed-Limit* (źródła, uzgodnione założenie `minRequiredChips` bez all-in i pul bocznych, blindy SB/BB, fazy, układy 5 z 7, rola asa, kickery, limity podbić, wymiana, remisy, polityka rozłączeń).
- **[Specyfikacja protokołu](protocol.md)** — gramatyka ramek UTF-8, pełne tabele komunikatów *Klient → Serwer* i *Serwer → Klient* (w tym `VARIANT` i `BOARD`), etap przed przydzieleniem ID, prywatność kart i kody błędów.

---

## 2. Budowanie, testy, raporty i Javadoc

Pełne zbudowanie projektu poza IDE (kompilacja, testy jednostkowe `*Test`, budowa wykonywalnych JAR-ów, testy integracyjne `*IT` i raporty pokrycia JaCoCo):

```bash
mvn clean verify
```

Pozostałe przydatne polecenia:

```bash
# Tylko testy jednostkowe:
mvn test

# Wygenerowanie zbiorczej dokumentacji Javadoc (wynik w target/reports/apidocs):
mvn javadoc:aggregate
```

### Przygotowanie paczki końcowej (ZIP)

Przed wywołaniem `mvn clean` skopiuj wygenerowane raporty poza katalogi `target/` (oraz upewnij się, że nie pakujesz `.env`, `sonaranaliza.sh` ani ustawień IDE):

- `coverage/` — raporty HTML + XML z `poker-{model,common,server,client}/target/site/jacoco/`
- `javadoc/` — dokumentacja z `target/reports/apidocs/`
- `sonar-cube/` — raport PDF z analizy SonarQube

---

## 3. Uruchamianie serwera i klientów

Wykonywalne JAR-y tworzone są przez `maven-assembly-plugin`:
- Serwer: `poker-server/target/poker-server-1.0-SNAPSHOT-jar-with-dependencies.jar`
- Klient: `poker-client/target/poker-client-1.0-SNAPSHOT-jar-with-dependencies.jar`

### Serwer

```bash
java -jar poker-server/target/poker-server-1.0-SNAPSHOT-jar-with-dependencies.jar \
  --host 0.0.0.0 --port 8080 --variant FIVE_CARD_DRAW --limit FIXED_LIMIT --players 3 --ante 10 --small-bet 10 --chips 1000 --max-draw 5
```

Parametry `--variant` (`FIVE_CARD_DRAW` lub `TEXAS_HOLDEM`, domyślnie `FIVE_CARD_DRAW`) oraz `--limit` (`FIXED_LIMIT` lub `NO_LIMIT`, domyślnie `FIXED_LIMIT`) ustalają domyślne reguły nowych stołów, a `--players` domyślną liczbę graczy (`2..4`, domyślnie `3`). Każdy stół może nadpisać wariant, limit i stawki niezależnie w komendzie `CREATE` — na jednym serwerze mogą działać jednocześnie stoły różnych wariantów i limitów.

### Klient konsolowy

W osobnych terminalach (do 4 graczy przy jednym stole lub wielu stołów równolegle):

```bash
java -jar poker-client/target/poker-client-1.0-SNAPSHOT-jar-with-dependencies.jar --host 127.0.0.1 --port 8080
```

Podstawowe komendy w terminalu klienta:
- `create <imie> [gracze] [ante] [smallBet] [chips] [maxDraw]` — tworzy nowy stół (domyślny wariant i limit serwera)
- `create-draw <imie> [gracze] [ante] [smallBet] [chips] [maxDraw]` — tworzy stół **5-Card Draw Fixed-Limit**
- `create-holdem <imie> [gracze] [smallBet] [chips]` — tworzy stół **Texas Hold'em Fixed-Limit**
- `create-nl-draw <imie> [gracze] [ante] [smallBet] [chips] [maxDraw]` — tworzy stół **5-Card Draw No-Limit**
- `create-nl-holdem <imie> [gracze] [smallBet] [chips]` — tworzy stół **Texas Hold'em No-Limit**
- `list` — wyświetla otwarte stoły w fazie `LOBBY`
- `join <gameId> <imie> [chips]` — dołącza do istniejącego pokoju w fazie `LOBBY`
- `start` — rozpoczyna rozdanie (wyłącznie inicjator pokoju)
- `check`, `bet [kwota]`, `call`, `raise [kwota]`, `fold` — akcje licytacji (`kwota` opcjonalna w No-Limit; w `raise` oznacza docelowy zakład rundy)
- `draw <indeksy | - >` — wymiana kart o indeksach `0..4` w 5-Card Draw (np. `draw 0,2` albo `draw -`)
- `status`, `leave`, `quit`, `help`
- `raw <linia>` — wysyła surową ramkę protokołu (do testowania błędów składni lub podszywania się)

---

## 4. Architektura sieciowa, współbieżność i rozłączenia

### Transport `java.nio` (P6)
- `NioPokerServer` działa w oparciu o pojedynczy nieblokujący `Selector` (`ServerSocketChannel` z `OP_ACCEPT` oraz `SocketChannel` z `OP_READ`/`OP_WRITE`, każdy w trybie `configureBlocking(false)`).
- Kontekst połączenia (`PeerContext`) przypięty do `SelectionKey` przechowuje:
  - `LineFrameDecoder` (`poker-common`): buforuje surowe bajty aż do znaku `\n` i dekoduje UTF-8 dopiero dla pełnej linii — obsługuje fragmenty wiadomości (w tym wielobajtowe znaki UTF-8 rozbite między wywołaniami `read`), wiele linii sklejonych w jednym odczycie oraz limit długości ramki `4096` B (`FRAME_TOO_LARGE`).
  - `ChannelWriteQueue` (`poker-common`): kolejka FIFO buforów `ByteBuffer`. Gdy `SocketChannel.write` zapisze niepełny bufor lub `0` bajtów, pozostała część zostaje na czele kolejki, a `NioPokerServer.onWrite` utrzymuje flagę `OP_WRITE` do czasu całkowitego opróżnienia kolejki.
- Po stronie klienta `NioPokerClient` używa `SocketChannel`, osobnego wątku odbioru z `LineFrameDecoder` (zdarzenia z serwera wypisywane są natychmiast, bez czekania na Enter) oraz wątku wejścia `System.in` oznaczonego jako `daemon` (czysta terminacja po `quit` lub zamknięciu gniazda).

### Model współbieżny i wiele gier naraz (P7)
- Cały `NioPokerServer` obsługuje I/O w jednej pętli `Selector`a, przekazując zdekodowane linie sekwencyjnie do `TableEngine` — eliminuje to wyścigi wątków przy dostępie do stanu stołów i gwarantuje deterministyczną kolejność odpowiedzi FIFO na połączenie.
- `TableEngine` przechowuje aktywne stoły w mapie `gameId -> GameRoom` (każdy ma niezależny `PokerGame`, talię, ręce, pulę i turę). Wyjątki domenowe i błędy ramkowania na jednym połączeniu/stole są obsługiwane lokalnie bez wpływu na inne gry.
- Tożsamość połączenia (`SessionBinding`) jest wiązana po stronie serwera; podanie cudzego `PLAYER_ID` lub `GAME_ID` zwraca `ERR CODE=IMPERSONATION`. Prywatne karty (`HAND`, `STATE`) wysyłane są wyłącznie na gniazdo właściciela.

### Polityka rozłączeń i opuszczania gry
- W `LOBBY` (`LEAVE`, `QUIT` lub zerwanie gniazda): usunięcie gracza z pokoju; jeśli opuścił inicjator, rolę przejmuje kolejny gracz (puste lobby jest kasowane).
- W aktywnym rozdaniu (`BET1`, `DRAW`, `BET2`): gracz otrzymuje automatyczny `FOLD` — tura przechodzi na kolejnego gracza albo (gdy został 1 aktywny gracz) rozdanie kończy się natychmiast w `END` z powodem `FOLD`.

---

## 5. Pokrycie kodu i wyłączenia JaCoCo

Wymagane minimum: **75% linii** ocenianej logiki. Aktualny pomiar z `mvn clean verify`:

| Moduł | Pokrycie linii | Pokrycie gałęzi |
| --- | --- | --- |
| `poker-model` | 97,0% (770 / 794) | 92,9% (406 / 437) |
| `poker-common` | 100,0% (283 / 283) | 96,4% (135 / 140) |
| `poker-server` | 92,1% (526 / 571) | 78,5% (190 / 242) |
| `poker-client` | 95,5% (340 / 356) | 86,5% (128 / 148) |
| **Łącznie (4 moduły podstawowe)** | **95,8% (1919 / 2004)** | **88,8% (859 / 967)** |

**Wyłączenia z pomiaru (z uzasadnieniem):**
- `**/*Main.class` (skonfigurowane w `pom.xml`) — punkty wejścia CLI (`PokerServerMain`, `PokerClientMain`) odpowiedzialne wyłącznie za parsowanie flag startowych i obsługę strumieni `System.in`/`System.out`.
- Adnotacja `@lombok.Generated` (włączona w `lombok.config`) — trywialne gettery pól (`@Getter`) nie zawierające żadnej logiki ani decyzji warunkowych.
- Nie wyłączono z pomiaru żadnego fragmentu logiki gry, parsera, walidacji, przejść faz ani warstwy NIO.

---

## 6. Mapa wymagań (P1–P7) i scenariuszy testowych (P-T1–P-T10)

### Kryteria oceny P1–P7

| Kryterium | Realizacja w kodzie | Weryfikacja (testy) |
| --- | --- | --- |
| **P1** Model i reguły | `Card`, `Deck`, `HandEvaluator`, `GameConfig`, `BettingRules` (`FixedLimitRules`/`NoLimitRules`), `SidePotCalculator`, `PokerGame`, `AbstractPokerGame`, `FiveCardDrawGame`, `TexasHoldemGame`, `PokerGameFactory`, `Player`, `HandResult` | `DeckAndCardTest`, `HandEvaluatorTest`, `PokerGameFlowTest`, `TexasHoldemGameTest`, `NoLimitGameTest` |
| **P2** Protokół, serwer i klienci TCP | `MessageType`, `ProtocolCodec`, `TableEngine`, `NioPokerServer`, `NioPokerClient`, `CommandRegistry`, `PokerCommands` | `ProtocolCodecTest`, `PokerServerEndToEndIT`, `SequentialGamesIT`, `TexasHoldemIT`, `NoLimitIT`, `ClientCommandsTest`, `NioPokerClientTest` |
| **P3** Walidacja, spójność i błędy | `AbstractPokerGame` (walidacja przed zmianą stanu), `TableEngine` (`SessionBinding`, prywatne `HAND`/`STATE`, rozłączenia) | `PokerGameValidationTest`, `TexasHoldemGameTest`, `PermissionsAndPrivacyIT`, `DisconnectAndCleanupIT`, `TableEngineTest` |
| **P4** Testy i pokrycie | Testy jednostkowe (`*Test`) i integracyjne (`*IT`) z limitem czasu i sprzątaniem w `try-with-resources`, JaCoCo | `mvn clean verify` |
| **P5** Projekt, dokumentacja, analiza | Moduły Mavena, JAR-y `assembly`, `README.md`, `rules.md`, `protocol.md`, Javadoc | `mvn clean verify`, `mvn javadoc:aggregate`, SonarQube |
| **P6** Rozszerzenie: `java.nio` | `NioPokerServer` (`Selector`, `ServerSocketChannel`, `SocketChannel`), `LineFrameDecoder`, `ChannelWriteQueue`, `NioPokerClient` | `NioFramingTest`, `NioAndConcurrentGamesIT`, `NioPokerClientTest` |
| **P7** Rozszerzenie: wiele gier naraz | `TableEngine` (`Map<String, GameRoom>`, odseparowane stany i mieszane warianty na jednym serwerze) | `NioAndConcurrentGamesIT`, `TexasHoldemIT` |

### Scenariusze P-T1–P-T10

| Scenariusz | Klasy testowe | Zakres sprawdzeń |
| --- | --- | --- |
| **P-T1** Talia i rozdanie | `DeckAndCardTest` | 52 unikatowe karty, `equals`/`hashCode`/`compareTo`, niemutujące `shuffled`, rozdanie dla 2/3/4 graczy bez duplikatów |
| **P-T2** Ocena rąk | `HandEvaluatorTest` | Wszystkie 10 kategorii, `evaluateBestFive` (5 z 7 dla Hold'em), kickery niezależne od kolejności, as wysoki i niski (`A-2-3-4-5`), brak strita zawijanego, remisy bez wpływu kolorów |
| **P-T3** Przebieg i rozliczenie | `PokerGameFlowTest`, `TexasHoldemGameTest`, `NoLimitGameTest` | Pełne rozdanie 5-Card Draw i Texas Hold'em (Fixed-Limit & No-Limit: SB/BB, `PRE_FLOP..RIVER`, 5 z 7, all-in, auto-runout, pule boczne), limit podbić / brak limitu, zakończenie pasem bez `SHOWDOWN`, remis z odd-chip, zachowanie sumy żetonów |
| **P-T4** Błędy domenowe | `PokerGameValidationTest`, `TexasHoldemGameTest`, `NoLimitGameTest` | Zła faza/tura, odrzucenie `DRAW` w Hold'em, walidacja min-bet/min-raise/stack w No-Limit i odrzucenie `AMOUNT` w Fixed-Limit, brak minimalnych żetonów, błędne/zdublowane indeksy wymiany, brak mutacji stanu po błędzie |
| **P5 / P-T5** Parser i odpowiedzi | `ProtocolCodecTest` | Round-trip wszystkich 26 typów komunikatów (w tym `BOARD`, `VARIANT`, `LIMIT`, `AMOUNT`), błędy składni, nieznana akcja, błędne ID/`-`, duplikaty i typy parametrów, `CARDS=-`, separatory w `NAME` |
| **P-T6** Uprawnienia i prywatność | `PermissionsAndPrivacyIT` | Odrzucenie podszycia (`IMPERSONATION`), prywatne `HAND` i `STATUS`, brak kart graczy po `FOLD` nawet na `SHOWDOWN` |
| **P-T7** Integracja przez TCP | `PokerServerEndToEndIT`, `TexasHoldemIT`, `NoLimitIT` | Rzeczywisty serwer NIO i klienci TCP dla obu wariantów i limitów: `CREATE`, `JOIN`, `START`, licytacja (`AMOUNT`, `all-in`, pule boczne), `DRAW` / `BOARD`, `SHOWDOWN`, `END` |
| **P-T8** Kolejne gry | `SequentialGamesIT` | Gra dla 3 osób (domyślny parametr serwera), a następnie gra dla 4 osób (`CREATE PLAYERS=4`) bez restartu i bez przecieku stanu |
| **P-T9** Rozłączenie i sprzątanie | `DisconnectAndCleanupIT`, `TableEngineTest` | Rozłączenie w `LOBBY` (przekazanie inicjatora) i w trakcie tury (auto-`FOLD`), zamknięcie gniazd, kontynuacja działania serwera |
| **P-T10** Rozszerzenia P6 i P7 | `NioFramingTest`, `NioAndConcurrentGamesIT`, `TexasHoldemIT`, `NioPokerClientTest` | P6: połówki ramek z rozbitym znakiem UTF-8, sklejone linie, niepełne i `0`-bajtowe zapisy; P7: przeplatany postęp równoległych stołów (w tym mieszanych `FIVE_CARD_DRAW` + `TEXAS_HOLDEM`) i izolacja błędu/rozłączenia |
