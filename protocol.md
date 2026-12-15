# Specyfikacja protokołu tekstowego — Poker (5-Card Draw & Texas Hold'em | Fixed-Limit & No-Limit)

Dokument stanowi pełny kontrakt warstwy komunikacyjnej realizowanej w module `poker-common` (enkoder/parser `ProtocolCodec`, ramkowanie `LineFrameDecoder`, kolejka zapisu `ChannelWriteQueue`) oraz używanej przez `poker-server` i `poker-client`.

---

## 1. Transport, kodowanie i ramkowanie

* **Transport:** kanały `java.nio` (`ServerSocketChannel` / `SocketChannel`) nad TCP.
* **Kodowanie:** UTF-8, dokładnie **jedna wiadomość w jednej linii**, zakończona znakiem `LF` (`\n`, `0x0A`). Dekoder toleruje również końcówkę `CRLF` (`\r\n`) po stronie wejścia.
* **Maksymalna długość ramki:** `4096` bajtów (przekroczenie skutkuje błędem `FRAME_TOO_LARGE` i zamknięciem połączenia).
* **Strumieniowość TCP:** pojedynczy odczyt `SocketChannel.read` może dostarczyć fragment linii (w tym środek wielobajtowego znaku UTF-8) albo wiele linii naraz. `LineFrameDecoder` zbiera surowe bajty aż do `0x0A`, a dopiero kompletną ramkę dekoduje jako UTF-8.
* **Niepełny zapis:** `ChannelWriteQueue` kolejkuje bufory `ByteBuffer` w porządku FIFO dla każdego połączenia; niepełny zapis (`write() < remaining` lub `0`) zachowuje resztę bufora na czele kolejki i deleguje dokończenie wysyłki do zdarzenia `OP_WRITE` selektora.

---

## 2. Gramatyka ogólna

```ebnf
line      = game_id , " " , player_id , " " , action , { " " , parameter } , LF ;
game_id   = "-" | id ;
player_id = "-" | id ;
id        = alnum , { alnum | "_" | "-" } ;      (* długość 1..32 *)
action    = UPPER_TOKEN ;
parameter = KEY , "=" , VALUE ;                  (* brak białych znaków w KEY i VALUE *)
```

* Znak `-` w polach `GAME_ID` lub `PLAYER_ID` oznacza brak przypisanego identyfikatora (np. przed utworzeniem/dołączeniem do gry albo w zdarzeniach publicznych wysyłanych do całego stołu, gdzie `PLAYER_ID = -`).
* Nazwy akcji i kluczy parametrów zapisywane są **WIELKIMI LITERAMI**.
* Wartości parametrów nie zawierają białych znaków (spacji, tabulatorów, `\r`, `\n`). Nazwy wyświetlane graczy (`NAME`) obsługują znaki UTF-8 bez białych znaków oraz bez separatorów protokołu (`:`, `,`, `=`), np. `Łukasz`, `Żaneta`.
* Listy wartości rozdzielane są przecinkiem `,`. W akcji `DRAW` zapis `CARDS=-` oznacza wymianę **0 kart**.
* Nieznany klucz, zdublowany klucz, brak wymaganego klucza lub błędny typ parametru są odrzucane przez parser błędem składniowym **przed** dotarciem do logiki stołu.

---

## 3. Etap inicjalizacji i tożsamość połączenia

1. Po nawiązaniu połączenia TCP sesja nie ma przypisanego `GAME_ID` ani `PLAYER_ID` — klient od razu wysyła `- - CREATE ...` lub `<gameId> - JOIN ...`.
2. `CREATE` tworzy nową grę, przypisuje połączenie do roli inicjatora (`p1`) i odsyła prywatne `WELCOME` oraz publiczne `LOBBY`.
3. `JOIN` dopisuje połączenie do istniejącej gry w fazie `LOBBY`, przydziela kolejny identyfikator (`p2`, `p3`, `p4`) i odsyła `WELCOME` oraz zaktualizowane `LOBBY`.
4. **Powiązanie tożsamości:** serwer wiąże konkretny `SocketChannel` z parą `(gameId, playerId)`. Podanie w wiadomości cudzego `PLAYER_ID` lub innego `GAME_ID` jest odrzucane odpowiedzią `ERR CODE=IMPERSONATION` (bez zmiany stanu gry).
5. **Prywatność kart:** komunikaty `HAND` oraz `STATE` mają ustawiony konkretny `PLAYER_ID` i są wysyłane wyłącznie do właściciela ręki. Zdarzenia publiczne (`LOBBY`, `BOARD`, `TURN`, `MOVE`, `DRAW_DONE`, `END`) mają `PLAYER_ID = -` i nigdy nie zawierają cudzych prywatnych kart. Komunikat `SHOWDOWN` wysyłany jest wyłącznie przy wyłożeniu kart dla graczy, którzy nie spasowali.

---

## 4. Tabela komunikatów: Klient → Serwer

| Akcja | `GAME_ID` | `PLAYER_ID` | Dopuszczalna faza | Parametry (typ) | Odpowiedź poprawna | Typowe kody błędów |
| --- | --- | --- | --- | --- | --- | --- |
| `CREATE` | `-` | `-` | Brak aktywnej gry (lub poprzednia w `END`) | `NAME` (token UTF-8 bez `:` `,` `=`, wym.); opcj.: `VARIANT` (`FIVE_CARD_DRAW` \| `TEXAS_HOLDEM`), `LIMIT` (`FIXED_LIMIT` \| `NO_LIMIT`), `PLAYERS` (int 2..4), `ANTE` (int > 0 dla Draw, >= 0 dla Hold'em), `SMALL_BET` (int > 0), `CHIPS` (int >= min), `MAX_DRAW` (int 1..5 dla Draw, 0 dla Hold'em) | `gX p1 WELCOME GAME=gX PLAYER=p1 CHIPS=...` + broadcast `LOBBY` | `INVALID_CONFIG`, `INSUFFICIENT_CHIPS`, `ALREADY_IN_GAME`, `INVALID_PARAM_VALUE` |
| `LIST` | `-` | `-` | Dowolna | brak | `- - GAMES LOBBIES=-` lub `id:inicjator:n/max:ante:smallBet:minChips:maxDraw,...` | `INVALID_ID`, `UNKNOWN_PARAM` |
| `JOIN` | wymagane | `-` | `LOBBY` | `NAME` (token UTF-8 bez `:` `,` `=`, wym.); opcj.: `CHIPS` (int >= min) | `gX pY WELCOME GAME=gX PLAYER=pY CHIPS=...` + broadcast `LOBBY` | `GAME_NOT_FOUND`, `GAME_FULL`, `INVALID_PHASE`, `INSUFFICIENT_CHIPS`, `ALREADY_IN_GAME` |
| `START` | wymagane | wymagane | `LOBBY` (tylko inicjator) | brak | `OK ACTION=START`, prywatne `HAND` dla każdego gracza (5 kart Draw / 2 karty Hold'em), broadcast `TURN` | `UNAUTHORIZED`, `NOT_ENOUGH_PLAYERS`, `INVALID_PHASE`, `IMPERSONATION` |
| `CHECK` | wymagane | wymagane | Faza licytacji (`BET1`, `BET2`, `PRE_FLOP`, `FLOP`, `TURN`, `RIVER`; własna tura) | brak | `OK ACTION=CHECK`, broadcast `MOVE`, opcj. `BOARD`, następne `TURN` lub `SHOWDOWN`+`END` | `OUT_OF_TURN`, `INVALID_PHASE`, `INVALID_MOVE`, `IMPERSONATION` |
| `BET` | wymagane | wymagane | Faza licytacji (własna tura; `currentBet == 0`) | opcj. `AMOUNT` (int > 0; wyłącznie dla `NO_LIMIT`, brak = min-bet) | `OK ACTION=BET`, broadcast `MOVE`, opcj. `BOARD`, broadcast `TURN` lub `SHOWDOWN`+`END` | `OUT_OF_TURN`, `INVALID_PHASE`, `INVALID_MOVE`, `INSUFFICIENT_CHIPS`, `IMPERSONATION` |
| `CALL` | wymagane | wymagane | Faza licytacji (własna tura; `currentBet > currentRoundBet`) | brak *(dopłata wyliczana przez serwer; skrócony all-in w `NO_LIMIT`)* | `OK ACTION=CALL`, broadcast `MOVE`, opcj. `BOARD`, następne `TURN` lub `SHOWDOWN`+`END` | `OUT_OF_TURN`, `INVALID_PHASE`, `INVALID_MOVE`, `IMPERSONATION` |
| `RAISE` | wymagane | wymagane | Faza licytacji (własna tura; `currentBet > 0` i `< 3` podbicia w Fixed-Limit / brak limitu w No-Limit) | opcj. `AMOUNT` (int > `currentBet`; docelowy zakład „podbij DO” w `NO_LIMIT`, brak = min-raise) | `OK ACTION=RAISE`, broadcast `MOVE`, opcj. `BOARD`, broadcast `TURN` lub `SHOWDOWN`+`END` | `OUT_OF_TURN`, `INVALID_PHASE`, `INVALID_MOVE`, `INSUFFICIENT_CHIPS`, `IMPERSONATION` |
| `FOLD` | wymagane | wymagane | Faza licytacji (własna tura) | brak | `OK ACTION=FOLD`, broadcast `MOVE`, opcj. `BOARD`, następne `TURN` lub `END REASON=FOLD` | `OUT_OF_TURN`, `INVALID_PHASE`, `IMPERSONATION` |
| `DRAW` | wymagane | wymagane | `DRAW` (tylko `FIVE_CARD_DRAW`, własna tura) | `CARDS` (`-` lub lista intów po `,`, wym.) | `OK ACTION=DRAW`, prywatne `HAND` z nową ręką, broadcast `DRAW_DONE`, następne `TURN` | `OUT_OF_TURN`, `INVALID_PHASE`, `ILLEGAL_DRAW`, `INVALID_PARAM_VALUE`, `IMPERSONATION` |
| `STATUS` | wymagane | wymagane | Dowolna po dołączeniu (`LOBBY`..`END`) | brak | prywatne `STATE` z własną ręką odbiorcy | `GAME_NOT_FOUND`, `PLAYER_NOT_FOUND`, `IMPERSONATION` |
| `LEAVE` | wymagane | wymagane | Dowolna po dołączeniu (`LOBBY`..`END`) | brak | `OK ACTION=LEAVE`, zaktualizowane `LOBBY` lub `MOVE ACTION=LEAVE` + `TURN`/`END` | `GAME_NOT_FOUND`, `PLAYER_NOT_FOUND`, `IMPERSONATION` |
| `QUIT` | opcjonalne (`-` lub ID) | opcjonalne (`-` lub ID) | Dowolna | brak | `OK ACTION=QUIT` (+ efekt `LEAVE` jeśli gracz był w grze), zamknięcie kanału | `IMPERSONATION` |

---

## 5. Tabela komunikatów: Serwer → Klient

| Zdarzenie / odpowiedź | `GAME_ID` | `PLAYER_ID` | Odbiorcy | Parametry | Znaczenie |
| --- | --- | --- | --- | --- | --- |
| `WELCOME` | wymagane | wymagane | Właściciel połączenia | `GAME`, `PLAYER`, `CHIPS` | Potwierdzenie utworzenia lub dołączenia do gry i przydzielenia ID |
| `OK` | opcjonalne | opcjonalne | Nadawca żądania | `ACTION` | Potwierdzenie wykonania żądania (np. `START`, `BET`, `DRAW`, `LEAVE`, `QUIT`) |
| `ERR` | opcjonalne | opcjonalne | Nadawca żądania | `CODE` | Kontrolowany błąd składniowy, uprawnień lub reguł gry |
| `LOBBY` | wymagane | `-` | Wszyscy w grze | `VARIANT`, `LIMIT`, `PLAYERS` (`n/max`), `INITIATOR`, `ANTE`, `SMALL_BET`, `BIG_BET`, `MIN_CHIPS`, `MAX_DRAW`, `MEMBERS` (`id:name:chips,...`) | Aktualny stan poczekalni, wariant, struktura limitów i konfiguracja stołu |
| `GAMES` | `-` | `-` | Nadawca żądania `LIST` (oraz subskrybenci po zmianach w otwartych lobby) | `LOBBIES` (`-` lub lista `id:inicjator:n/max:ante:smallBet:minChips:maxDraw,...`) | Lista gier z otwartym lobby i wolnymi miejscami; po wysłaniu `LIST` klient spoza gry otrzymuje automatyczne aktualizacje push do czasu wejścia do stołu lub rozłączenia |
| `HAND` | wymagane | wymagane | **Wyłącznie właściciel ręki** | `CARDS` (`AS,10D,7H,7C,2S` lub `AS,KS`) | Prywatne rozdanie początkowe (5 kart Draw / 2 karty Hold'em) lub zaktualizowana ręka po `DRAW` |
| `BOARD` | wymagane | `-` | Wszyscy w grze | `PHASE` (`FLOP` \| `TURN` \| `RIVER`), `CARDS` (3..5 kodów po `,`) | Publiczne wyłożenie kart wspólnych na stole w Texas Hold'em (wysyłane przed `TURN` nowej ulicy lub przed `SHOWDOWN` przy all-in runoucie) |
| `TURN` | wymagane | `-` | Wszyscy w grze | `PLAYER`, `PHASE`, `POT`, `CURRENT_BET`, `CALL`, `STEP`, `RAISES_LEFT` (`-1` w `NO_LIMIT`) | Informacja o aktualnej fazie, puli, minimalnym kroku i graczu uprawnionym do ruchu |
| `MOVE` | wymagane | `-` | Wszyscy w grze | `PLAYER`, `ACTION`, `POT`, `CHIPS`, `CURRENT_BET` | Publiczne powiadomienie o wykonanym ruchu licytacji lub opuszczeniu gry |
| `DRAW_DONE` | wymagane | `-` | Wszyscy w grze | `PLAYER`, `COUNT` | Publiczna informacja o liczbie wymienionych kart (bez ujawniania kart) |
| `STATE` | wymagane | wymagane | **Wyłącznie pytający gracz** | `PHASE`, `TURN` (`id` lub `-`), `POT`, `CURRENT_BET`, `CALL`, `STEP`, `RAISES_LEFT`, `HAND` (karty odbiorcy lub `-`), `BOARD` (karty wspólne lub `-`), `PLAYERS` (`id:name:chips:ACTIVE\|ALL_IN\|FOLDED,...`) | Pełny stan publiczny stołu (z kartami wspólnymi i statusem `ALL_IN`) + prywatna ręka wyłącznie pytającego gracza |
| `SHOWDOWN` | wymagane | `-` | Wszyscy w grze | `PLAYER`, `CARDS`, `CATEGORY` | Ujawnienie kart i kategorii układu gracza uczestniczącego w wyłożeniu |
| `END` | wymagane | `-` | Wszyscy w grze | `REASON` (`SHOWDOWN` lub `FOLD`), `PAYOUTS` (`id:kwota,...`), `CHIPS` (`id:saldo,...`) | Zakończenie rozdania, wypłaty z puli i końcowe salda żetonów |

---

## 6. Kody błędów (`ERR CODE=...`)

### Błędy składniowe i transportowe (z `poker-common` — przed dotarciem do modelu)
* `SYNTAX_ERROR` — pusta linia, błędna liczba pól nagłówka, brak `=`, niepoprawny UTF-8 lub niedozwolone białe znaki.
* `UNKNOWN_ACTION` — nierozpoznana nazwa akcji.
* `INVALID_ID` — niedozwolony format `GAME_ID`/`PLAYER_ID` albo użycie/brak `-` niezgodne z kontraktem akcji.
* `MISSING_PARAM` — brak wymaganego parametru dla danej akcji.
* `UNKNOWN_PARAM` — parametr nieznany dla danej akcji.
* `DUPLICATE_PARAM` — wielokrotne podanie tego samego klucza w jednej wiadomości.
* `INVALID_PARAM_VALUE` — błędny typ wartości (np. tekst zamiast liczby całkowitej, zabroniony separator w `NAME` lub błędna lista indeksów w `DRAW`).
* `FRAME_TOO_LARGE` — przekroczono maksymalną długość ramki (`4096` B).

### Błędy sesji i domeny (z `poker-server` i `poker-model`)
* `IMPERSONATION` — próba wysłania ruchu z cudzym `PLAYER_ID` lub `GAME_ID` niezgodnym z powiązaniem połączenia.
* `ALREADY_IN_GAME` — próba `CREATE`/`JOIN`, gdy połączenie jest już przypisane do aktywnej gry.
* `GAME_NOT_FOUND` — nieznany identyfikator gry.
* Kody z `PokerException.ErrorCode`: `INVALID_CONFIG`, `INVALID_PHASE`, `OUT_OF_TURN`, `INVALID_MOVE`, `INSUFFICIENT_CHIPS`, `ILLEGAL_DRAW`, `UNAUTHORIZED`, `GAME_FULL`, `NOT_ENOUGH_PLAYERS`, `PLAYER_NOT_FOUND`, `DUPLICATE_PLAYER`.

---

## 7. Przykładowy przebieg sesji

```text
C1 -> S: - - CREATE PLAYERS=2 ANTE=10 SMALL_BET=10 NAME=Ala CHIPS=500
S -> C1: g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=500
S -> all: g1 - LOBBY VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=1/2 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=5 MEMBERS=p1:Ala:500

C2 -> S: g1 - JOIN NAME=Jan CHIPS=500
S -> C2: g1 p2 WELCOME GAME=g1 PLAYER=p2 CHIPS=500
S -> all: g1 - LOBBY VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=2/2 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=5 MEMBERS=p1:Ala:500,p2:Jan:500

C1 -> S: g1 p1 START
S -> C1: g1 p1 OK ACTION=START
S -> C1: g1 p1 HAND CARDS=AS,AD,7C,4S,3D
S -> C2: g1 p2 HAND CARDS=AH,KH,QH,7H,2C
S -> all: g1 - TURN PLAYER=p1 PHASE=BET1 POT=20 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=3

C1 -> S: g1 p1 BET
S -> C1: g1 p1 OK ACTION=BET
S -> all: g1 - MOVE PLAYER=p1 ACTION=BET POT=30 CHIPS=480 CURRENT_BET=10
S -> all: g1 - TURN PLAYER=p2 PHASE=BET1 POT=30 CURRENT_BET=10 CALL=10 STEP=10 RAISES_LEFT=3

C2 -> S: g1 p2 CALL
S -> C2: g1 p2 OK ACTION=CALL
S -> all: g1 - MOVE PLAYER=p2 ACTION=CALL POT=40 CHIPS=480 CURRENT_BET=10
S -> all: g1 - TURN PLAYER=p1 PHASE=DRAW POT=40 CURRENT_BET=0 CALL=0 STEP=0 RAISES_LEFT=0

C1 -> S: g1 p1 DRAW CARDS=3,4
S -> C1: g1 p1 OK ACTION=DRAW
S -> C1: g1 p1 HAND CARDS=AS,AD,7C,KD,9C
S -> all: g1 - DRAW_DONE PLAYER=p1 COUNT=2
S -> all: g1 - TURN PLAYER=p2 PHASE=DRAW POT=40 CURRENT_BET=0 CALL=0 STEP=0 RAISES_LEFT=0

C2 -> S: g1 p2 DRAW CARDS=-
S -> C2: g1 p2 OK ACTION=DRAW
S -> C2: g1 p2 HAND CARDS=AH,KH,QH,7H,2C
S -> all: g1 - DRAW_DONE PLAYER=p2 COUNT=0
S -> all: g1 - TURN PLAYER=p1 PHASE=BET2 POT=40 CURRENT_BET=0 CALL=0 STEP=20 RAISES_LEFT=3
```

### Przykład Texas Hold'em No-Limit (`VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT`)

```text
C1 -> S: - - CREATE NAME=Ala VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=2 SMALL_BET=10 CHIPS=200
S -> C1: g2 p1 WELCOME GAME=g2 PLAYER=p1 CHIPS=200
S -> all: g2 - LOBBY VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=1/2 INITIATOR=p1 ANTE=0 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=10 MAX_DRAW=0 MEMBERS=p1:Ala:200
...
C1 -> S: g2 p1 START
S -> C1: g2 p1 OK ACTION=START
S -> C1: g2 p1 HAND CARDS=AS,KS
S -> C2: g2 p2 HAND CARDS=QD,JC
S -> all: g2 - TURN PLAYER=p1 PHASE=PRE_FLOP POT=15 CURRENT_BET=10 CALL=5 STEP=10 RAISES_LEFT=-1
C1 -> S: g2 p1 RAISE AMOUNT=60
...
S -> all: g2 - BOARD PHASE=FLOP CARDS=QS,JS,10S
S -> all: g2 - TURN PLAYER=p1 PHASE=FLOP POT=120 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=-1
```
