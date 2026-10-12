# DrewList Web

Przeglądarkowy podgląd i zarządzanie zamówieniami z aplikacji **DrewList** (Android). To samo źródło danych – **Google Tasks** – więc zmiany widać na obu urządzeniach (aplikacja na telefonie synchronizuje się co minutę). Format danych (tytuł zadania, linie w notatkach: `Tel:`, `Adres:`, `Dostawa:`, `VIP…`, `Ostrzeżenie:`, `Dokument/NIP/Firma`, `Płatność:`, `Gwiazdka`, `Dodano/Zrealizowano`…) jest 1:1 z aplikacją – logika jest przeniesiona z `NotesFields.kt`, `TitleParts.kt`, `Assortment.kt`, `OrderGroups.kt`, `Settlement.kt`, `Capacity.kt`.

Statyczna strona (czysty JS, bez serwera i bez sekretów). Logowanie: Google Identity Services, dostęp tylko do Twoich zadań (zakres `tasks`). Token trzymany jest w pamięci karty (sessionStorage), ustawienia w localStorage tej przeglądarki.

![lista](docs/screenshots/desktop-lista.png)

## Co potrafi (v1)

- logowanie Google, wybór listy zadań (pamiętana w przeglądarce)
- lista zamówień z tym samym grupowaniem co w aplikacji: **★ Ważne** (na górze) → Zaległe → Dziś → Jutro → kolejne dni → **Bez terminu** (skrót „Bez terminu ↓”); osobno **Zrealizowane** (wg daty realizacji) i **Niezapłacone**
- etykiety na kafelku w kolejności: ⚠ ostrzeżenie → VIP (opis małymi literami, kolor) → dokument (PARAGON / FAKTURA • NIP) → cena własna → „+dostawa N zł” → pozostałe; ostrzeżenie dotknięciem się rozwija
- wyszukiwanie po nazwie/tytule, uwagach, numerze telefonu i adresie
- odhaczanie („Zrealizowane” dopisuje `Zrealizowano: dd.MM.yyyy HH:mm`), przywracanie, rezygnacja klienta, gwiazdka, „Zapłaci później” / „Zapłacone w biurze” / „Zapłacone”, usuwanie
- formularz dodawania/edycji ze wszystkimi polami: asortyment (Drewno / Palety / Ścinki / Inne), ilość, długość, **drobno / grubo rąbane**, palety suche/mokre, do 4 telefonów i do 4 adresów (pierwszy = podstawowy), termin z podglądem obłożenia dnia, uwagi, ostrzeżenie, VIP + opis + kolor, dokument + NIP (z walidacją sumy kontrolnej) + firma, cena własna, dostawa + auto (małe do 5 mp / duże do 10 mp, ostrzeżenie o przekroczeniu), płatność, rezygnacja
- po wpisaniu znanego numeru nowe zamówienie uzupełnia się z historii klienta (adres, VIP + opis + kolor, dokument/NIP, ostrzeżenie – tylko puste pola)
- historia klienta po numerze telefonu (⋮ → „Historia klienta”) z przyciskiem „Nowe zamówienie dla klienta”
- kalendarz miesiąca z kolorami obłożenia: zielony (< 50% limitu), pomarańczowy (≥ 50%), czerwony (≥ limit), szary (dzień wolny), kropka = święto; liczba w kratce = mp zaplanowane + zrealizowane tego dnia; po kliknięciu dnia lista zamówień, „+ Nowe”, oznaczenie dnia jako wolny/pracujący
- Kasa: duża kwota gotówki z dziś, mniejsza „razem między rozliczeniami” z rozbiciem na dni, kalkulator banknotów, podgląd i kopiowanie SMS-a z rozliczeniem (taki sam format jak w aplikacji), zaległości
- ciemny motyw (czerń, szare panele, pomarańczowy akcent), układ responsywny: komputer i telefon

## Ograniczenia (ważne)

| Temat | Jak jest |
|---|---|
| **Stan „Saszetka rozliczona”** | W aplikacji trzymany tylko na telefonie (SharedPreferences) – Google Tasks go nie zawiera. Kasa w przeglądarce liczy od **własnego punktu startu** (pole „Ostatnie rozliczenie”, zapisane tylko w tej przeglądarce; domyślnie ostatnie 7 dni). Kliknięcie „Saszetka rozliczona (tu)” **nie zeruje** licznika na telefonie i odwrotnie. Dlatego kwota „między rozliczeniami” może się różnić od telefonu, dopóki nie ustawisz tej samej daty/godziny. |
| **Ceny** | Ceny za mp (i palety, ścinki) są ustawieniami telefonu, nie ma ich w Google Tasks. Wpisz je w *Ustawienia → Ceny*, inaczej kwoty zamówień bez „Cena:” wyjdą jako 0 zł. |
| **Nazwy klientów** | Aplikacja bierze nazwy z kontaktów telefonu. W przeglądarce klient jest identyfikowany numerem telefonu (lub adresem). |
| **Ostrzeżenia z listy lokalnej** | W aplikacji ostrzeżenie żyje też w lokalnej bazie telefonu; tu widoczne jest to, co jest w notatce zadania (linia `Ostrzeżenie:`) – aplikacja zapisuje je tam zawsze. |
| **Dojazd / kilometry** | Wyliczanie dopłaty z zakresów km (geokodowanie + OSRM) nie jest w wersji web – kwotę dostawy wpisujesz ręcznie. |
| **Zrealizowane** | Pobierane z ostatnich 60 dni (jak synchronizacja w aplikacji; zmienisz w Ustawieniach). Starsze historie klienta mogą być niepełne. |
| **Statystyki, ekran połączeń, SMS-y, kopia zapasowa, samochody** | Funkcje tylko na telefonie. |
| **Równoległa edycja** | Brak scalania: ostatni zapis wygrywa (jak w aplikacji). Po edycji na telefonie kliknij ⟳. |

## Konfiguracja (jednorazowo): OAuth Client ID

Aplikacja na Androida używa klienta OAuth typu **Android**. Dla przeglądarki potrzebny jest dodatkowy klient typu **Aplikacja internetowa** w **tym samym projekcie Google Cloud** (Tasks API i ekran zgody są już skonfigurowane – patrz README aplikacji, kroki 1–5; w repozytorium nie ma numeru projektu, sprawdź go w konsoli, nazwa projektu to zwykle `ZamowieniaDzwonek`).

1. https://console.cloud.google.com → wybierz projekt aplikacji DrewList.
2. *Interfejsy API i usługi → Biblioteka* → upewnij się, że **Google Tasks API** jest włączone.
3. *Google Auth Platform / Ekran zgody OAuth*: Twoje konto Gmail musi być na liście **Użytkowników testowych** (tak jak dla aplikacji na telefonie). Zakres: `https://www.googleapis.com/auth/tasks`.
4. *Klienci (Clients) / Dane logowania → Utwórz klienta OAuth* → typ **Aplikacja internetowa**, nazwa np. `DrewList Web`.
5. **Autoryzowane źródła JavaScript** (Authorised JavaScript origins) – dodaj adres, spod którego otwierasz stronę, **bez ścieżki i bez ukośnika na końcu**, np.:
   - `http://localhost:8080` (uruchomienie lokalne)
   - `https://grzegorzmotak.github.io` (GitHub Pages, jeśli użyjesz)
   *Przekierowania (redirect URI) nie są potrzebne* – używany jest model tokenowy GIS.
6. Zapisz i skopiuj **Client ID** (`…apps.googleusercontent.com`). Client Secret **nie** jest potrzebny.
7. Wklej Client ID: albo w pliku `config.js` (`clientId: '…'`), albo przy pierwszym uruchomieniu na ekranie logowania (zapisze się w tej przeglądarce; potem *Ustawienia → Logowanie Google*).
8. Odczekaj kilka minut po zapisaniu w konsoli. Przy pierwszym logowaniu Google pokaże „Google nie zweryfikował tej aplikacji” → *Zaawansowane → Przejdź* (aplikacja w trybie testowym). Uwaga: w trybie testowym token odświeżania wygasa po 7 dniach – to dotyczy tylko ponownego logowania, dane zostają.

## Uruchomienie

**Lokalnie na komputerze** (najprostsze; `file://` nie zadziała – Google Sign-In wymaga http(s)):
```bash
cd web            # katalog z index.html
python3 -m http.server 8080
# otwórz http://localhost:8080
```
Na Windowsie: `py -m http.server 8080` albo `npx serve -l 8080`. Dodaj `http://localhost:8080` do autoryzowanych źródeł (krok 5).

**Z telefonu** w tej samej sieci możesz otworzyć `http://ADRES_KOMPUTERA:8080`, ale Google wymaga albo `localhost`, albo HTTPS z domeną – dlatego na telefon użyj hostingu z HTTPS (poniżej) albo samej aplikacji Android.

**Hosting HTTPS (opcjonalnie).** Strona nie zawiera żadnych sekretów ani danych (dane są w Twoim Google Tasks, dostęp tylko po zalogowaniu), więc może być publiczna. GitHub Pages dla *prywatnego* repozytorium wymaga płatnego planu (Pro/Team); na darmowym koncie Pages działa tylko z publicznych repozytoriów. Bezpieczna opcja: osobne publiczne repozytorium ze samymi plikami z tego katalogu (bez kodu aplikacji) albo Netlify / Cloudflare Pages. Pamiętaj dodać adres do autoryzowanych źródeł. Nawet na publicznej stronie nikt poza kontami z listy użytkowników testowych nie zaloguje się do Twojej aplikacji OAuth.

**Tryb demo** (bez logowania, dane przykładowe w pamięci): `http://localhost:8080/?demo=1`

## Testy

```bash
npm test          # node --test, TZ=Europe/Warsaw, bez zależności
```
`tests/core.test.js` zawiera przykłady z testów Androida (NotesFieldsTest, TitlePartsTest, SettlementTest, DocumentTest, DeliveryTest, MultiPhoneTest, OrderGroups, kalendarz) oraz test pełnego obiegu formularz → notatki → formularz (bezstratność, zgodność kolejności linii).

## Zgodność z aplikacją

- Zapisy robią `POST/PATCH/DELETE` na `tasks/v1/lists/{lista}/tasks` ze **samym** tytułem, notatkami, terminem (`RRRR-MM-DDT00:00:00.000Z`) i statusem – tak jak synchronizacja aplikacji. Przy przywracaniu zadania `completed` jest czyszczone.
- Szybkie akcje (gwiazdka, płatność, odhaczenie) zmieniają **tylko** odpowiednie linie w notatkach; pełna edycja w formularzu zapisuje notatki w kanonicznej kolejności (linie ukryte na początku, potem uwagi, na końcu `Dodano:`/`Zrealizowano:`), nieznane uwagi zostają.
- Godziny w `Dodano:` / `Zrealizowano:` / `Zapłacono:` są w czasie lokalnym przeglądarki (Europe/Warsaw).

## Struktura

```
index.html, config.js, css/style.css
js/core.js   – logika danych (parsowanie / serializacja / grupowanie / kasa / kalendarz), testowana
js/api.js    – Google Identity Services + Tasks REST
js/app.js    – interfejs
js/demo.js   – dane demo (?demo=1)
tests/       – testy node
docs/screenshots/ – zrzuty ekranu z trybu demo
```
