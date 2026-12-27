# Kávovar

Aplikácia pre Android na skúšanie displeja Šálkomer, ktorý počíta kávy z kancelárskeho kávovaru.

- **Simulátor:** hrá, že je kávovar. Displej dostáva po Bluetooth rovnaké hodnoty, aké by poslal senzor vibrácií.
- **Senzor:** telefón položený na skutočnom kávovare meria chvenie vlastným snímačom a správa sa ako budúci bezdrôtový senzor.

Aplikácia nemá povolenie na internet a nič nikam neodosiela, len displeju po Bluetooth.

## Zostavenie
GitHub Actions pri každej zmene vo vetve `main` zostaví nepodpísaný súbor (Actions, posledný beh, Artifacts). Miestne: `android/zostav.sh <číslo>` s nainštalovaným Android SDK.

Písmo Barlow je pod licenciou SIL OFL, pozri `pismo/OFL.txt`. Zvuky sú vlastné nahrávky.
