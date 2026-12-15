# Reguły gry — 5-Card Draw oraz Texas Hold'em (Fixed-Limit & No-Limit)

Dokument określa jednoznaczny kontrakt reguł realizowanych przez silnik `poker-model` (polimorficzne warianty za wspólnym interfejsem `PokerGame` oraz ortogonalna strategia licytacji `BettingRules`) oraz serwer `poker-server`.

## 1. Źródła zasad i uzgodnione założenia

Implementacja obsługuje dwa klasyczne warianty pokera w obu strukturach limitów (**Fixed-Limit** i **No-Limit**):
- **5-Card Draw** (`FIVE_CARD_DRAW`): https://pl.wikipedia.org/wiki/Poker_pi%C4%99ciokartowy_dobierany
- **Texas Hold'em** (`TEXAS_HOLDEM`): https://pl.wikipedia.org/wiki/Texas_Hold%E2%80%99em
- Zasady licytacji *Fixed-Limit* i *No-Limit*: https://pokerqz.com/pl/tools/glossary/fixed-limit

**Dwie struktury licytacji (`BettingLimit`):**
- **`FIXED_LIMIT` (domyślna):** stałe kroki zakładów (`smallBet`/`bigBet`), maks. 3 podbicia w rundzie oraz wymóg minimalnej liczby żetonów na wejściu (`minRequiredChips`) pokrywający maksymalny koszt całego rozdania (brak all-in i pul bocznych).
- **`NO_LIMIT`:** dowolne kwoty zakładów i podbić aż po cały stack (`all-in`), brak limitu podbić w rundzie, skrócone wejścia `all-in`, automatyczny runout pozostałych kart przy `<= 1` graczu z żetonami oraz wielostronne pule boczne (*side pots*).

## 2. Talia i karty

- Standardowa talia **52 unikatowych kart** (13 rang: `2..10, J, Q, K, A` × 4 kolory: `C, D, H, S`), bez jokerów.
- Talia jest autorytatywna i przetrzymywana wyłącznie po stronie serwera (tasowana przy użyciu `SecureRandom`).
- Klasa `Card` definiuje pełny techniczny porządek `Comparable<Card>` (ranga, następnie kolor) wyłącznie do sortowania kolekcji; kolor nigdy nie służy do rozstrzygania remisów pokerowych.

## 3. Kategorie układów, rola asa i kickery

Rozpoznawane jest 10 standardowych kategorii układów (od najsłabszego do najsilniejszego):

1. `HIGH_CARD` — wysoka karta (porównywane kolejno 5 kart malejąco)
2. `ONE_PAIR` — jedna para (ranga pary, następnie 3 kickery malejąco)
3. `TWO_PAIR` — dwie pary (wyższa para, niższa para, kicker)
4. `THREE_OF_A_KIND` — trójka (ranga trójki, 2 kickery malejąco)
5. `STRAIGHT` — strit (najwyższa karta strita)
6. `FLUSH` — kolor (5 kart malejąco)
7. `FULL_HOUSE` — full (najpierw ranga trójki, potem pary)
8. `FOUR_OF_A_KIND` — kareta (ranga karety, kicker)
9. `STRAIGHT_FLUSH` — poker (najwyższa karta pokera)
10. `ROYAL_FLUSH` — poker królewski (`A-K-Q-J-T` w jednym kolorze)

**Rola asa i sekwencje:**
- As działa jako najwyższa karta (`A > K > ... > 2`), w tym w stricie `A-K-Q-J-10`.
- As działa jako karta niska w najniższym stricie (*wheel*) `A-2-3-4-5`, gdzie najwyższą kartą strita jest `5` (przegrywa z `2-3-4-5-6`).
- Sekwencje zawijane (np. `Q-K-A-2-3`, `K-A-2-3-4`) **nie są stritem**.
- Kolor nigdy nie rozstrzyga remisów między układami o tej samej kategorii i identycznych rangach.

## 4. Liczba graczy, cykl gry i fazy

- Każda gra obsługuje **2–4 graczy** (docelowa liczba ustalana parametrem uruchomienia serwera, z możliwością zmiany w `CREATE PLAYERS=...`; nie zmienia się po starcie gry).
- Jedna gra odpowiada **jednemu pełnemu rozdaniu**, po czym w tym samym procesie serwera można utworzyć kolejną grę (bez restartu i bez pozostałości stanu).
- Realne fazy maszyny stanów:
  ```text
  LOBBY --(START: ante + rozdanie 5 kart)--> BET1 --> DRAW --> BET2 --(showdown + payout)--> END
  ```
- **Zakończenie przez pasy:** jeśli w trakcie `BET1`, `DRAW` lub `BET2` w grze pozostanie dokładnie 1 niepasujący gracz, gra natychmiast przyznaje mu całą pulę i przechodzi do `END` z powodem `FOLD` — **bez `SHOWDOWN` i bez ujawniania kart zwycięzcy**.

## 5. Ante, minimalne żetony i licytacja (Fixed-Limit)

- Parametry gry (`GameConfig`): `expectedPlayers` (`2..4`), `ante > 0`, `smallBet > 0`, `bigBet = 2 * smallBet`, `maxDraw` (`1..5`, domyślnie `5`), `startingChips` (domyślne żetony startowe dla graczy, którzy nie zadeklarują własnej kwoty).
- Domyślne wartości przykładowe: `ante = 10`, `smallBet = 10`, `bigBet = 20`, `startingChips = 1000`, `defaultPlayers = 3`.
- **Limit zakładów w rundzie (*cap*):** w każdej rundzie licytacji (`BET1` oraz `BET2`) dozwolone jest maksymalnie **1 otwarcie (`BET`) oraz 3 przebicia (`RAISE`)** — łącznie maks. 4 kroki stawki w rundzie.
- **Minimalna liczba żetonów gracza:**
  ```text
  minRequiredChips = ante + 4 * smallBet + 4 * bigBet = ante + 12 * smallBet
  ```
  *(np. dla `ante = 10, smallBet = 10, bigBet = 20` minimum wynosi `130` żetonów).*
  - Konfiguracja z `startingChips < minRequiredChips` jest odrzucana błędem `INVALID_CONFIG`.
  - Dołączenie gracza deklarującego `chips < minRequiredChips` jest odrzucane błędem `INSUFFICIENT_CHIPS`.
- Przy `START` każdy gracz wpłaca obowiązkowe `ante` do puli (ante nie wlicza się do bieżącego zakładu rundy `BET1`).
- Stały krok licytacji wynosi `smallBet` w fazie `BET1` oraz `bigBet` w fazie `BET2`.
- Dozwolone akcje w turze licytacji (wszystkie bezparametrowe — kwoty wylicza autorytatywnie serwer):
  - `CHECK`: gdy `currentBet == currentRoundBet`.
  - `BET`: gdy `currentBet == 0`; otwiera licytację stawką równą bieżącemu krokowi rundy (`smallBet` w `BET1`, `bigBet` w `BET2`) i otwiera kolejkę dla pozostałych aktywnych graczy.
  - `CALL`: gdy `currentBet > currentRoundBet`; dopłaca dokładnie `currentBet - currentRoundBet`.
  - `RAISE`: gdy `currentBet > 0` oraz liczba dotychczasowych podbić w rundzie `< 3`; podnosi `currentBet` o krok rundy (`smallBet` lub `bigBet`), zwiększa licznik podbić i otwiera kolejkę dla pozostałych aktywnych graczy. Próba 4. podbicia w tej samej rundzie jest odrzucana błędem `INVALID_MOVE`.
  - `FOLD`: rezygnacja z udziału w puli.

## 6. Wymiana kart (`DRAW`)

- W fazie `DRAW` każdy niepasujący gracz w kolejności miejsc przy stole wymienia od **0 do `maxDraw` kart** (domyślnie `maxDraw = 5`).
- Indeksy muszą należeć do `0..4` i być unikatowe; błędne lub zdublowane indeksy odrzucają cały ruch bez częściowej wymiany.
- Odrzucone karty trafiają na stos odrzuconych (`discardPile`) i **nie wracają do talii** w bieżącym rozdaniu (dla maks. 4 graczy: 20 rozdanych + maks. 20 dobranych = 40 ≤ 52 kart).

## 7. Rozliczenie puli, remisy i niezmiennik żetonów

- Na `SHOWDOWN` oceniane i ujawniane są wyłącznie karty graczy, którzy nie spasowali (karty graczy po `FOLD` pozostają ukryte).
- Cała pula `pot` trafia do gracza z najwyższą `HandValue` spośród niepasujących graczy.
- Przy remisie `k` graczy pula dzielona jest równo (`pot / k`), a ewentualna niepodzielna reszta (`pot % k`) przyznawana jest po 1 żetonie remisującym zwycięzcom w kolejności miejsc przy stole (kolejność dołączenia).
- Suma żetonów wszystkich graczy oraz puli pozostaje ściśle stała przez całe rozdanie (`sum(initialChips) == sum(finalChips)`).

## 8. Polityka opuszczenia i rozłączenia (`LEAVE`, `QUIT`, utrata połączenia)

- W fazie `LOBBY`: gracz jest usuwany z pokoju; jeśli wyszedł inicjator pokoju, rolę przejmuje kolejny gracz (puste lobby jest usuwane).
- W aktywnym rozdaniu (`BET1`, `DRAW`, `BET2` lub `PRE_FLOP`, `FLOP`, `TURN`, `RIVER`): gracz otrzymuje automatyczny `FOLD`. Jeśli pozostał jeden aktywny gracz, wygrywa całą pulę bez `SHOWDOWN` i rozdanie kończy się w `END`; w przeciwnym razie, jeśli rozłączony gracz miał turę, tura przechodzi na kolejnego gracza lub do następnej fazy (w Texas Hold'em z ewentualnym wyłożeniem kolejnej karty wspólnej).
- W fazie `END`: rozłączenie nie modyfikuje wyniku zakończonego rozdania.

## 9. Wariant Texas Hold'em (Fixed-Limit)

- **Karty i fazy:** każdy gracz otrzymuje **2 prywatne karty własne** (*hole cards*), a na stół trafia do **5 kart wspólnych** (*community cards*):
  ```text
  LOBBY --(START: SB/BB + 2 karty własne)--> PRE_FLOP --(3 karty)--> FLOP --(1 karta)--> TURN --(1 karta)--> RIVER --(showdown 5 z 7 + payout)--> END
  ```
- **Brak wymiany kart:** w wariancie `TEXAS_HOLDEM` nie istnieje faza `DRAW` (`maxDraw = 0`, wywołanie `DRAW` zwraca `INVALID_PHASE`).
- **Blindy i kolejność akcji:**
  - Przy `START` gracz na miejscu `0` wpłaca **Small Blind** (`max(1, smallBet / 2)`), a gracz na miejscu `1` wpłaca **Big Blind** (`smallBet`). Obie wpłaty liczą się do zakładu w rundzie `PRE_FLOP` (`currentBet = bigBlind`, `raisesInRound = 0`).
  - W `PRE_FLOP` jako pierwszy działa gracz pod indeksem `2 % liczbaGraczy` (dla 2 graczy: miejsce `0` / SB; dla 3–4 graczy: miejsce `2` / UTG), dzięki czemu Big Blind zachowuje opcję `CHECK` lub `RAISE`, jeśli wszyscy wyrównali do BB.
  - W rundach `FLOP`, `TURN` i `RIVER` licytacja startuje od `currentBet = 0` i pierwszego niepasującego gracza od miejsca `0`.
- **Stawki i minimalne żetony:**
  - Stały krok licytacji wynosi `smallBet` w `PRE_FLOP` i `FLOP` oraz `bigBet = 2 * smallBet` w `TURN` i `RIVER` (limit 3 podbić w każdej z 4 rund).
  - Domyślne `ante = 0` (dopuszczalne `ante >= 0`). Minimalna liczba żetonów na wejście pokrywa wszystkie 4 rundy × 4 kroki stawki:
    ```text
    minRequiredChips = ante + 4 * smallBet + 4 * smallBet + 4 * bigBet + 4 * bigBet = ante + 24 * smallBet
    ```
    *(np. dla `smallBet = 10, ante = 0` minimum wynosi `240` żetonów).*
- **Showdown:** każdy niepasujący gracz oceniany jest według **najlepszej 5-kartowej kombinacji spośród 7 dostępnych kart** (2 własne + 5 wspólnych) metodą `HandEvaluator.evaluateBestFive(...)`. Pozostałe zasady (kategorie, rola asa, podział puli z odd-chip, niezmiennik żetonów, wygrana przez pas bez `SHOWDOWN`) są identyczne jak w 5-Card Draw.

## 10. Struktura No-Limit (`BettingLimit.NO_LIMIT`), All-In i pule boczne

Tryb `NO_LIMIT` jest niezależny od wariantu — działa zarówno dla **Texas Hold'em**, jak i **5-Card Draw** (wzorzec Strategy: `BettingRules` -> `FixedLimitRules` / `NoLimitRules`):

- **Minimalne żetony na wejściu:** `minRequiredChips = ante + smallBet` (wystarczy na pokrycie przymusowych ante/blindów; gracze mogą wchodzić z różnymi stackami).
- **Minimalny zakład i podbicie:**
  - `BET AMOUNT=X`: wymaga `X >= smallBet` (chyba że gracz wchodzi `all-in` za całość pozostałych żetonów). Brak parametru `AMOUNT` wykonuje minimalny zakład (`min(smallBet, chips)`).
  - `RAISE AMOUNT=X` (**„podbij DO X”**): wymaga `X >= currentBet + minRaiseIncrement` (chyba że gracz wchodzi `all-in` za całość `currentRoundBet + chips`). Po każdym podbiciu minimalny krok kolejnego podbicia wynosi `max(minRaiseIncrement, X - currentBet)`.
  - Liczba podbić w rundzie jest nieograniczona (`RAISES_LEFT = -1`).
- **Skrócone `CALL` (all-in):** gdy gracz ma mniej żetonów niż `currentBet - currentRoundBet`, `CALL` dokłada całość pozostałych żetonów i ustawia stan `ALL_IN` (`chips == 0`, `!folded`).
- **Auto-runout:** jeżeli po zamknięciu rundy licytacji żetony (`> 0`) posiada `<= 1` niepasujący gracz, kolejne rundy licytacji są pomijane automatycznie (w Texas Hold'em wykładane są pozostałe karty wspólne `FLOP -> TURN -> RIVER -> SHOWDOWN`; w 5-Card Draw gracze nadal wykonują bezpłatną wymianę `DRAW`, a pomijane jest `BET2`).
- **Pule boczne (`SidePotCalculator`):** podczas `SHOWDOWN` łączna pula dzielona jest na pulę główną i pule boczne na podstawie całkowitego wkładu każdego gracza (`totalCommitted`). Każda pula rozstrzygana jest wyłącznie wśród niepasujących graczy, którzy włożyli co najmniej jej poziom; niesprawdzona nadwyżka wraca automatycznie do jej właściciela, a niezmiennik sumy żetonów (`sum(initialChips) == sum(finalChips)`) jest zawsze zachowany.
