Ran check modification times of poker-server files
Analyzed NioPokerServer.java:L1-331

Poniżej znajdziesz konkretne odpowiedzi na wszystkie pytania sprawdzające z **Lab 7**, **Lab 8** i **Lab 9**, oparte dokładnie na Twoim kodzie i decyzjach z projektu.

---

### Laboratorium 7 — Model i reguły (5 pytań)

1. **Co jest autorytatywnym stanem?**
    - Wyłącznie obiekty po stronie serwera: dla każdego stołu osobny obiekt [PokerGame.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/main/java/pl/edu/agh/kis/pz1/poker/model/game/PokerGame.java) trzymany w mapie `rooms` w [TableEngine.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-server/src/main/java/pl/edu/agh/kis/pz1/poker/server/TableEngine.java).
    - Tam znajduje się prywatna talia (`Deck` tasowana przez `SecureRandom`), ręce graczy (`Player`), stos odrzuconych (`discardPile`), aktualna faza (`GamePhase`), indeks tury (`currentTurnIndex`), pula (`pot`), aktualna stawka (`currentBet`) i licznik podbić (`raisesInRound`). Klient (`ClientSession`) trzyma jedynie przypisane przez serwer `gameId` i `playerId`.

2. **Co zapewnia zachowanie sumy żetonów?**
    - Żetony nigdy nie są tworzone ani niszczone — wyłącznie przenoszone między polami `player.chips` a `pot` przez metody `payAnte`, `betChips` i `addWinnings` w [Player.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/main/java/pl/edu/agh/kis/pz1/poker/model/game/Player.java).
    - Przy wypłacie `finishByFold()` oddaje dokładnie cały `pot` zwycięzcy i zeruje `pot = 0`, a `finishByShowdown()` dzieli `pot / winners.size()` oraz przydziela resztę `pot % winners.size()` po 1 żetonie pierwszym zwycięzcom według kolejności miejsc (`seatIndex`), po czym zeruje `pot = 0`.
    - Dodatkowo wymóg `minRequiredChips = ante + 12 * smallBet` przy wejściu gwarantuje, że nikomu nie zabraknie żetonów (brak ujemnych sald i uciętych zakładów), co sprawdzają asercje sumy w [PokerGameFlowTest.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/test/java/pl/edu/agh/kis/pz1/poker/model/game/PokerGameFlowTest.java).

3. **Kiedy licytacja jest zamknięta?**
    - W dwóch przypadkach:
        1. Gdy w grze po `FOLD` lub rozłączeniu pozostał **tylko jeden niepasujący gracz** (`countActivePlayers() == 1`) — gra od razu kończy się w `END` (`REASON=FOLD`) bez `DRAW` i bez `SHOWDOWN`.
        2. Gdy żaden niepasujący gracz nie potrzebuje już akcji (`findNextPlayerIndex(..., this::needsBettingAction) == -1`), czyli każdy niepasujący gracz wykonał ruch w bieżącej rundzie (`actedInPhase == true`) **oraz** wyrównał najwyższą stawkę (`currentRoundBet == currentBet`). Po `BET`/`RAISE` metoda `resetOtherActivePlayersActed(...)` zeruje flagę `actedInPhase` pozostałym aktywnym graczom, więc runda trwa dalej aż do wyrównania lub pasu.

4. **Jak udowodnić, że nieudana wymiana niczego nie zmieniła?**
    - W metodzie `PokerGame.draw(...)` ([PokerGame.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/main/java/pl/edu/agh/kis/pz1/poker/model/game/PokerGame.java#L257-L290)) **cała walidacja** (faza `DRAW`, tura gracza, brak `null`, limit `maxDraw`, zakres `0..4`, brak duplikatów indeksów w `Set<Integer>`) wykonywana jest **przed** pierwszym pobraniem kart z `deck.draw(...)` i **przed** wywołaniem `player.replaceCards(...)`, `discardPile.addAll(...)`, `player.markActed()` czy `advanceAfterDraw()`.
    - Test `rejectsIllegalDrawIndicesWithoutPartialHandOrDeckMutation` w [PokerGameValidationTest.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/test/java/pl/edu/agh/kis/pz1/poker/model/game/PokerGameValidationTest.java#L118-L150) zapisuje stan przed błędnymi próbami (m.in. `List.of(1, 1)`, ujemny indeks, przekroczony limit) i sprawdza po wyjątkach, że ręka gracza, liczba kart w talii, `discardPile`, faza i tura są identyczne.

5. **Które elementy modelu może bezpiecznie zobaczyć inny gracz?**
    - Wyłącznie publiczny stan stołu: lista graczy (`id`, `name`, `chips`, status `ACTIVE`/`FOLDED`), `INITIATOR`, konfiguracja (`ANTE`, `SMALL_BET`, `BIG_BET`, `MIN_CHIPS`, `MAX_DRAW`), `PHASE`, `TURN`, `POT`, `CURRENT_BET`, liczba wymienionych kart (`DRAW_DONE COUNT=...`), akcje ruchu (`MOVE`) oraz na samym końcu przy `SHOWDOWN` wyłącznie karty i kategorie graczy, którzy **nie spasowali**.
    - Nigdy nie są rozsyłane publicznie: karty z ręki w trakcie gry (`HAND` i pole `HAND` w `STATE` idą unicastem do właściciela), przyszła kolejność talii, `discardPile` ani karty gracza po `FOLD`.

---

### Laboratorium 8 — Protokół, NIO i współbieżność (6 pytań)

1. **Czy nowy odbiór zawsze rozpoczyna nową wiadomość?**
    - **Nie.** TCP jest strumieniem bajtów, więc jeden `SocketChannel.read(readBuffer)` może dostarczyć fragment linii (nawet środek wielobajtowego znaku UTF-8, np. `Ł`), kilka linii sklejonych razem albo końcówkę poprzedniej wiadomości i początek następnej.
    - Dlatego w każdym `PeerContext` mamy osobny [LineFrameDecoder.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-common/src/main/java/pl/edu/agh/kis/pz1/poker/common/nio/LineFrameDecoder.java), który buforuje surowe bajty aż do napotkania bajtu `\n` (`0x0A`) i dopiero kompletną ramkę dekoduje jako UTF-8, zachowując niepełną końcówkę na kolejne wywołanie `read()`.

2. **Kto oblicza dopłatę do puli?**
    - **Wyłącznie serwer** (`PokerGame` w [PokerGame.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/main/java/pl/edu/agh/kis/pz1/poker/model/game/PokerGame.java#L172-L231)). W przyjętym wariancie Fixed-Limit akcje `BET`, `CALL` i `RAISE` są wręcz bezparametrowe — serwer sam wylicza stały krok rundy (`smallBet` w `BET1`, `bigBet` w `BET2`) oraz kwotę dopłaty `currentBet - player.getCurrentRoundBet()` i pobiera ją z `player.chips` po stronie serwera. Klient nigdy nie deklaruje kwoty przelewu ani nowego salda.

3. **Czy gracz może podmienić `PLAYER_ID`?**
    - Klient może wysłać w tekście dowolny nagłówek (np. przez `raw g1 p1 FOLD` albo własny skrypt), **ale serwer mu na to nie pozwoli**.
    - Po stronie serwera w `TableEngine.bindings` ([TableEngine.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-server/src/main/java/pl/edu/agh/kis/pz1/poker/server/TableEngine.java#L292-L309)) połączenie `connId` (gniazdo `SocketChannel`) jest na sztywno powiązane z parą `(gameId, playerId)`. W metodzie `requireAuthorizedRoom` serwer porównuje `msg.gameId()` i `msg.playerId()` z tym powiązaniem — przy rozbieżności odrzuca komendę odpowiedzią `ERR CODE=IMPERSONATION` bez zmiany stanu gry (testowane w `PermissionsAndPrivacyIT`).

4. **Kiedy i komu wolno wysłać karty?**
    - W trakcie rozdania (`START` oraz `DRAW`): **wyłącznie właścicielowi ręki** (unicast na `connId` konkretnego gracza z `PLAYER_ID` ustawionym w nagłówku komunikatu `HAND`, oraz prywatne `STATE` przy `STATUS` wysyłane tylko do pytającego połączenia).
    - Publicznie (`SHOWDOWN` z `PLAYER_ID = -`): dopiero po zamknięciu drugiej rundy licytacji `BET2` w fazie przejścia do `END` z powodem `SHOWDOWN`, i **tylko** dla graczy, którzy nie spasowali (`!player.isFolded()`). Przy zakończeniu pasem (`REASON=FOLD`) karty zwycięzcy nigdy nie są wysyłane.

5. **Jak zachowujesz kolejność zdarzeń po zwolnieniu blokady?**
    - W naszym projekcie nie ma wyścigu między blokadą logiki a zapisem do sieci z dwóch powodów:
        1. Cały `NioPokerServer` działa w modelu **jednego wątku pętli `Selector`a** (Reactor): odczyt, wywołanie `TableEngine` i zakolejkowanie odpowiedzi do wysyłki wykonują się sekwencyjnie w jednym wątku, więc jedno zdarzenie kończy swoje rozsyłanie zanim zacznie się kolejne.
        2. Dla każdego połączenia `PeerContext` posiada własną kolejkę FIFO [ChannelWriteQueue.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-common/src/main/java/pl/edu/agh/kis/pz1/poker/common/nio/ChannelWriteQueue.java), która gwarantuje ścisłą kolejność wysyłki bajtów nawet przy niepełnych zapisach (`OP_WRITE`) i braku miejsca w buforze TCP (`write() == 0`).

6. **Dlaczego wątki wirtualne nie realizują automatycznie NIO ani poprawnej synchronizacji?**
    - **Nie realizują NIO:** wątki wirtualne (JDK 21/25) nadal używają blokującego API (`Socket`, `InputStream`/`OutputStream`) — pod spodem JVM *odmontowuje* wątek wirtualny z nośnika przy blokadzie I/O, ale z perspektywy kodu aplikacji nadal jest to model 1-wątek-na-klienta z blokującym `read()`, bez kanałów `ServerSocketChannel`/`SocketChannel`, `Selector`a, `ByteBuffer`ów ani jawnego zarządzania `OP_READ`/`OP_WRITE` i niepełnymi zapisami (czyli nie spełnia wymagań P6).
    - **Nie realizują synchronizacji:** wątek wirtualny to wciąż niezależnie planowany wątek współdzielący pamięć — jeśli dwa wątki wirtualne jednocześnie modyfikują ten sam obiekt `PokerGame` bez blokady lub kolejki zadań, nadal wystąpią *race conditions* i naruszenia spójności stanu (np. podwójny ruch w tej samej turze).

---

### Laboratorium 9 — Obrona zaliczeniowa (6 pytań)

1. **Kto jest źródłem prawdy o kartach i turze?**
    - Serwer, a konkretnie obiekt `PokerGame` przypisany do danego stołu w `TableEngine` (przechowuje `deck`, `Player.hand`, `phase` oraz `currentTurnIndex`). Klient otrzymuje tylko informację zwrotną (`HAND`, `TURN`, `STATE`) i nie przechowuje ani talii, ani kart przeciwników.

2. **Jak serwer rozpoznaje gracza, gdy klient poda cudzy identyfikator?**
    - Po identyfikatorze fizycznego połączenia `connId` przypisanym do `SocketChannel` w momencie `OP_ACCEPT` (przechowywanym w `PeerContext` na `SelectionKey`) oraz tabeli powiązań `bindings: connId -> (gameId, playerId)` w `TableEngine`. Zanim wykona się jakakolwiek akcja w grze, `requireAuthorizedRoom` sprawdza zgodność nagłówka wiadomości z `bindings` i w razie podszycia odsyła `ERR CODE=IMPERSONATION`.

3. **Co, gdy w odczycie jest pół wiadomości albo dwie wiadomości?**
    - `LineFrameDecoder.feed(readBuffer)` czyta bajty po kolei:
        - **Pół wiadomości (brak `\n`):** bajty zostają w wewnętrznym `lineBuffer` (`hasPendingBytes() == true`), nie wywołuje się dekoder UTF-8 ani `TableEngine`, serwer czeka na kolejne `OP_READ` (dlatego nawet rozcięty 2-bajtowy znak polski `Ł` złoży się poprawnie dopiero po dotarciu kompletnej linii).
        - **Dwie wiadomości naraz:** pętla `while (input.hasRemaining())` przy każdym znaku `\n` wyciąga gotową linię, czyści `length = 0` i dokłada ją do zwracanej listy `lines`, po czym `NioPokerServer` przekazuje do `TableEngine` wszystkie skompletowane linie w dokładnej kolejności.

4. **Co się stanie po rozłączeniu gracza w jego turze?**
    - Gdy klient zamknie gniazdo (`read() == -1`) lub wystąpi `IOException` / `FRAME_TOO_LARGE`, `NioPokerServer.disconnect(key)` zamyka kanał, usuwa klucz z selektora i wywołuje `tableEngine.handleDisconnect(connId)` → `PokerGame.leaveOrDisconnect(playerId)`:
        - W `LOBBY`: usuwa gracza i (jeśli był inicjatorem) przekazuje rolę inicjatora kolejnemu graczowi, po czym rozsyła zaktualizowane `LOBBY` (puste lobby jest kasowane).
        - W aktywnej grze (`BET1`, `DRAW`, `BET2`): gracz dostaje automatyczny `FOLD`, pozostali otrzymują `MOVE ACTION=LEAVE`. Jeśli pozostał 1 aktywny gracz, gra natychmiast wypłaca mu pulę (`END REASON=FOLD`); w przeciwnym razie tura od razu przechodzi na kolejnego gracza lub do kolejnej fazy (`TURN`), a serwer i pozostałe stoły działają dalej.

5. **Jak porównujesz równorzędne układy i rozliczasz remis?**
    - [HandEvaluator.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/main/java/pl/edu/agh/kis/pz1/poker/model/eval/HandEvaluator.java) sprowadza 5 kart do [HandValue.java](file:///Users/marcelkosmala/Studia/pz1/poker/poker-model/src/main/java/pl/edu/agh/kis/pz1/poker/model/eval/HandValue.java) (`category` + malejąco posortowana lista rang `tieBreakers`, bez jakiegokolwiek udziału kolorów).
    - `HandValue.compareTo` porównuje najpierw siłę kategorii, a następnie rangi rozstrzygające element po elemencie. Gdy wszystkie są równe, `compareTo` zwraca `0` — czyli **remis**.
    - Przy wypłacie w `PokerGame.finishByShowdown()` pula dzielona jest równo `pot / winners.size()`, a ewentualna reszta `pot % winners.size()` trafia po 1 żetonie do pierwszych zwycięzców w kolejności miejsc przy stole (`players`), co gwarantuje zachowanie sumy żetonów.

6. **Co odróżnia gry po kolei od wielu gier naraz?**
    - **Gry po kolei (P2 / P-T8):** w tym samym procesie serwera po zakończeniu jednej gry (faza `END`) gracze bez restartu serwera wysyłają `CREATE` (np. z inną liczbą graczy `PLAYERS=4`) i powstaje nowy `PokerGame` o nowym `gameId` (`g1`, potem `g2`), ze świeżą talią, rękami i pulą, bez przecieku stanu poprzedniej gry.
    - **Wiele gier naraz (P7 / P-T10):** `TableEngine` przechowuje w `Map<String, GameRoom>` **wiele aktywnych stołów jednocześnie** — każdy ma własny `PokerGame`, przypisanie połączeń, talię, ręce, pulę i turę. Stoły mogą robić postęp przeplatany w tym samym czasie (np. `g1` czeka w `BET1`, podczas gdy `g2` przechodzi przez `DRAW` i `BET2`), a błąd protokołu czy rozłączenie gracza w `g1` nie narusza w żaden sposób stanu `g2`.