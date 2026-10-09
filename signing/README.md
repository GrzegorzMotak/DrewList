# Klucz podpisu DrewList (zaszyfrowany)

Plik `drewlist-keystore.enc` to zaszyfrowany `debug.keystore` (PKCS12), którym podpisywane są wszystkie wersje APK.
Hasło szyfrowania NIE jest w repozytorium.

- Typ: PKCS12, alias: `androiddebugkey`
- Hasło magazynu i klucza: `android`
- SHA-1 certyfikatu: 2F:BB:E8:52:46:A8:2F:82:31:4D:5A:B2:56:EE:89:11:67:64:9D:75

Odszyfrowanie:

    openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -in signing/drewlist-keystore.enc -out debug.keystore

Weryfikacja: `keytool -list -v -keystore debug.keystore -storepass android` (SHA-1 jak wyżej).
Nigdy nie commituj odszyfrowanego pliku.
