package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.List;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Wspólny, polimorficzny kontrakt autorytatywnego silnika pojedynczego rozdania pokera.
 *
 * <p>Warstwa serwera ({@code TableEngine}) współpracuje wyłącznie z tym interfejsem, nie znając
 * konkretnej implementacji wariantu ({@link FiveCardDrawGame}, {@link TexasHoldemGame}), tworzonej
 * przez {@link PokerGameFactory}.
 */
public interface PokerGame {

    /**
     * Zwraca wariant gry realizowany przez tę instancję.
     *
     * @return wariant pokera
     */
    PokerVariant getVariant();

    /**
     * Zwraca strukturę limitów licytacji tej gry ({@link BettingLimit#FIXED_LIMIT} lub {@link BettingLimit#NO_LIMIT}).
     *
     * @return struktura limitów licytacji
     */
    default BettingLimit getBettingLimit() {
        return getConfig().bettingLimit();
    }

    /**
     * Zwraca niezmienną konfigurację stołu.
     *
     * @return konfiguracja gry
     */
    GameConfig getConfig();

    /**
     * Zwraca bieżącą fazę rozdania.
     *
     * @return aktualna faza
     */
    GamePhase getPhase();

    /**
     * Zwraca identyfikator inicjatora pokoju lub {@code null}, gdy lobby jest puste.
     *
     * @return identyfikator inicjatora albo {@code null}
     */
    String getInitiatorId();

    /**
     * Zwraca identyfikator gracza mającego aktualnie turę lub {@code null} w fazach {@code LOBBY}/{@code END}.
     *
     * @return identyfikator gracza w turze albo {@code null}
     */
    String getCurrentTurnPlayerId();

    /**
     * Zwraca bieżącą wartość puli rozdania.
     *
     * @return pula żetonów
     */
    int getPot();

    /**
     * Zwraca najwyższą stawkę w bieżącej rundzie licytacji.
     *
     * @return bieżący zakład rundy
     */
    int getCurrentBet();

    /**
     * Zwraca liczbę wykonanych podbić w bieżącej rundzie licytacji.
     *
     * @return liczba podbić w rundzie
     */
    int getRaisesInRound();

    /**
     * Zwraca minimalny zakład lub minimalny krok podbicia dla bieżącej fazy licytacji albo {@code 0} poza licytacją.
     *
     * @return krok zakładu / minimalny krok podbicia w bieżącej fazie
     */
    int getRoundBetStep();

    /**
     * Zwraca liczbę pozostałych dozwolonych podbić w bieżącej rundzie licytacji
     * ({@code 0..3} w Fixed-Limit, {@link BettingRules#UNLIMITED_RAISES} w No-Limit lub {@code 0} poza licytacją).
     *
     * @return pozostałe podbicia, {@code -1} dla braku limitu lub {@code 0} poza licytacją
     */
    int getRemainingRaises();

    /**
     * Zwraca kwotę dopłaty potrzebną do wyrównania ({@code CALL}) przez gracza w bieżącej turze.
     *
     * @param playerId identyfikator gracza
     * @return kwota do wyrównania ({@code >= 0})
     */
    int getCallAmount(String playerId);

    /**
     * Zwraca niemodyfikowalną listę graczy w kolejności miejsc przy stole.
     *
     * @return lista graczy
     */
    List<Player> getPlayers();

    /**
     * Zwraca gracza o podanym identyfikatorze lub rzuca {@link PokerException}.
     *
     * @param playerId identyfikator gracza
     * @return obiekt gracza
     */
    Player getPlayer(String playerId);

    /**
     * Zwraca niemodyfikowalną listę widocznych kart wspólnych na stole (pusta w 5-Card Draw
     * oraz przed fazą {@code FLOP} w Texas Hold'em; 3, 4 lub 5 kart po wyłożeniu).
     *
     * @return widoczne karty wspólne
     */
    default List<Card> getCommunityCards() {
        return List.of();
    }

    /**
     * Zwraca niemodyfikowalną migawkę stosu kart odrzuconych podczas wymiany (pusta w wariantach bez wymiany).
     *
     * @return odrzucone karty
     */
    default List<Card> getDiscardPile() {
        return List.of();
    }

    /**
     * Zwraca liczbę kart pozostałych w autorytatywnej talii gry.
     *
     * @return liczba pozostałych kart
     */
    int getRemainingDeckSize();

    /**
     * Zwraca wynik zakończonego rozdania lub {@code null} przed fazą {@link GamePhase#END}.
     *
     * @return wynik rozdania albo {@code null}
     */
    HandResult getResult();

    /**
     * Dodaje gracza do lobby z domyślną liczbą żetonów z konfiguracji.
     *
     * @param playerId unikalny identyfikator gracza
     * @param name nazwa wyświetlana gracza
     * @return utworzony gracz
     */
    Player addPlayer(String playerId, String name);

    /**
     * Dodaje gracza do lobby z jawnie zadeklarowaną liczbą żetonów startowych.
     *
     * @param playerId unikalny identyfikator gracza
     * @param name nazwa wyświetlana gracza
     * @param declaredChips zadeklarowana liczba żetonów ({@code >= config.minRequiredChips()})
     * @return utworzony gracz
     */
    Player addPlayer(String playerId, String name, int declaredChips);

    /**
     * Rozpoczyna rozdanie z fazy {@link GamePhase#LOBBY}.
     *
     * @param requesterId identyfikator inicjatora gry
     */
    void start(String requesterId);

    /**
     * Wykonuje czekanie ({@code CHECK}) w fazie licytacji.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    void check(String playerId);

    /**
     * Otwiera licytację domyślnym zakładem bieżącej rundy ({@code BET}): stały krok w Fixed-Limit
     * albo minimalny zakład (lub all-in) w No-Limit.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    void bet(String playerId);

    /**
     * Otwiera licytację jawną kwotą ({@code BET AMOUNT=...}) w trybie {@link BettingLimit#NO_LIMIT}.
     * W trybie Fixed-Limit rzuca {@link PokerException} z kodem {@link ErrorCode#INVALID_MOVE}.
     *
     * @param playerId identyfikator aktywnego gracza
     * @param amount kwota zakładu ({@code >= minBet} lub pełny stack przy all-in)
     */
    void bet(String playerId, int amount);

    /**
     * Wyrównuje aktualną stawkę ({@code CALL}) w bieżącej rundzie licytacji (w No-Limit przy mniejszym
     * stacku wykonuje automatyczny skrócony {@code all-in}).
     *
     * @param playerId identyfikator aktywnego gracza
     */
    void call(String playerId);

    /**
     * Podbija stawkę o domyślny krok bieżącej rundy ({@code RAISE}): stały krok w Fixed-Limit
     * albo minimalne podbicie (lub all-in) w No-Limit.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    void raise(String playerId);

    /**
     * Podbija stawkę do wskazanej docelowej kwoty w rundzie ({@code RAISE AMOUNT=...} — „podbij DO”)
     * w trybie {@link BettingLimit#NO_LIMIT}.
     *
     * @param playerId identyfikator aktywnego gracza
     * @param targetBet docelowy poziom {@code currentBet} po podbiciu
     */
    void raise(String playerId, int targetBet);

    /**
     * Pasuje bieżące rozdanie ({@code FOLD}).
     *
     * @param playerId identyfikator aktywnego gracza
     */
    void fold(String playerId);

    /**
     * Wymienia wskazane karty z ręki w wariantach obsługujących fazę {@link GamePhase#DRAW}.
     * W wariantach bez wymiany (np. Texas Hold'em) rzuca {@link PokerException} z kodem {@link ErrorCode#INVALID_PHASE}.
     *
     * @param playerId identyfikator aktywnego gracza
     * @param discardIndices lista unikalnych indeksów wymienianych kart
     * @return liczba wymienionych kart
     */
    default int draw(String playerId, List<Integer> discardIndices) {
        throw new PokerException(ErrorCode.INVALID_PHASE,
                "Wariant " + getVariant() + " nie obsługuje wymiany kart (DRAW)");
    }

    /**
     * Obsługuje dobrowolne opuszczenie gry lub rozłączenie sieciowe gracza.
     *
     * @param playerId identyfikator gracza
     */
    void leaveOrDisconnect(String playerId);
}
