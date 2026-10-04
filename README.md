# DrewList (dawniej „Zamówienia Dzwonek”)

Aplikacja Android (Kotlin, Compose) pokazująca zamówienia (Google Tasks) klienta nad ekranem połączenia przychodzącego.

Pakiet: `pl.motak.zamowienia` · minSdk 29 · targetSdk 35

## Konfiguracja Google Cloud (jednorazowo)
1. https://console.cloud.google.com → wybierz projekt (u góry) → **Nowy projekt**, nazwa np. `ZamowieniaDzwonek` → Utwórz.
2. **Interfejsy API i usługi → Biblioteka** → wyszukaj **Google Tasks API** → **Włącz**.
3. **Interfejsy API i usługi → Ekran zgody OAuth** (Google Auth Platform) → Rozpocznij:
   nazwa aplikacji `DrewList`, e-mail pomocy = Twój Gmail, Odbiorcy: **Zewnętrzni**, kontakt = Twój Gmail → Utwórz.
4. **Odbiorcy (Audience) → Użytkownicy testowi → Dodaj użytkowników** → wpisz swój Gmail (konto, na którym są zadania) → Zapisz.
5. (Opcjonalnie) **Dostęp do danych → Dodaj zakresy** → `.../auth/tasks`.
6. **Klienci (Clients) / Dane logowania → Utwórz klienta OAuth** → typ **Android**:
   - Nazwa pakietu: `pl.motak.zamowienia`
   - Odcisk SHA-1: (debug) patrz raport / `keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android`
   → Utwórz. (Plik JSON nie jest potrzebny.)
7. Odczekaj kilka minut, uruchom aplikację → Ustawienia → **Zaloguj przez Google** → wybierz konto → przy ekranie
   „Google nie zweryfikował tej aplikacji” kliknij **Kontynuuj** → zezwól na dostęp do Zadań.

## Uprawnienia na telefonie (Ustawienia w aplikacji)
1. Rola aplikacji do identyfikacji/filtrowania połączeń (nie blokuje połączeń).
2. Wyświetlanie nad innymi aplikacjami.
3. Kontakty (bez tego numery zapisane w kontaktach nie trafiają do CallScreeningService).
4. Telefon + rejestr połączeń (zapasowe wykrywanie numeru i wykrywanie końca rozmowy).
5. Powiadomienia (fallback).
6. Bateria: bez ograniczeń.
