# Datenschutzerklärung

Stand: 9. Dezember 2026

Diese Erklärung beschreibt, was mit deinen Daten passiert, wenn du naice-notes.com besuchst und
Naice Notes nutzt, als Web-App oder als Android-App. Es gibt sie auch auf Englisch; bei Abweichungen
gilt die deutsche Fassung.

## Das Wichtigste in Kürze

- Naice Notes ist eine kostenlose Notiz-App, die nur auf Einladung nutzbar ist und von einer
  Privatperson betrieben wird. Website und Apps haben keine Werbung, keine Analyse-Tools, kein
  Tracking und keine Cookies.
- Deine Notizen liegen auf deinem Gerät und werden über eine Datenbank in Frankfurt am Main
  synchronisiert.
- Wenn du ein Rezept scannst oder eine Sprachnotiz aufnimmst, geht das Foto bzw. die Aufnahme an
  ein KI-Modell und zurück, eine Sprachnotiz zusammen mit deinen Listen. Nichts davon wird
  gespeichert oder zum Training verwendet.
- Enthält eine Notiz einen Link, ruft die Android-App die Seite von deinem Handy aus ab, um Titel
  und Bild anzuzeigen. Die verlinkte Website sieht dabei deine IP-Adresse, wie wenn du den Link
  selbst öffnest.
- Wenn du eine Liste teilst, sehen die Mitglieder ihren Inhalt und deine E-Mail-Adresse.
- Du kannst dein Konto jederzeit in der App löschen und jederzeit Auskunft, eine Kopie oder die
  Löschung deiner Daten verlangen.

## 1. Verantwortlicher

Verantwortlich im Sinne der Datenschutz-Grundverordnung (DSGVO) ist:

{{name}}\
{{street}}, {{postcode}} {{city}}, Deutschland\
E-Mail: {{email}}

Ich bin nicht verpflichtet, einen Datenschutzbeauftragten zu benennen. Bei allen Fragen zu deinen
Daten schreib mir an die oben genannte Adresse.

## 2. Besuch der Website und der App

Website und Web-App werden über Cloudflare, Inc. (101 Townsend St, San Francisco, CA 94107, USA)
ausgeliefert. Bei jedem Abruf verarbeitet Cloudflare technische Daten, die dein Browser automatisch
sendet: IP-Adresse, Datum und Uhrzeit, die aufgerufene Adresse, die verweisende Seite, Browser und
Betriebssystem. Das ist nötig, um die Seiten auszuliefern, sie sicher zu betreiben und Angriffe
abzuwehren.

- **Rechtsgrundlage:** Art. 6 Abs. 1 lit. f DSGVO. Mein berechtigtes Interesse ist ein sicherer,
  funktionierender Webauftritt.
- **Speicherdauer:** Cloudflare speichert diese Daten nur kurz für Sicherheit und Betrieb. Ich
  werte sie nicht aus und führe sie nicht mit anderen Daten zusammen.
- Mit Cloudflare besteht ein Vertrag zur Auftragsverarbeitung. Cloudflare ist nach dem
  EU-US Data Privacy Framework zertifiziert (Art. 45 DSGVO).

Die Website lädt keine Schriften, Skripte oder Bilder von Dritten. Die einzige Ausnahme gibt es in
der App: Das Vorschaubild eines Links kommt von der verlinkten Website (Abschnitt 9).

**Die Android-App** wird von GitHub heruntergeladen (GitHub, Inc., 88 Colin P. Kelly Jr. Street,
San Francisco, CA 94107, USA). GitHub verarbeitet die Daten des Downloads, etwa deine IP-Adresse, in
eigener Verantwortung und nach seiner eigenen Datenschutzerklärung; ich erhalte davon nichts. Nach
der Installation verbindet sich die App direkt mit der Datenbank (Abschnitt 5).

## 3. Speicherung auf deinem Gerät

Die Web-App speichert im lokalen Speicher deines Browsers (localStorage und IndexedDB), die
Android-App in ihrem eigenen App-Speicher, den andere Apps nicht lesen können:

- deine Anmeldesitzung, damit du angemeldet bleibst,
- eine Kopie deiner Listen und Notizen, damit die App offline funktioniert,
- noch nicht synchronisierte Änderungen,
- Anzeigeeinstellungen, etwa die zuletzt geöffnete Liste.

Diese Speicherung ist unbedingt erforderlich, um die von dir gewünschte App bereitzustellen
(§ 25 Abs. 2 Nr. 2 TDDDG), und braucht daher keine Einwilligung. Nichts davon dient Tracking oder
Werbung. Beim Abmelden werden die Sitzung und die lokale Kopie deiner Notizen vom Gerät gelöscht.

Wenn du das Android-Widget hinzufügst, zeigt es die Notizen einer Liste auf deinem Startbildschirm.
Ist in den Einstellungen deines Handys die Sicherung eingeschaltet, kann Android die Notizen der App
in deine Sicherung bei Google oder in die Übertragung auf ein neues Handy aufnehmen; für diese
Sicherung gelten die Bedingungen von Google. Die Anmeldesitzung ist nie enthalten.

## 4. Konto und Anmeldung

Naice Notes hat keine Passwörter. Du gibst deine E-Mail-Adresse ein und tippst den sechsstelligen
Code ein, den ich dir schicke. Dafür verarbeite ich deine E-Mail-Adresse, den Zeitpunkt der
Registrierung und der Anmeldungen sowie die IP-Adresse der Anfrage (zum Schutz vor Missbrauch).
Ein Konto anlegen können nur eingeladene Adressen: weil jemand eine Liste mit ihnen geteilt hat,
oder über einen persönlichen Einladungslink (Abschnitt 6).

- **Rechtsgrundlage:** Art. 6 Abs. 1 lit. b DSGVO (Bereitstellung der App, für die du dich
  angemeldet hast), für die IP-Adresse Art. 6 Abs. 1 lit. f DSGVO (Schutz vor Missbrauch).
- **Dienstleister:** Die Konten verwaltet Supabase Pte. Ltd. (Singapur), siehe Abschnitt 5.
- **E-Mails:** Anmeldecodes und Einladungen versendet Brevo (Sendinblue SAS, 17 rue Salneuve,
  75017 Paris, Frankreich). Brevo verarbeitet dafür die Empfängeradresse, den Inhalt der E-Mail und
  Zustellinformationen auf Servern in der EU. Mit Brevo besteht ein Vertrag zur
  Auftragsverarbeitung. Soweit Unternehmen der Brevo-Gruppe außerhalb der EU (Indien, USA) Zugriff
  haben, geschieht das auf Grundlage der EU-Standardvertragsklauseln (Art. 46 Abs. 2 lit. c DSGVO).

## 5. Deine Notizen und die Synchronisierung

Deine Listen und Notizen (Text, Reihenfolge, Fälligkeiten und Wiederholungen, Links mit Titel und
Adresse des Vorschaubilds, Zeitstempel) werden zwischen deinen Geräten über eine Datenbank von
Supabase synchronisiert. Die Datenbank liegt in der EU (Frankfurt am Main, bei Amazon Web Services).
Supabase kann nicht ausschließen, dass Mitarbeitende für Support und Betrieb von außerhalb der EU
(etwa aus Singapur oder den USA) zugreifen. Dafür besteht mit Supabase ein Vertrag zur
Auftragsverarbeitung, der die EU-Standardvertragsklauseln enthält (Art. 46 Abs. 2 lit. c DSGVO).

- **Rechtsgrundlage:** Art. 6 Abs. 1 lit. b DSGVO.
- Solange du angemeldet bist, synchronisiert die Android-App außerdem etwa alle 15 Minuten im
  Hintergrund, damit das Widget aktuell bleibt.
- Supabase speichert außerdem für kurze Zeit technische Protokolle (etwa IP-Adresse und Zeitpunkt
  einer Anfrage), um den Dienst zu betreiben.

Bitte nutze Naice Notes nicht für besondere Kategorien personenbezogener Daten (etwa
Gesundheitsdaten) oder für sensible Daten anderer Menschen.

## 6. Geteilte Listen und Einladungen

Du kannst eine einzelne Liste mit anderen teilen, indem du ihre E-Mail-Adresse eingibst. Dann:

- speichere ich die eingeladene Adresse und schicke der Person eine E-Mail, die sagt, wer welche
  Liste mit ihr geteilt hat und wie sie sich anmeldet,
- sehen alle Mitglieder einer geteilten Liste deren Inhalt sowie die E-Mail-Adressen der anderen
  Mitglieder und offenen Einladungen,
- erscheinen Änderungen bei allen Mitgliedern,
- geht der Inhalt der Liste mit an die KI, wenn ein Mitglied eine Sprachnotiz aufnimmt
  (Abschnitt 8).

**Wenn du eingeladen wurdest:** Jemand, der Naice Notes nutzt, hat mir deine E-Mail-Adresse
gegeben. Ich verwende sie nur, um dir die Einladung zu schicken und dir die Anmeldung zu
ermöglichen. Rechtsgrundlage ist Art. 6 Abs. 1 lit. f DSGVO; das berechtigte Interesse liegt darin,
der einladenden Person das Teilen einer Liste mit dir zu ermöglichen. Meldest du dich nicht an,
passiert nichts weiter. Du kannst jederzeit unter {{email}} widersprechen, dann lösche ich deine
Adresse.

**Einladungslinks:** Jedes Konto hat einen persönlichen Einladungslink, den sein Inhaber an
beliebige Personen schicken kann, zum Beispiel in einem Gruppenchat. Wer ihn öffnet, kann mit der
eigenen E-Mail-Adresse ein Konto anlegen. Der Link selbst enthält keine personenbezogenen Daten,
und die Seite, die er öffnet, zeigt nicht, wer ihn geschickt hat. Meldet sich jemand über einen Link
an, speichere ich, wessen Link es war. Das nutze ich nur, um den Start auf Einladung unter
Kontrolle zu halten, etwa um einen öffentlich geposteten Link abzuschalten; in der App wird es nie
angezeigt. Rechtsgrundlage ist Art. 6 Abs. 1 lit. f DSGVO; das berechtigte Interesse liegt darin,
Naice Notes auf Einladung zu beschränken und vor Missbrauch zu schützen.

**Speicherdauer:** Eine offene Einladung wird gespeichert, bis sie angenommen wird, die Liste nicht
mehr geteilt bzw. gelöscht wird oder der Einladungslink, über den sie kam, abgeschaltet wird. Nach
deiner Anmeldung bleibt die Einladung als Nachweis, wer dich eingeladen hat, bis dein Konto
gelöscht wird.

## 7. Rezept-Scan (KI)

Wenn du ein Rezept scannst, verkleinert die App das Foto und schickt es an meine Serverfunktion.
Diese lässt ein KI-Modell die Zutaten auslesen. Die Zutaten kommen zurück in deine App, wo du sie
prüfst, bevor etwas hinzugefügt wird.

- **Was übertragen wird:** nur das Foto. Achte darauf, dass darauf keine Personen oder anderen
  persönlichen Angaben zu sehen sind.
- **Wer es verarbeitet:** OpenRouter, Inc. (USA) leitet die Anfrage an das Modell weiter, derzeit
  Gemini von Google auf Google Cloud Vertex AI (Google Ireland Limited / Google LLC). Bei OpenRouter
  ist „Zero Data Retention“ eingestellt, und Anfragen werden mit untersagter Datennutzung gesendet.
  Google kann Anfragen für begrenzte Zeit zur Missbrauchserkennung aufbewahren, verwendet sie aber
  nicht zum Training.
- **Was ich speichere:** nichts vom Foto oder den Zutaten. Meine Serverfunktion protokolliert nur
  technische Daten (Modell, Anzahl der Tokens, Erfolg oder Fehler).
- **Übermittlung:** Die Daten werden in die USA übermittelt. Der Vertrag zur Auftragsverarbeitung
  mit OpenRouter enthält die EU-Standardvertragsklauseln (Art. 46 Abs. 2 lit. c DSGVO); Google LLC
  ist nach dem EU-US Data Privacy Framework zertifiziert.
- **Rechtsgrundlage:** Art. 6 Abs. 1 lit. b DSGVO. Der Scan läuft nur, wenn du ihn startest.

Die Zutaten werden von einer KI erzeugt und können falsch oder unvollständig sein. Deshalb prüfst
du sie, bevor sie hinzugefügt werden. Die KI trifft keine Entscheidungen über dich (Art. 22 DSGVO).

## 8. Sprachnotizen (KI)

Wenn du den Mikrofon-Knopf gedrückt hältst, nimmt die App eine Sprachnachricht auf (bis zu zwei
Minuten) und schickt sie an meine Serverfunktion, zusammen mit deinen Listen und Notizen, dem
heutigen Datum und der geöffneten Liste. Die Listen braucht die KI, um zu erkennen, in welche Liste
eine Notiz gehört und welche Notiz du meinst. Ein KI-Modell schreibt auf, was du gesagt hast, und
schlägt Änderungen vor: neue Notizen und Listen, abzuhakende Notizen, Termine und Wiederholungen.
Du prüfst den Vorschlag und wählst aus, was übernommen wird; vorher ändert sich nichts.

- **Was übertragen wird:** die Aufnahme sowie Namen und Notizen aller deiner Listen, auch Notizen,
  die andere Mitglieder in einer geteilten Liste geschrieben haben.
- **Mikrofon:** Die App fragt beim ersten Gedrückthalten nach dem Zugriff. Sie nimmt nur auf,
  solange du den Knopf hältst, oder, wenn du die Aufnahme feststellst, bis du sie sendest oder
  abbrichst.
- **Wer es verarbeitet:** dieselben Anbieter mit denselben Einstellungen wie beim Rezept-Scan
  (Abschnitt 7): OpenRouter leitet die Anfrage an Gemini von Google weiter, mit „Zero Data
  Retention“ und untersagter Datennutzung. Die Daten werden auf derselben Grundlage in die USA
  übermittelt.
- **Was ich speichere:** nichts von der Aufnahme, dem Gesagten oder deinen Listen. Meine
  Serverfunktion protokolliert nur technische Daten (Modell, Anzahl der Tokens, Größe der Aufnahme,
  Anzahl der vorgeschlagenen Änderungen). Die App verwirft die Aufnahme, wenn du die Prüfung
  schließt.
- **Rechtsgrundlage:** Art. 6 Abs. 1 lit. b DSGVO. Sprachnotizen laufen nur, wenn du eine
  aufnimmst. Für Notizen, die andere Mitglieder in einer geteilten Liste geschrieben haben,
  Art. 6 Abs. 1 lit. f DSGVO: Das berechtigte Interesse liegt darin, dass Sprachnotizen auch in
  geteilten Listen funktionieren.

Der Vorschlag wird von einer KI erzeugt und kann falsch sein. Deshalb prüfst du ihn, bevor etwas
übernommen wird. Die KI trifft keine Entscheidungen über dich (Art. 22 DSGVO).

## 9. Linkvorschau (Android-App)

Enthält eine Notiz einen Link, ruft die Android-App die verlinkte Seite direkt von deinem Handy aus
ab, um Titel und Vorschaubild anzuzeigen. Das gilt auch für Links, die in der Web-App oder von
anderen Mitgliedern einer geteilten Liste hinzugefügt wurden. Die verlinkte Website sieht dabei
deine IP-Adresse und dass die Seite abgerufen wurde, wie wenn du den Link im Browser öffnest; ich
erhalte davon nichts.

Titel und Adresse des Vorschaubilds werden mit der Notiz gespeichert und synchronisiert
(Abschnitt 5). Das Bild selbst wird bei jeder Anzeige der Notiz von der verlinkten Website geladen,
in beiden Apps und bei einer geteilten Liste auch auf den Geräten der anderen Mitglieder. Diese
Website sieht dann die IP-Adresse des Geräts, das es anzeigt. Die Web-App teilt ihr nicht mit, auf
welcher Seite das Bild angezeigt wird.

- **Rechtsgrundlage:** Art. 6 Abs. 1 lit. b DSGVO (lesbare Anzeige eines gespeicherten Links).

## 10. Speicherdauer

- Konto, Listen und Notizen: bis du dein Konto löschst.
- Gelöschte Notizen und Listen: werden spätestens 31 Tage nach dem Löschen vom Server entfernt. Bis dahin
  bleiben sie gespeichert, damit alle deine Geräte von der Löschung erfahren.
- Fotos und Sprachaufnahmen: werden nicht gespeichert, siehe Abschnitte 7 und 8.
- Einladungen: siehe Abschnitt 6.
- Protokolle bei Cloudflare und Supabase: höchstens wenige Tage, siehe Abschnitte 2 und 5.
- Daten, die ich gesetzlich aufbewahren muss: so lange, wie das Gesetz es verlangt.

Um dein Konto zu löschen, öffne in der App „Account“ und wähle „Delete account“. Dein Konto und
deine Notizen werden sofort vom Server gelöscht, und von dem Gerät, das du dabei nutzt. Du kannst
auch an {{email}} schreiben, und zwar von der Adresse, mit der du dich anmeldest; dann lösche ich
sie innerhalb von 30 Tagen. Listen, die du mit anderen geteilt
hast, werden ebenfalls gelöscht, auch für die anderen Mitglieder. Bist du Mitglied in der Liste
einer anderen Person, bleibt diese Liste bei ihr erhalten.

## 11. Deine Rechte

Du hast das Recht auf Auskunft (Art. 15 DSGVO), Berichtigung (Art. 16), Löschung (Art. 17),
Einschränkung der Verarbeitung (Art. 18), Datenübertragbarkeit (Art. 20) und Widerspruch
(Art. 21). Beruht eine Verarbeitung auf Art. 6 Abs. 1 lit. f DSGVO, kannst du ihr jederzeit aus
Gründen widersprechen, die sich aus deiner besonderen Situation ergeben. Schreib dazu an {{email}}.

Außerdem kannst du dich bei einer Datenschutz-Aufsichtsbehörde beschweren, zum Beispiel bei der für
mich zuständigen:\
Der Hamburgische Beauftragte für Datenschutz und Informationsfreiheit, Ludwig-Erhard-Straße 22, 20459 Hamburg

## 12. Musst du Daten angeben?

Nein. Ohne E-Mail-Adresse kannst du dich aber nicht anmelden und die App nicht nutzen, ohne Foto
funktioniert der Rezept-Scan nicht und ohne Mikrofon-Zugriff keine Sprachnotiz.

## 13. Alter

Naice Notes richtet sich an Menschen ab 16 Jahren.

## 14. Änderungen

Ich passe diese Erklärung an, wenn sich die App ändert, zum Beispiel bei neuen Funktionen. Die
aktuelle Fassung steht immer auf dieser Seite.
