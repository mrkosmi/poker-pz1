# Zadanie 2 — Sieciowa gra w pokera (5-Card Draw Fixed-Limit)

- **Autor:** Marcel Kosmala *(pon8)*
- **Środowisko:** Java 25, Maven, JUnit Jupiter, Lombok (`provided`)
- **Zakres:** pełny zakres podstawowy oraz oba rozszerzenia.

---

## 1. Struktura modułów i dokumentacja kontraktu

- `poker-model` — karty (`Rank`, `Suit`, `Card`), talia (`Deck`), ocena układów (`HandCategory`, `HandValue`, `HandEvaluator`), stan gracza i wynik (`Player`, `HandResult`), konfiguracja i silnik pojedynczego rozdania (`GameConfig`, `GamePhase`, `PokerGame`) oraz wyjątek domenowy (`PokerException`). Brak zależności od sieci/konsoli.
- `poker-common` — słownik i parser/enkoder protokołu (`MessageType`, `ProtocolMessage`, `ProtocolCodec`, `ProtocolException`) oraz obsługa ramek i zapisu NIO (`LineFrameDecoder`, `ChannelWriteQueue`).
- `poker-server` — konfiguracja (`ServerConfig`), interfejs wyjścia (`OutboundSink`), wielostołowa logika gry (`TableEngine`), nieblokujący serwer TCP na `Selector`ze (`NioPokerServer`) i punkt wejścia CLI (`PokerServerMain`).
- `poker-client` — klient TCP `SocketChannel` (`NioPokerClient`), stan sesji (`ClientSession`), formater zdarzeń (`ServerEventFormatter`), wzorzec Command (`ClientCommand`, `ClientContext`, `CommandRegistry`, `PokerCommands`) oraz punkt wejścia CLI (`PokerClientMain`).

Powiązane dokumenty:
- **[Reguły gry](rules.md)** — pełny kontrakt wariantu *5-Card Draw Fixed-Limit* (źródła, uzgodnione założenie `minRequiredChips` bez all-in i pul bocznych, układy, rola asa, kickery, limity podbić, wymiana, remisy, polityka rozłączeń).
- **[Specyfikacja protokołu](protocol.md)** — gramatyka ramek UTF-8, pełne tabele komunikatów *Klient → Serwer* i *Serwer → Klient*, etap przed przydzieleniem ID, prywatność kart i kody błędów.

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
  --host 0.0.0.0 --port 8080 --players 3 --ante 10 --small-bet 10 --chips 1000 --max-draw 5
```

Parametr `--players` ustala **domyślną liczbę graczy na grę** (`2..4`, domyślnie `3`). Przy tworzeniu kolejnych gier bez restartu serwera liczbę tę można zmienić w komendzie `CREATE` przez parametr `PLAYERS=4` (w kliencie np. `create Ala 4`). Liczba graczy nie może ulec zmianie po rozpoczęciu gry.

### Klient konsolowy

W osobnych terminalach (do 4 graczy przy jednym stole lub wielu stołów równolegle):

```bash
java -jar poker-client/target/poker-client-1.0-SNAPSHOT-jar-with-dependencies.jar --host 127.0.0.1 --port 8080
```

Podstawowe komendy w terminalu klienta:
- `create <imie> [gracze] [ante] [smallBet] [chips] [maxDraw]` — tworzy nowy stół (np. `create Ala` używa domyślnej liczby graczy serwera; `create Ala 4` tworzy grę 4-osobową)
- `join <gameId> <imie> [chips]` — dołącza do istniejącego pokoju w fazie `LOBBY`
- `start` — rozpoczyna rozdanie (wyłącznie inicjator pokoju)
- `check`, `bet`, `call`, `raise`, `fold` — akcje licytacji Fixed-Limit
- `draw <indeksy | - >` — wymiana kart o indeksach `0..4` (np. `draw 0,2` albo `draw -`)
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
| `poker-model` | 100,0% (533 / 533) | 98,9% (267 / 270) |
| `poker-common` | 100,0% (267 / 267) | 96,2% (127 / 132) |
| `poker-server` | 91,8% (426 / 464) | 77,9% (141 / 181) |
| `poker-client` | 95,1% (255 / 268) | 89,3% (92 / 103) |
| **Łącznie** | **96,7% (1481 / 1532)** | **91,4% (627 / 686)** |

**Wyłączenia z pomiaru (z uzasadnieniem):**
- `**/*Main.class` (skonfigurowane w `pom.xml`) — punkty wejścia CLI (`PokerServerMain`, `PokerClientMain`) odpowiedzialne wyłącznie za parsowanie flag startowych i obsługę strumieni `System.in`/`System.out`.
- Adnotacja `@lombok.Generated` (włączona w `lombok.config`) — trywialne gettery pól (`@Getter`) nie zawierające żadnej logiki ani decyzji warunkowych.
- Nie wyłączono z pomiaru żadnego fragmentu logiki gry, parsera, walidacji, przejść faz ani warstwy NIO.

---

## 6. Mapa wymagań (P1–P7) i scenariuszy testowych (P-T1–P-T10)

### Kryteria oceny P1–P7

| Kryterium | Realizacja w kodzie | Weryfikacja (testy) |
| --- | --- | --- |
| **P1** Model i reguły | `Card`, `Deck`, `HandEvaluator`, `GameConfig`, `PokerGame`, `Player`, `HandResult` | `DeckAndCardTest`, `HandEvaluatorTest`, `PokerGameFlowTest` |
| **P2** Protokół, serwer i klienci TCP | `MessageType`, `ProtocolCodec`, `TableEngine`, `NioPokerServer`, `NioPokerClient`, `CommandRegistry`, `PokerCommands` | `ProtocolCodecTest`, `PokerServerEndToEndIT`, `SequentialGamesIT`, `ClientCommandsTest`, `NioPokerClientTest` |
| **P3** Walidacja, spójność i błędy | `PokerGame` (walidacja przed zmianą stanu), `TableEngine` (`SessionBinding`, prywatne `HAND`/`STATE`, rozłączenia) | `PokerGameValidationTest`, `PermissionsAndPrivacyIT`, `DisconnectAndCleanupIT`, `TableEngineTest` |
| **P4** Testy i pokrycie | Testy jednostkowe (`*Test`) i integracyjne (`*IT`) z limitem czasu i sprzątaniem w `try-with-resources`, JaCoCo | `mvn clean verify` |
| **P5** Projekt, dokumentacja, analiza | 4 moduły Mavena, JAR-y `assembly`, `README.md`, `rules.md`, `protocol.md`, Javadoc | `mvn clean verify`, `mvn javadoc:aggregate`, SonarQube |
| **P6** Rozszerzenie: `java.nio` | `NioPokerServer` (`Selector`, `ServerSocketChannel`, `SocketChannel`), `LineFrameDecoder`, `ChannelWriteQueue`, `NioPokerClient` | `NioFramingTest`, `NioAndConcurrentGamesIT`, `NioPokerClientTest` |
| **P7** Rozszerzenie: wiele gier naraz | `TableEngine` (`Map<String, GameRoom>`, odseparowane stany i obsługa błędów per pokój) | `NioAndConcurrentGamesIT` |

### Scenariusze P-T1–P-T10

| Scenariusz | Klasy testowe | Zakres sprawdzeń |
| --- | --- | --- |
| **P-T1** Talia i rozdanie | `DeckAndCardTest` | 52 unikatowe karty, `equals`/`hashCode`/`compareTo`, niemutujące `shuffled`, rozdanie dla 2/3/4 graczy bez duplikatów |
| **P-T2** Ocena rąk | `HandEvaluatorTest` | Wszystkie 10 kategorii, kickery niezależne od kolejności, as wysoki i niski (`A-2-3-4-5`), brak strita zawijanego, remisy bez wpływu kolorów |
| **P-T3** Przebieg i rozliczenie | `PokerGameFlowTest` | Pełne rozdanie `LOBBY -> BET1 -> DRAW -> BET2 -> END`, limit podbić (`cap`), zakończenie pasem bez `SHOWDOWN`, remis z odd-chip, zachowanie sumy żetonów |
| **P-T4** Błędy domenowe | `PokerGameValidationTest` | Zła faza/tura, przekroczenie limitu podbić, brak minimalnych żetonów, błędne/zdublowane indeksy wymiany, brak mutacji stanu po błędzie |
| **P5 / P-T5** Parser i odpowiedzi | `ProtocolCodecTest` | Round-trip wszystkich 23 typów komunikatów, błędy składni, nieznana akcja, błędne ID/`-`, duplikaty i typy parametrów, `CARDS=-`, separatory w `NAME` |
| **P-T6** Uprawnienia i prywatność | `PermissionsAndPrivacyIT` | Odrzucenie podszycia (`IMPERSONATION`), prywatne `HAND` i `STATUS`, brak kart graczy po `FOLD` nawet na `SHOWDOWN` |
| **P-T7** Integracja przez TCP | `PokerServerEndToEndIT` | Rzeczywisty serwer NIO i klienci TCP: `CREATE`, `JOIN`, `START`, licytacja, `DRAW`, `SHOWDOWN`, `END` |
| **P-T8** Kolejne gry | `SequentialGamesIT` | Gra dla 3 osób (domyślny parametr serwera), a następnie gra dla 4 osób (`CREATE PLAYERS=4`) bez restartu i bez przecieku stanu |
| **P-T9** Rozłączenie i sprzątanie | `DisconnectAndCleanupIT`, `TableEngineTest` | Rozłączenie w `LOBBY` (przekazanie inicjatora) i w trakcie tury (auto-`FOLD`), zamknięcie gniazd, kontynuacja działania serwera |
| **P-T10** Rozszerzenia P6 i P7 | `NioFramingTest`, `NioAndConcurrentGamesIT`, `NioPokerClientTest` | P6: połówki ramek z rozbitym znakiem UTF-8, sklejone linie, niepełne i `0`-bajtowe zapisy; P7: przeplatany postęp dwóch aktywnych stołów i izolacja błędu/rozłączenia |
